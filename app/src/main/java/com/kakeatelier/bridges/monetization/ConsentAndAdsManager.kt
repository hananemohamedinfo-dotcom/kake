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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Coordinates Firebase Remote Config (live AdMob kill-switch, test-mode switch, per-format toggles,
 * dynamic unit IDs, and cooldowns), Google UMP (GDPR/UK/US privacy consent), and Google Mobile Ads
 * (Anchored Adaptive Banner, strictly frequency-capped Post-Victory Interstitial, and opt-in
 * Rewarded Video) for KAKÉ — Pure Logic Bridges.
 *
 * Policy guarantees:
 * - Debug builds (`BuildConfig.DEBUG`) ALWAYS use Google official test ad units.
 * - Release builds obey Firebase Remote Config's `ads_enabled`, `ads_test_mode`, per-format flags,
 *   unit IDs, cooldown, and level interval without needing an app update.
 * - Never shows banners or interstitials when `progressRepo.isAdsRemoved()` is true or `ads_enabled` is false.
 * - Never displays interstitials on app launch, back navigation, or mid-puzzle.
 * - Grants rewarded-ad rewards ONLY inside `OnUserEarnedRewardListener`.
 */
class ConsentAndAdsManager(
    private val appContext: Context,
    private val progressRepo: ProgressRepository
) {
    private var consentInformation: ConsentInformation? = null
    private var bannerAdView: AdView? = null
    private var bannerActivityRef: WeakReference<Activity>? = null
    private var bannerContainerRef: WeakReference<ViewGroup>? = null
    private var lastLoadedBannerUnitId: String? = null

    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    private fun remoteConfig(): RemoteAdConfigSnapshot =
        RemoteAdConfigManager.currentSnapshot(appContext)

    fun areAdsGloballyEnabled(): Boolean = remoteConfig().adsEnabled

    fun isBannerCurrentlyAllowed(): Boolean =
        !progressRepo.isAdsRemoved() && remoteConfig().isBannerAllowed

    fun isRewardedCurrentlyAllowed(): Boolean = remoteConfig().isRewardedAllowed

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
     * Fetches live Firebase Remote Config flags, requests updated consent status via Google UMP,
     * presents the consent form when required, and initializes Google Mobile Ads strictly when
     * `ads_enabled == true` and `consentInformation.canRequestAds() == true`.
     * Always invokes [onReady] on the main thread, even offline or without Play Services.
     */
    fun initializeWithConsent(activity: Activity, onReady: () -> Unit) {
        val readyDispatched = AtomicBoolean(false)
        fun dispatchReadyOnce() {
            if (readyDispatched.compareAndSet(false, true)) {
                runOnMainThread(onReady)
            }
        }

        val safeContext = try {
            activity.applicationContext ?: appContext
        } catch (_: Throwable) {
            appContext
        }

        // Pull live AdMob toggles & unit IDs from Firebase Remote Config in parallel
        RemoteAdConfigManager.fetchAndActivate(safeContext) { snapshot ->
            runOnMainThread {
                applyRemoteConfigSnapshot(snapshot)
                // Let the host re-sync banner divider/containers if Remote Config toggled ads live
                if (readyDispatched.get()) {
                    onReady()
                }
            }
        }

        try {
            val info = UserMessagingPlatform.getConsentInformation(safeContext)
            consentInformation = info

            if (info.canRequestAds() && remoteConfig().adsEnabled) {
                initializeMobileAdsSdk()
            }

            val params = ConsentRequestParameters.Builder()
                .setTagForUnderAgeOfConsent(false)
                .build()

            info.requestConsentInfoUpdate(
                activity,
                params,
                {
                    if (activity.isFinishing || activity.isDestroyed) {
                        if (info.canRequestAds() && remoteConfig().adsEnabled) {
                            initializeMobileAdsSdk()
                        }
                        dispatchReadyOnce()
                        return@requestConsentInfoUpdate
                    }
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { _ ->
                        if (info.canRequestAds() && remoteConfig().adsEnabled) {
                            initializeMobileAdsSdk()
                        }
                        dispatchReadyOnce()
                    }
                },
                { _ ->
                    if (info.canRequestAds() && remoteConfig().adsEnabled) {
                        initializeMobileAdsSdk()
                    }
                    dispatchReadyOnce()
                }
            )
        } catch (_: Throwable) {
            dispatchReadyOnce()
        }
    }

    private fun applyRemoteConfigSnapshot(snapshot: RemoteAdConfigSnapshot) {
        if (!snapshot.adsEnabled || !snapshot.bannerEnabled || progressRepo.isAdsRemoved()) {
            val container = bannerContainerRef?.get()
            if (container != null) {
                clearBannerContainer(container)
            } else {
                destroyBannerView()
            }
        }
        if (!snapshot.adsEnabled || !snapshot.interstitialEnabled || progressRepo.isAdsRemoved()) {
            interstitialAd = null
        }
        if (!snapshot.adsEnabled || !snapshot.rewardedEnabled) {
            rewardedAd = null
        }
        if (snapshot.adsEnabled && canRequestAdsSafe()) {
            initializeMobileAdsSdk()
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
                if (canRequestAdsSafe() && remoteConfig().adsEnabled) {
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
     * into [container]. Immediately hides and destroys any banner if ads are removed or disabled
     * via Firebase Remote Config.
     */
    fun attachAdaptiveBanner(activity: Activity, container: ViewGroup) {
        bannerActivityRef = WeakReference(activity)
        bannerContainerRef = WeakReference(container)

        if (!isBannerCurrentlyAllowed()) {
            clearBannerContainer(container)
            return
        }

        if (!isMobileAdsInitialized.get() || !canRequestAdsSafe()) {
            container.visibility = View.GONE
            return
        }

        loadBannerIntoContainer(activity, container)
    }

    /**
     * Pure, unit-testable check enforcing Remove-Ads entitlement, Firebase Remote Config switches,
     * and the dynamic interstitial cooldown (default 4 minutes / 240s) across Activity recreations
     * and cold process restarts.
     */
    fun canShowInterstitial(nowMs: Long = System.currentTimeMillis()): Boolean {
        val cfg = remoteConfig()
        if (progressRepo.isAdsRemoved() || !cfg.isInterstitialAllowed) return false
        return isCooldownElapsed(
            lastShownMs = readLastInterstitialShownAtMs(),
            nowMs = nowMs,
            cooldownMs = cfg.effectiveInterstitialCooldownMs
        )
    }

    /**
     * Records the timestamp when an interstitial was displayed into both process-wide shared
     * state and `SharedPreferences` so the cooldown holds across Activity launches and restarts.
     */
    fun recordInterstitialShown(nowMs: Long = System.currentTimeMillis()) {
        sharedLastInterstitialShownAtMs = nowMs
        completedSinceLastInterstitial.set(0)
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
     * 1. Ads are NOT removed and Firebase `ads_enabled` & `admob_interstitial_enabled` are true,
     * 2. Completed puzzles since last interstitial >= Firebase `interstitial_every_n_levels`,
     * 3. The dynamic cooldown has elapsed,
     * 4. An ad is already preloaded (never stalls the player waiting for network), and
     * 5. The host [activity] is active.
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

        val cfg = remoteConfig()
        if (progressRepo.isAdsRemoved() ||
            !cfg.isInterstitialAllowed ||
            activity.isFinishing ||
            activity.isDestroyed
        ) {
            dispatchDoneOnce()
            return
        }

        val completedCount = completedSinceLastInterstitial.incrementAndGet()
        if (completedCount < cfg.effectiveInterstitialEveryNLevels || !canShowInterstitial()) {
            preloadInterstitial()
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
     * Cleanly invokes [onUnavailable] when offline, disabled in Firebase, or no ad is ready.
     */
    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onUnavailable: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed || !remoteConfig().isRewardedAllowed) {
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
        val cfg = remoteConfig()
        if (!cfg.adsEnabled) return

        if (isMobileAdsInitialized.get()) {
            runOnMainThread {
                if (!progressRepo.isAdsRemoved()) {
                    if (cfg.isInterstitialAllowed) preloadInterstitial()
                    if (cfg.isBannerAllowed) attachPendingBannerIfAny()
                }
                if (cfg.isRewardedAllowed) preloadRewarded()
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
                    val latestCfg = remoteConfig()
                    if (!latestCfg.adsEnabled) return@runOnMainThread
                    if (!progressRepo.isAdsRemoved()) {
                        if (latestCfg.isInterstitialAllowed) preloadInterstitial()
                        if (latestCfg.isBannerAllowed) attachPendingBannerIfAny()
                    }
                    if (latestCfg.isRewardedAllowed) preloadRewarded()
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
        if (!isBannerCurrentlyAllowed()) {
            clearBannerContainer(container)
            return
        }
        val desiredUnitId = remoteConfig().resolveBannerUnitId(BuildConfig.DEBUG)
        if (bannerAdView != null && lastLoadedBannerUnitId == desiredUnitId && container.childCount > 0) {
            return
        }
        loadBannerIntoContainer(activity, container)
    }

    private fun loadBannerIntoContainer(activity: Activity, container: ViewGroup) {
        if (!isBannerCurrentlyAllowed() || activity.isFinishing || activity.isDestroyed) {
            clearBannerContainer(container)
            return
        }

        try {
            destroyBannerView()
            container.removeAllViews()

            val unitId = remoteConfig().resolveBannerUnitId(BuildConfig.DEBUG)
            lastLoadedBannerUnitId = unitId
            val adSize = computeAdaptiveBannerSize(activity, container)
            val adView = AdView(activity).apply {
                adUnitId = unitId
                setAdSize(adSize)
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        if (!isBannerCurrentlyAllowed()) {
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
        val cfg = remoteConfig()
        if (progressRepo.isAdsRemoved() ||
            !cfg.isInterstitialAllowed ||
            !isMobileAdsInitialized.get() ||
            !canRequestAdsSafe()
        ) {
            return
        }
        val unitId = cfg.resolveInterstitialUnitId(BuildConfig.DEBUG)
        if (interstitialAd != null && loadedInterstitialUnitId == unitId) {
            return
        }
        if (!isInterstitialLoading.compareAndSet(false, true)) {
            return
        }

        val safeContext = appContext.applicationContext ?: appContext
        runOnMainThread {
            try {
                InterstitialAd.load(
                    safeContext,
                    unitId,
                    AdRequest.Builder().build(),
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            isInterstitialLoading.set(false)
                            if (progressRepo.isAdsRemoved() || !remoteConfig().isInterstitialAllowed) {
                                interstitialAd = null
                                loadedInterstitialUnitId = null
                            } else {
                                interstitialAd = ad
                                loadedInterstitialUnitId = unitId
                            }
                        }

                        override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                            isInterstitialLoading.set(false)
                            interstitialAd = null
                            loadedInterstitialUnitId = null
                        }
                    }
                )
            } catch (_: Throwable) {
                isInterstitialLoading.set(false)
                interstitialAd = null
                loadedInterstitialUnitId = null
            }
        }
    }

    private fun preloadRewarded() {
        val cfg = remoteConfig()
        if (!cfg.isRewardedAllowed || !isMobileAdsInitialized.get() || !canRequestAdsSafe()) {
            return
        }
        val unitId = cfg.resolveRewardedUnitId(BuildConfig.DEBUG)
        if (rewardedAd != null && loadedRewardedUnitId == unitId) {
            return
        }
        if (!isRewardedLoading.compareAndSet(false, true)) {
            return
        }

        val safeContext = appContext.applicationContext ?: appContext
        runOnMainThread {
            try {
                RewardedAd.load(
                    safeContext,
                    unitId,
                    AdRequest.Builder().build(),
                    object : RewardedAdLoadCallback() {
                        override fun onAdLoaded(ad: RewardedAd) {
                            isRewardedLoading.set(false)
                            if (!remoteConfig().isRewardedAllowed) {
                                rewardedAd = null
                                loadedRewardedUnitId = null
                            } else {
                                rewardedAd = ad
                                loadedRewardedUnitId = unitId
                            }
                        }

                        override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                            isRewardedLoading.set(false)
                            rewardedAd = null
                            loadedRewardedUnitId = null
                        }
                    }
                )
            } catch (_: Throwable) {
                isRewardedLoading.set(false)
                rewardedAd = null
                loadedRewardedUnitId = null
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
        lastLoadedBannerUnitId = null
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
        private val completedSinceLastInterstitial = AtomicInteger(0)

        @Volatile
        private var interstitialAd: InterstitialAd? = null

        @Volatile
        private var loadedInterstitialUnitId: String? = null

        @Volatile
        private var rewardedAd: RewardedAd? = null

        @Volatile
        private var loadedRewardedUnitId: String? = null

        @Volatile
        private var sharedLastInterstitialShownAtMs: Long = NO_INTERSTITIAL_SHOWN

        internal fun resetCooldownForTest(context: Context? = null) {
            sharedLastInterstitialShownAtMs = NO_INTERSTITIAL_SHOWN
            completedSinceLastInterstitial.set(0)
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
