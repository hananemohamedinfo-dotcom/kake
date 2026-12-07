package com.kakeatelier.bridges.monetization

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.kakeatelier.bridges.data.ProgressRepository

/**
 * Google Play Billing Library v7 manager for KAKÉ's single non-consumable IAP (`remove_ads_forever`).
 *
 * Compliance guarantees:
 * - Uses `PendingPurchasesParams.enableOneTimeProducts()` (zero deprecated Billing 6 APIs).
 * - Always acknowledges `PurchaseState.PURCHASED` orders via `AcknowledgePurchaseParams`
 *   (preventing Google Play's automatic 3-day refund of unacknowledged purchases).
 * - Never grants entitlement for `PurchaseState.PENDING` orders until Play settles payment.
 * - Reconciles existing Play entitlements automatically on connection and via [restorePurchases].
 * - Degrades gracefully on emulators, offline devices, or sideloaded debug APKs.
 */
class BillingManager(
    context: Context,
    private val progressRepo: ProgressRepository,
    private val onAdsRemovedChanged: (Boolean) -> Unit
) {
    private val appContext: Context = try {
        context.applicationContext ?: context
    } catch (_: Throwable) {
        context
    }
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
    private val lock = Any()

    private var billingClient: BillingClient? = null
    private var cachedProductDetails: ProductDetails? = null
    private var pendingStatusCallback: ((String) -> Unit)? = null
    private var isConnecting: Boolean = false
    private val readyCallbacks = mutableListOf<() -> Unit>()

    /**
     * Connects to Google Play Billing, queries [AdConfig.PRODUCT_REMOVE_ADS] pricing details,
     * and silently reconciles any owned/unacknowledged non-consumable purchase.
     */
    fun startConnection(onReady: (() -> Unit)? = null) {
        synchronized(lock) {
            if (onReady != null) {
                readyCallbacks.add(onReady)
            }
            val existing = billingClient
            if (existing != null && existing.isReady) {
                if (cachedProductDetails == null) {
                    queryRemoveAdsProductDetails {
                        flushReadyCallbacks()
                    }
                } else {
                    flushReadyCallbacks()
                }
                return
            }
            if (isConnecting) {
                return
            }
            isConnecting = true
        }

        val client = ensureBillingClient()
        if (client == null) {
            synchronized(lock) { isConnecting = false }
            flushReadyCallbacks()
            return
        }

        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    synchronized(lock) { isConnecting = false }
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        queryRemoveAdsProductDetails {
                            flushReadyCallbacks()
                        }
                        queryAndProcessExistingPurchases(onComplete = null)
                    } else {
                        flushReadyCallbacks()
                    }
                }

                override fun onBillingServiceDisconnected() {
                    synchronized(lock) { isConnecting = false }
                    flushReadyCallbacks()
                }
            })
        } catch (_: Throwable) {
            synchronized(lock) { isConnecting = false }
            flushReadyCallbacks()
        }
    }

    /**
     * Returns Google Play's localized price string for `remove_ads_forever` (e.g., "$2.99", "€2.99",
     * "¥450"), falling back to [DEFAULT_FALLBACK_PRICE] when offline or Play Billing is unavailable.
     */
    fun getRemoveAdsPrice(): String {
        return cachedProductDetails?.oneTimePurchaseOfferDetails?.formattedPrice
            ?: DEFAULT_FALLBACK_PRICE
    }

    /**
     * Launches Google Play's native purchase sheet for [AdConfig.PRODUCT_REMOVE_ADS], delivering
     * user-friendly status updates via [onStatusMessage] on the main thread.
     */
    fun launchRemoveAdsPurchase(activity: Activity, onStatusMessage: (String) -> Unit) {
        if (progressRepo.isAdsRemoved()) {
            runOnMainThread {
                onStatusMessage("Ads are already removed on this account.")
            }
            return
        }
        if (activity.isFinishing || activity.isDestroyed) {
            return
        }

        val client = billingClient
        val details = cachedProductDetails
        if (client != null && client.isReady && details != null) {
            launchBillingFlowInternal(activity, client, details, onStatusMessage)
            return
        }

        // Attempt a fresh connection & product lookup before reporting unavailability.
        startConnection {
            if (activity.isFinishing || activity.isDestroyed) return@startConnection
            val readyClient = billingClient
            val readyDetails = cachedProductDetails
            if (readyClient != null && readyClient.isReady && readyDetails != null) {
                launchBillingFlowInternal(activity, readyClient, readyDetails, onStatusMessage)
            } else {
                runOnMainThread {
                    onStatusMessage(
                        "Google Play Billing is unavailable on this device right now. " +
                            "Please check your Google Play sign-in and internet connection."
                    )
                }
            }
        }
    }

    /**
     * Queries Google Play for owned non-consumable purchases, acknowledges any unacknowledged
     * `remove_ads_forever` purchase, updates [progressRepo], and delivers the result on the main thread.
     */
    fun restorePurchases(onResult: (Boolean) -> Unit) {
        val client = billingClient
        if (client != null && client.isReady) {
            queryAndProcessExistingPurchases(onComplete = onResult)
            return
        }

        startConnection {
            val readyClient = billingClient
            if (readyClient != null && readyClient.isReady) {
                queryAndProcessExistingPurchases(onComplete = onResult)
            } else {
                runOnMainThread {
                    onResult(progressRepo.isAdsRemoved())
                }
            }
        }
    }

    /** Disconnects cleanly from Google Play Billing and clears callbacks to prevent leaks. */
    fun endConnection() {
        val clientToClose: BillingClient?
        synchronized(lock) {
            isConnecting = false
            pendingStatusCallback = null
            readyCallbacks.clear()
            clientToClose = billingClient
            billingClient = null
        }
        try {
            clientToClose?.endConnection()
        } catch (_: Throwable) {
            // Safe teardown.
        }
    }

    private fun ensureBillingClient(): BillingClient? {
        synchronized(lock) {
            billingClient?.let { return it }
            return try {
                val pendingParams = PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
                BillingClient.newBuilder(appContext)
                    .setListener { billingResult, purchases ->
                        handlePurchasesUpdated(billingResult, purchases)
                    }
                    .enablePendingPurchases(pendingParams)
                    .build()
                    .also { billingClient = it }
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun launchBillingFlowInternal(
        activity: Activity,
        client: BillingClient,
        details: ProductDetails,
        onStatusMessage: (String) -> Unit
    ) {
        pendingStatusCallback = onStatusMessage
        val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productDetailsParams))
            .build()

        val result = try {
            client.launchBillingFlow(activity, flowParams)
        } catch (_: Throwable) {
            pendingStatusCallback = null
            runOnMainThread {
                onStatusMessage("Unable to open Google Play checkout on this device.")
            }
            return
        }

        if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            pendingStatusCallback = null
            restorePurchases { restored ->
                val message = if (restored) {
                    "Remove Ads is already owned on your account and has been restored."
                } else {
                    "This item is already owned. Please tap Restore Purchases while online."
                }
                runOnMainThread { onStatusMessage(message) }
            }
        } else if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            pendingStatusCallback = null
            runOnMainThread {
                onStatusMessage(describeBillingError(result.responseCode))
            }
        }
    }

    private fun queryRemoveAdsProductDetails(onFinished: (() -> Unit)?) {
        val client = billingClient
        if (client == null || !client.isReady) {
            runOnMainThread { onFinished?.invoke() }
            return
        }

        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(AdConfig.PRODUCT_REMOVE_ADS)
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()

        try {
            client.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    cachedProductDetails = productDetailsList.firstOrNull {
                        it.productId == AdConfig.PRODUCT_REMOVE_ADS
                    }
                }
                runOnMainThread { onFinished?.invoke() }
            }
        } catch (_: Throwable) {
            runOnMainThread { onFinished?.invoke() }
        }
    }

    private fun queryAndProcessExistingPurchases(onComplete: ((Boolean) -> Unit)?) {
        val client = billingClient
        if (client == null || !client.isReady) {
            runOnMainThread { onComplete?.invoke(progressRepo.isAdsRemoved()) }
            return
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        try {
            client.queryPurchasesAsync(params) { billingResult, purchases ->
                if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                    runOnMainThread { onComplete?.invoke(progressRepo.isAdsRemoved()) }
                    return@queryPurchasesAsync
                }

                val removeAdsPurchase = purchases.firstOrNull { purchase ->
                    AdConfig.PRODUCT_REMOVE_ADS in purchase.products &&
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                }

                if (removeAdsPurchase == null) {
                    runOnMainThread { onComplete?.invoke(progressRepo.isAdsRemoved()) }
                } else {
                    acknowledgeAndGrant(
                        purchase = removeAdsPurchase,
                        statusCallback = null,
                        onDone = { granted ->
                            runOnMainThread {
                                onComplete?.invoke(granted || progressRepo.isAdsRemoved())
                            }
                        }
                    )
                }
            }
        } catch (_: Throwable) {
            runOnMainThread { onComplete?.invoke(progressRepo.isAdsRemoved()) }
        }
    }

    private fun handlePurchasesUpdated(
        billingResult: BillingResult,
        purchases: List<Purchase>?
    ) {
        val callback = pendingStatusCallback
        pendingStatusCallback = null

        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val matching = purchases.orEmpty().firstOrNull {
                    AdConfig.PRODUCT_REMOVE_ADS in it.products
                }
                if (matching == null) {
                    callback?.let { cb ->
                        runOnMainThread { cb("No matching purchase was returned by Google Play.") }
                    }
                    return
                }
                when (matching.purchaseState) {
                    Purchase.PurchaseState.PURCHASED -> {
                        acknowledgeAndGrant(matching, statusCallback = callback, onDone = null)
                    }
                    Purchase.PurchaseState.PENDING -> {
                        // Never unlock entitlement before payment settles.
                        callback?.let { cb ->
                            runOnMainThread {
                                cb(
                                    "Your purchase is pending confirmation from Google Play. " +
                                        "Ads will be removed automatically once payment completes."
                                )
                            }
                        }
                    }
                    else -> {
                        callback?.let { cb ->
                            runOnMainThread { cb("Purchase was not completed.") }
                        }
                    }
                }
            }

            BillingClient.BillingResponseCode.USER_CANCELED -> {
                callback?.let { cb ->
                    runOnMainThread { cb("Purchase canceled.") }
                }
            }

            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                restorePurchases { restored ->
                    callback?.let { cb ->
                        val msg = if (restored) {
                            "Remove Ads is already owned on this account and has been restored."
                        } else {
                            "Item already owned. Please tap Restore Purchases while connected."
                        }
                        runOnMainThread { cb(msg) }
                    }
                }
            }

            else -> {
                callback?.let { cb ->
                    runOnMainThread { cb(describeBillingError(billingResult.responseCode)) }
                }
            }
        }
    }

    private fun acknowledgeAndGrant(
        purchase: Purchase,
        statusCallback: ((String) -> Unit)?,
        onDone: ((Boolean) -> Unit)?
    ) {
        if (purchase.isAcknowledged) {
            unlockRemoveAdsLocally()
            runOnMainThread {
                statusCallback?.invoke("Ads removed forever. Thank you for supporting KAKÉ.")
                onDone?.invoke(true)
            }
            return
        }

        val client = billingClient
        if (client == null || !client.isReady) {
            runOnMainThread {
                statusCallback?.invoke(
                    "Purchase received, waiting to confirm with Google Play. " +
                        "Please tap Restore Purchases if ads persist."
                )
                onDone?.invoke(false)
            }
            return
        }

        // CRITICAL: Play Billing auto-refunds unacknowledged purchases after 3 days.
        val ackParams = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()

        try {
            client.acknowledgePurchase(ackParams) { ackResult ->
                if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    unlockRemoveAdsLocally()
                    runOnMainThread {
                        statusCallback?.invoke("Ads removed forever. Thank you for supporting KAKÉ.")
                        onDone?.invoke(true)
                    }
                } else {
                    runOnMainThread {
                        statusCallback?.invoke(
                            "Purchase confirmation is still syncing with Google Play. " +
                                "Please tap Restore Purchases shortly."
                        )
                        onDone?.invoke(false)
                    }
                }
            }
        } catch (_: Throwable) {
            runOnMainThread {
                statusCallback?.invoke("Unable to confirm purchase right now. Please retry Restore Purchases.")
                onDone?.invoke(false)
            }
        }
    }

    private fun unlockRemoveAdsLocally() {
        progressRepo.setAdsRemoved(true)
        runOnMainThread {
            onAdsRemovedChanged(true)
        }
    }

    private fun flushReadyCallbacks() {
        val snapshot: List<() -> Unit>
        synchronized(lock) {
            if (readyCallbacks.isEmpty()) return
            snapshot = readyCallbacks.toList()
            readyCallbacks.clear()
        }
        runOnMainThread {
            snapshot.forEach { it.invoke() }
        }
    }

    private fun describeBillingError(responseCode: Int): String = when (responseCode) {
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingClient.BillingResponseCode.NETWORK_ERROR ->
            "Google Play Billing is currently unavailable. Please check your connection and Play Store account."
        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE ->
            "Remove Ads is not available in this test build yet."
        else ->
            "Could not complete purchase right now (code $responseCode)."
    }

    private fun runOnMainThread(action: () -> Unit) {
        try {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action()
            } else {
                mainHandler.post(action)
            }
        } catch (_: Throwable) {
            action()
        }
    }

    companion object {
        const val DEFAULT_FALLBACK_PRICE = "$2.99"
    }
}
