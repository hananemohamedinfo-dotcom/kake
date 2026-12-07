package com.kakeatelier.bridges.monetization

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.kakeatelier.bridges.BuildConfig
import com.kakeatelier.bridges.data.ProgressRepository
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates Google UMP (GDPR / UK / US state privacy consent) and Google Mobile Ads
 * (Anchored Adaptive Banner, strictly frequency-capped Post-Victory Interstitial, and
 * opt-in Rewarded Video) for KAKÉ — Pure Logic Bridges.
 *
 * Policy guarantees:
 * - Always uses Google official test ad units when `BuildConfig.DEBUG` is true.
 * - Never shows banners or interstitials when `progressRepo.isAdsRemoved()` is true.
 * - Enforces a strict 4-minute (`AdConfig.INTERSTITIAL_COOLDOWN_MS`) interstitial cooldown.
 * - Never displays interstitials on app launch, back navigation, or mid-puzzle.
 * - Grants rewards ONLY inside `OnUserEarnedRewardListener` (never on load failure or early dismiss).
 */
class ConsentAndAdsManager(
    private val appContext: Context,
    private val progressRepo: ProgressRepository
) {
    private var consentInformation: ConsentInformation? = null
    private var bannerAdView: AdView? = null
    private var bannerActivityRef: WeakReference<Activity>? = null
    private var bannerContainerRef: WeakReference<ViewGroup>? = null

    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * True when UMP determines the user is in a region (e.g., EEA, UK, or applicable US state)
     * that legally requires an in-app "Privacy options" entry point inside Settings.
     */
    val isPrivacyOptionsRequired: Boolean
        get() = try {
            consentInformation?.privacyOptionsRequirementStatus ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        } catch (_: Throwable) {
            false
        }

    /**
     * Requests updated consent status via Google UMP, presents the consent form when required,
     * and initializes Google Mobile Ads strictly when `consentInformation.canRequestAds()` is true.
     * Always invokes [onReady] exactly once on the main thread, even offline or without Play Services.
     */
    fun initializeWithConsent(activity: Activity, onReady: () -> Unit) {
        val readyDispatched = AtomicBoolean(false)
        fun dispatchReadyOnce() {
            if (readyDispatched.compareAndSet(false, true)) {
                runOnMainThread(onReady)
            }
        }

        try {
            val safeContext = activity.applicationContext ?: appContext
            val info = UserMessagingPlatform.getConsentInformation(safeContext)
            consentInformation = info

            // Returning users with cached valid consent can begin SDK initialization promptly.
            if (info.canRequestAds()) {
                initializeMobileAdsSdk()
            }

            // General-audience app (13+, NOT Designed for Families).
            val params = ConsentRequestParameters.Builder()
                .setTagForUnderAgeOfConsent(false)
                .build()

            info.requestConsentInfoUpdate(
                activity,
                params,
                {
                    if (activity.isFinishing || activity.isDestroyed) {
                        if (info.canRequestAds()) {
                            initializeMobileAdsSdk()
                        }
                        dispatchReadyOnce()
                        return@requestConsentInfoUpdate
                    }
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { _ ->
                        if (info.canRequestAds()) {
                            initializeMobileAdsSdk()
                        }
                        dispatchReadyOnce()
                    }
                },
                { _ ->
                    // Safe offline fallback: honor previously cached consent if available, never crash.
                    if (info.canRequestAds()) {
                        initializeMobileAdsSdk()
                    }
                    dispatchReadyOnce()
                }
            )
        } catch (_: Throwable) {
            dispatchReadyOnce()
        }
    }

    /**
     * Presents Google UMP's Privacy Options form so EEA/UK/US users can update or revoke
     * advertising consent at any time from Settings.
     */
    fun showPrivacyOptionsForm(activity: Activity, onDismissed: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) {
            runOnMainThread(onDismissed)
            return
        }
        try {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { _ ->
                if (canRequestAdsSafe()) {
                    initializeMobileAdsSdk()
                }
                runOnMainThread(onDismissed)
            }
        } catch (_: Throwable) {
            runOnMainThread(onDismissed)
        }
    }

    /**
     * Attaches an Anchored Adaptive Banner sized to the current window width (safe on API 24–35)
     * into [container]. Immediately hides and destroys any banner if ads have been removed.
     */
    fun attachAdaptiveBanner(activity: Activity, container: ViewGroup) {
        bannerActivityRef = WeakReference(activity)
        bannerContainerRef = WeakReference(container)

        if (progressRepo.isAdsRemoved()) {
            clearBannerContainer(container)
            return
        }

        if (!isMobileAdsInitialized.get() || !canRequestAdsSafe()) {
            // Keep collapsed until consent & MobileAds initialization complete.
            container.visibility = View.GONE
            return
        }

        loadBannerIntoContainer(activity, container)
    }

    /**
     * Pure, unit-testable check enforcing both Remove-Ads entitlement and the strict
     * 4-minute (`AdConfig.INTERSTITIAL_COOLDOWN_MS`) interstitial frequency cap across
     * Activity recreations, multiple manager instances, and cold process restarts.
     */
    fun canShowInterstitial(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (progressRepo.isAdsRemoved()) return false
        return isCooldownElapsed(
            lastShownMs = readLastInterstitialShownAtMs(),
            nowMs = nowMs,
            cooldownMs = AdConfig.INTERSTITIAL_COOLDOWN_MS
        )
    }

    /**
     * Records the timestamp when an interstitial was displayed into both process-wide shared
     * state and `SharedPreferences` (guarded for JVM unit-test safety) so the strict 4-minute
     * cap holds across Activity launches and app restarts.
     */
    fun recordInterstitialShown(nowMs: Long = System.currentTimeMillis()) {
        sharedLastInterstitialShownAtMs = nowMs
        try {
            val safeContext = appContext.applicationContext ?: appContext
            safeContext
                .getSharedPreferences(AD_POLICY_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_INTERSTITIAL_SHOWN_MS, nowMs)
                .apply()
        } catch (_: Throwable) {
            // Safe no-op in pure JVM unit tests without Android SharedPreferences.
        }
    }

    private fun readLastInterstitialShownAtMs(): Long {
        val cached = sharedLastInterstitialShownAtMs
        if (cached >= 0L) return cached
        return try {
            val safeContext = appContext.applicationContext ?: appContext
            val persisted = safeContext
                .getSharedPreferences(AD_POLICY_PREFS_NAME, Context.MODE_PRIVATE)
                .getLong(KEY_LAST_INTERSTITIAL_SHOWN_MS, NO_INTERSTITIAL_SHOWN)
            if (persisted >= 0L) {
                sharedLastInterstitialShownAtMs = persisted
            }
            persisted
        } catch (_: Throwable) {
            NO_INTERSTITIAL_SHOWN
        }
    }

    /**
     * Displays a preloaded post-victory interstitial ONLY when:
     * 1. Ads are NOT removed,
     * 2. The 4-minute cooldown has elapsed,
     * 3. An ad is already preloaded (never stalls the player waiting for network), and
     * 4. The host [activity] is active.
     *
     * Always calls [onDone] exactly once on the main thread.
     */
    fun maybeShowPostVictoryInterstitial(activity: Activity, onDone: () -> Unit) {
        val doneDispatched = AtomicBoolean(false)
        fun dispatchDoneOnce() {
            if (doneDispatched.compareAndSet(false, true)) {
                runOnMainThread(onDone)
            }
        }

        if (progressRepo.isAdsRemoved() ||
            activity.isFinishing ||
            activity.isDestroyed ||
            !canShowInterstitial()
        ) {
            dispatchDoneOnce()
            return
        }

        val ad = interstitialAd
        if (ad == null || !isShowingFullscreenAd.compareAndSet(false, true)) {
            preloadInterstitial()
            dispatchDoneOnce()
            return
        }

        interstitialAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                recordInterstitialShown()
            }

            override fun onAdDismissedFullScreenContent() {
                isShowingFullscreenAd.set(false)
                preloadInterstitial()
                dispatchDoneOnce()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                isShowingFullscreenAd.set(false)
                preloadInterstitial()
                dispatchDoneOnce()
            }
        }

        try {
            ad.show(activity)
        } catch (_: Throwable) {
            isShowingFullscreenAd.set(false)
            preloadInterstitial()
            dispatchDoneOnce()
        }
    }

    /**
     * Shows a preloaded opt-in Rewarded Video ad (for extra hint or Sunlit Cedar theme unlock).
     * Triggers [onRewardEarned] ONLY when Google Mobile Ads fires `OnUserEarnedRewardListener`.
     * Cleanly invokes [onUnavailable] when offline or no ad is ready (never free-riding).
     */
    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onUnavailable: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            runOnMainThread(onUnavailable)
            return
        }

        val ad = rewardedAd
        if (ad == null || !isShowingFullscreenAd.compareAndSet(false, true)) {
            preloadRewarded()
            runOnMainThread(onUnavailable)
            return
        }

        rewardedAd = null
        val rewardEarned = AtomicBoolean(false)
        val unavailableSent = AtomicBoolean(false)

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                isShowingFullscreenAd.set(false)
                preloadRewarded()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                isShowingFullscreenAd.set(false)
                preloadRewarded()
                if (!rewardEarned.get() && unavailableSent.compareAndSet(false, true)) {
                    runOnMainThread(onUnavailable)
                }
            }
        }

        try {
            ad.show(activity) { _ ->
                if (rewardEarned.compareAndSet(false, true)) {
                    runOnMainThread(onRewardEarned)
                }
            }
        } catch (_: Throwable) {
            isShowingFullscreenAd.set(false)
            preloadRewarded()
            if (!rewardEarned.get() && unavailableSent.compareAndSet(false, true)) {
                runOnMainThread(onUnavailable)
            }
        }
    }

    /**
     * Immediately removes any active banner and clears preloaded interstitials when the user
     * unlocks Remove Ads.
     */
    fun onAdsRemovedChanged(removed: Boolean) {
        if (!removed) return
        runOnMainThread {
            interstitialAd = null
            val container = bannerContainerRef?.get()
            if (container != null) {
                clearBannerContainer(container)
            } else {
                destroyBannerView()
            }
        }
    }

    /** Releases the current banner view cleanly (e.g. from Activity `onDestroy`). */
    fun destroyBanner() {
        runOnMainThread {
            destroyBannerView()
        }
    }

    private fun canRequestAdsSafe(): Boolean {
        return try {
            consentInformation?.canRequestAds() == true
        } catch (_: Throwable) {
            false
        }
    }

    private fun initializeMobileAdsSdk() {
        if (isMobileAdsInitialized.get()) {
            runOnMainThread {
                if (!progressRepo.isAdsRemoved()) {
                    preloadInterstitial()
                    attachPendingBannerIfAny()
                }
                preloadRewarded()
            }
            return
        }
        if (!isMobileAdsInitializeCalled.compareAndSet(false, true)) {
            return
        }
        val safeContext = appContext.applicationContext ?: appContext
        try {
            MobileAds.initialize(safeContext) {
                isMobileAdsInitialized.set(true)
                runOnMainThread {
                    if (!progressRepo.isAdsRemoved()) {
                        preloadInterstitial()
                        attachPendingBannerIfAny()
                    }
                    preloadRewarded()
                }
            }
        } catch (_: Throwable) {
            isMobileAdsInitializeCalled.set(false)
        }
    }

    private fun attachPendingBannerIfAny() {
        val activity = bannerActivityRef?.get() ?: return
        val container = bannerContainerRef?.get() ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        if (progressRepo.isAdsRemoved()) {
            clearBannerContainer(container)
            return
        }
        loadBannerIntoContainer(activity, container)
    }

    private fun loadBannerIntoContainer(activity: Activity, container: ViewGroup) {
        if (progressRepo.isAdsRemoved() || activity.isFinishing || activity.isDestroyed) {
            clearBannerContainer(container)
            return
        }

        try {
            destroyBannerView()
            container.removeAllViews()

            val adSize = computeAdaptiveBannerSize(activity, container)
            val adView = AdView(activity).apply {
                adUnitId = AdConfig.bannerUnitId(BuildConfig.DEBUG)
                setAdSize(adSize)
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        if (progressRepo.isAdsRemoved()) {
                            clearBannerContainer(container)
                        } else {
                            container.visibility = View.VISIBLE
                        }
                    }

                    override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                        container.visibility = View.GONE
                    }
                }
            }

            bannerAdView = adView
            container.addView(
                adView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            container.visibility = View.VISIBLE
            adView.loadAd(AdRequest.Builder().build())
        } catch (_: Throwable) {
            container.visibility = View.GONE
        }
    }

    private fun computeAdaptiveBannerSize(activity: Activity, container: ViewGroup): AdSize {
        val metrics = activity.resources.displayMetrics
        val density = if (metrics.density > 0f) metrics.density else 1f
        val availableWidthPx = when {
            container.width > 0 ->
                (container.width - container.paddingLeft - container.paddingRight).coerceAtLeast(1)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                val windowMetrics = activity.windowManager.currentWindowMetrics
                val insets = windowMetrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                (windowMetrics.bounds.width() - insets.left - insets.right).coerceAtLeast(1)
            }
            else -> metrics.widthPixels.coerceAtLeast(1)
        }
        val adWidthDp = (availableWidthPx / density).toInt().coerceAtLeast(MIN_BANNER_WIDTH_DP)
        return AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, adWidthDp)
    }

    private fun preloadInterstitial() {
        if (progressRepo.isAdsRemoved() || !isMobileAdsInitialized.get() || !canRequestAdsSafe()) {
            return
        }
        if (interstitialAd != null || !isInterstitialLoading.compareAndSet(false, true)) {
            return
        }

        val safeContext = appContext.applicationContext ?: appContext
        val unitId = AdConfig.interstitialUnitId(BuildConfig.DEBUG)
        runOnMainThread {
            try {
                InterstitialAd.load(
                    safeContext,
                    unitId,
                    AdRequest.Builder().build(),
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            isInterstitialLoading.set(false)
                            interstitialAd = if (progressRepo.isAdsRemoved()) null else ad
                        }

                        override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                            isInterstitialLoading.set(false)
                            interstitialAd = null
                        }
                    }
                )
            } catch (_: Throwable) {
                isInterstitialLoading.set(false)
                interstitialAd = null
            }
        }
    }

    private fun preloadRewarded() {
        if (!isMobileAdsInitialized.get() || !canRequestAdsSafe()) {
            return
        }
        if (rewardedAd != null || !isRewardedLoading.compareAndSet(false, true)) {
            return
        }

        val safeContext = appContext.applicationContext ?: appContext
        val unitId = AdConfig.rewardedUnitId(BuildConfig.DEBUG)
        runOnMainThread {
            try {
                RewardedAd.load(
                    safeContext,
                    unitId,
                    AdRequest.Builder().build(),
                    object : RewardedAdLoadCallback() {
                        override fun onAdLoaded(ad: RewardedAd) {
                            isRewardedLoading.set(false)
                            rewardedAd = ad
                        }

                        override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                            isRewardedLoading.set(false)
                            rewardedAd = null
                        }
                    }
                )
            } catch (_: Throwable) {
                isRewardedLoading.set(false)
                rewardedAd = null
            }
        }
    }

    private fun clearBannerContainer(container: ViewGroup) {
        destroyBannerView()
        container.removeAllViews()
        container.visibility = View.GONE
    }

    private fun destroyBannerView() {
        val current = bannerAdView
        bannerAdView = null
        try {
            current?.destroy()
        } catch (_: Throwable) {
            // Ignore teardown errors on already-detached views.
        }
    }

    private fun runOnMainThread(action: () -> Unit) {
        try {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action()
            } else {
                mainHandler.post(action)
            }
        } catch (_: Throwable) {
            // Safe fallback for non-Android JVM unit-test harnesses.
            action()
        }
    }

    companion object {
        private const val NO_INTERSTITIAL_SHOWN = -1L
        private const val MIN_BANNER_WIDTH_DP = 320
        private const val AD_POLICY_PREFS_NAME = "kake_ad_policy_prefs"
        private const val KEY_LAST_INTERSTITIAL_SHOWN_MS = "last_interstitial_shown_at_ms"

        private val isMobileAdsInitializeCalled = AtomicBoolean(false)
        private val isMobileAdsInitialized = AtomicBoolean(false)
        private val isInterstitialLoading = AtomicBoolean(false)
        private val isRewardedLoading = AtomicBoolean(false)
        private val isShowingFullscreenAd = AtomicBoolean(false)

        @Volatile
        private var interstitialAd: InterstitialAd? = null

        @Volatile
        private var rewardedAd: RewardedAd? = null

        @Volatile
        private var sharedLastInterstitialShownAtMs: Long = NO_INTERSTITIAL_SHOWN

        /**
         * Resets the shared in-memory (and optional persisted) interstitial cooldown timestamp
         * for deterministic unit and instrumented tests.
         */
        internal fun resetCooldownForTest(context: Context? = null) {
            sharedLastInterstitialShownAtMs = NO_INTERSTITIAL_SHOWN
            if (context != null) {
                try {
                    val safeContext = context.applicationContext ?: context
                    safeContext
                        .getSharedPreferences(AD_POLICY_PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .remove(KEY_LAST_INTERSTITIAL_SHOWN_MS)
                        .apply()
                } catch (_: Throwable) {
                    // Safe no-op in pure JVM unit tests.
                }
            }
        }

        /**
         * Pure cooldown check verifying that at least [cooldownMs] (default 4 minutes) has
         * elapsed since [lastShownMs]. Returns true if no interstitial has been shown yet.
         */
        fun isCooldownElapsed(
            lastShownMs: Long,
            nowMs: Long,
            cooldownMs: Long = AdConfig.INTERSTITIAL_COOLDOWN_MS
        ): Boolean {
            if (lastShownMs < 0L) return true
            val elapsed = nowMs - lastShownMs
            return elapsed >= cooldownMs
        }
    }
}
