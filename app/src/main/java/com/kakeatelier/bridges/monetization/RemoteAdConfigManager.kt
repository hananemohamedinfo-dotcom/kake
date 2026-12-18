package com.kakeatelier.bridges.monetization

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import com.kakeatelier.bridges.BuildConfig

/**
 * Immutable snapshot of all Firebase Remote Config parameters controlling AdMob and Privacy Policy.
 * Every switch can be updated live from Firebase Console (Project `kake-app-7f4dd`) without
 * releasing a new APK/AAB.
 */
data class RemoteAdConfigSnapshot(
    val adsEnabled: Boolean = false,
    val adsTestMode: Boolean = true,
    val bannerEnabled: Boolean = false,
    val interstitialEnabled: Boolean = false,
    val rewardedEnabled: Boolean = false,
    val bannerUnitId: String = AdConfig.TEST_BANNER_ID,
    val interstitialUnitId: String = AdConfig.TEST_INTERSTITIAL_ID,
    val rewardedUnitId: String = AdConfig.TEST_REWARDED_ID,
    val interstitialCooldownSeconds: Long = AdConfig.INTERSTITIAL_COOLDOWN_SECONDS,
    val interstitialEveryNLevels: Int = AdConfig.DEFAULT_INTERSTITIAL_EVERY_N_LEVELS,
    val privacyPolicyUrl: String = ""
) {
    /** Enforces a minimum 30-second cooldown floor for Google Play & AdMob UX safety. */
    val effectiveInterstitialCooldownMs: Long
        get() = interstitialCooldownSeconds.coerceAtLeast(MIN_COOLDOWN_SECONDS) * 1000L

    val effectiveInterstitialEveryNLevels: Int
        get() = interstitialEveryNLevels.coerceAtLeast(1)

    val isBannerAllowed: Boolean
        get() = adsEnabled && bannerEnabled

    val isInterstitialAllowed: Boolean
        get() = adsEnabled && interstitialEnabled

    val isRewardedAllowed: Boolean
        get() = adsEnabled && rewardedEnabled

    /**
     * Resolves the active Banner Ad Unit ID.
     * - Debug builds ALWAYS use Google's official test ID (prevents AdMob invalid-traffic bans).
     * - When `ads_test_mode == true` in Firebase, forces Google's official test ID even on release builds.
     * - Otherwise uses Firebase's `admob_banner_unit_id` (falling back safely if blank/invalid).
     */
    fun resolveBannerUnitId(isDebugBuild: Boolean = BuildConfig.DEBUG): String {
        if (isDebugBuild || adsTestMode) return AdConfig.TEST_BANNER_ID
        return sanitizeAdUnitId(bannerUnitId, fallback = AdConfig.PROD_BANNER_ID)
    }

    fun resolveInterstitialUnitId(isDebugBuild: Boolean = BuildConfig.DEBUG): String {
        if (isDebugBuild || adsTestMode) return AdConfig.TEST_INTERSTITIAL_ID
        return sanitizeAdUnitId(interstitialUnitId, fallback = AdConfig.PROD_INTERSTITIAL_ID)
    }

    fun resolveRewardedUnitId(isDebugBuild: Boolean = BuildConfig.DEBUG): String {
        if (isDebugBuild || adsTestMode) return AdConfig.TEST_REWARDED_ID
        return sanitizeAdUnitId(rewardedUnitId, fallback = AdConfig.PROD_REWARDED_ID)
    }

    /** Returns an external HTTPS privacy policy URL if configured in Firebase, else null (use built-in offline viewer). */
    fun resolveExternalPrivacyPolicyUrl(): String? {
        val trimmed = privacyPolicyUrl.trim()
        return if (trimmed.startsWith("https://")) trimmed else null
    }

    companion object {
        const val MIN_COOLDOWN_SECONDS = 30L

        internal fun sanitizeAdUnitId(raw: String?, fallback: String): String {
            val trimmed = raw?.trim().orEmpty()
            return if (trimmed.startsWith("ca-app-pub-") && trimmed.contains("/")) {
                trimmed
            } else {
                fallback
            }
        }
    }
}

/**
 * Coordinates Firebase Remote Config fetching, local caching, and live callbacks for AdMob controls.
 *
 * Zero-crash guarantees:
 * - Works smoothly in pure JVM unit tests (no Android runtime required).
 * - Works safely even before `google-services.json` includes `com.kakeatelier.bridges`
 *   (falls back to cached SharedPreferences or safe defaults).
 * - Automatically persists every fetched snapshot to SharedPreferences so offline launches
 *   continue honoring the latest Firebase console switches (`ads_enabled`, `ads_test_mode`, etc.).
 */
object RemoteAdConfigManager {

    const val KEY_ADS_ENABLED = "ads_enabled"
    const val KEY_ADS_TEST_MODE = "ads_test_mode"
    const val KEY_BANNER_ENABLED = "admob_banner_enabled"
    const val KEY_INTERSTITIAL_ENABLED = "admob_interstitial_enabled"
    const val KEY_REWARDED_ENABLED = "admob_rewarded_enabled"
    const val KEY_BANNER_UNIT_ID = "admob_banner_unit_id"
    const val KEY_INTERSTITIAL_UNIT_ID = "admob_interstitial_unit_id"
    const val KEY_REWARDED_UNIT_ID = "admob_rewarded_unit_id"
    const val KEY_INTERSTITIAL_COOLDOWN_SEC = "interstitial_cooldown_seconds"
    const val KEY_INTERSTITIAL_EVERY_N = "interstitial_every_n_levels"
    const val KEY_PRIVACY_POLICY_URL = "privacy_policy_url"

    private const val PREFS_NAME = "kake_remote_ad_config_v1"
    private const val FETCH_INTERVAL_DEBUG_SEC = 0L
    private const val FETCH_INTERVAL_RELEASE_SEC = 300L
    private const val FETCH_TIMEOUT_SEC = 12L

    @Volatile
    private var cachedSnapshot: RemoteAdConfigSnapshot? = null

    @Volatile
    private var testOverrideSnapshot: RemoteAdConfigSnapshot? = null

    fun currentSnapshot(context: Context? = null): RemoteAdConfigSnapshot {
        testOverrideSnapshot?.let { return it }
        cachedSnapshot?.let { return it }
        val loaded = context?.let { readFromPrefs(it) } ?: RemoteAdConfigSnapshot()
        cachedSnapshot = loaded
        return loaded
    }

    /**
     * Fetches and activates latest AdMob switches from Firebase Remote Config asynchronously.
     * Invokes [onUpdated] on completion (even on offline fallback) with the active snapshot.
     */
    fun fetchAndActivate(
        context: Context,
        onUpdated: ((RemoteAdConfigSnapshot) -> Unit)? = null
    ) {
        val appContext = try {
            context.applicationContext ?: context
        } catch (_: Throwable) {
            context
        }

        // Prime cache from SharedPreferences immediately for instant startup decisions.
        val initial = currentSnapshot(appContext)

        try {
            val apps = FirebaseApp.getApps(appContext)
            if (apps.isEmpty()) {
                // Attempt default initialization (succeeds once matching google-services.json is bundled)
                val initApp = FirebaseApp.initializeApp(appContext)
                if (initApp == null) {
                    onUpdated?.invoke(initial)
                    return
                }
            }

            val remoteConfig = FirebaseRemoteConfig.getInstance()
            val settings = FirebaseRemoteConfigSettings.Builder()
                .setMinimumFetchIntervalInSeconds(
                    if (BuildConfig.DEBUG) FETCH_INTERVAL_DEBUG_SEC else FETCH_INTERVAL_RELEASE_SEC
                )
                .setFetchTimeoutInSeconds(FETCH_TIMEOUT_SEC)
                .build()
            remoteConfig.setConfigSettingsAsync(settings)
            remoteConfig.setDefaultsAsync(defaultValuesMap())

            remoteConfig.fetchAndActivate().addOnCompleteListener {
                val snapshot = try {
                    extractSnapshot(remoteConfig)
                } catch (_: Throwable) {
                    initial
                }
                cachedSnapshot = snapshot
                persistToPrefs(appContext, snapshot)
                onUpdated?.invoke(snapshot)
            }
        } catch (_: Throwable) {
            onUpdated?.invoke(initial)
        }
    }

    fun defaultValuesMap(): Map<String, Any> = mapOf(
        KEY_ADS_ENABLED to true,
        KEY_ADS_TEST_MODE to true,
        KEY_BANNER_ENABLED to true,
        KEY_INTERSTITIAL_ENABLED to true,
        KEY_REWARDED_ENABLED to true,
        KEY_BANNER_UNIT_ID to AdConfig.TEST_BANNER_ID,
        KEY_INTERSTITIAL_UNIT_ID to AdConfig.TEST_INTERSTITIAL_ID,
        KEY_REWARDED_UNIT_ID to AdConfig.TEST_REWARDED_ID,
        KEY_INTERSTITIAL_COOLDOWN_SEC to AdConfig.INTERSTITIAL_COOLDOWN_SECONDS,
        KEY_INTERSTITIAL_EVERY_N to AdConfig.DEFAULT_INTERSTITIAL_EVERY_N_LEVELS.toLong(),
        KEY_PRIVACY_POLICY_URL to ""
    )

    private fun extractSnapshot(rc: FirebaseRemoteConfig): RemoteAdConfigSnapshot {
        return RemoteAdConfigSnapshot(
            adsEnabled = rc.getBoolean(KEY_ADS_ENABLED),
            adsTestMode = rc.getBoolean(KEY_ADS_TEST_MODE),
            bannerEnabled = rc.getBoolean(KEY_BANNER_ENABLED),
            interstitialEnabled = rc.getBoolean(KEY_INTERSTITIAL_ENABLED),
            rewardedEnabled = rc.getBoolean(KEY_REWARDED_ENABLED),
            bannerUnitId = rc.getString(KEY_BANNER_UNIT_ID),
            interstitialUnitId = rc.getString(KEY_INTERSTITIAL_UNIT_ID),
            rewardedUnitId = rc.getString(KEY_REWARDED_UNIT_ID),
            interstitialCooldownSeconds = rc.getLong(KEY_INTERSTITIAL_COOLDOWN_SEC)
                .takeIf { it > 0L } ?: AdConfig.INTERSTITIAL_COOLDOWN_SECONDS,
            interstitialEveryNLevels = rc.getLong(KEY_INTERSTITIAL_EVERY_N)
                .toInt().coerceAtLeast(1),
            privacyPolicyUrl = rc.getString(KEY_PRIVACY_POLICY_URL).orEmpty()
        )
    }

    private fun readFromPrefs(context: Context): RemoteAdConfigSnapshot {
        return try {
            val prefs = (context.applicationContext ?: context)
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            RemoteAdConfigSnapshot(
                adsEnabled = prefs.getBoolean(KEY_ADS_ENABLED, true),
                adsTestMode = prefs.getBoolean(KEY_ADS_TEST_MODE, true),
                bannerEnabled = prefs.getBoolean(KEY_BANNER_ENABLED, true),
                interstitialEnabled = prefs.getBoolean(KEY_INTERSTITIAL_ENABLED, true),
                rewardedEnabled = prefs.getBoolean(KEY_REWARDED_ENABLED, true),
                bannerUnitId = prefs.getString(KEY_BANNER_UNIT_ID, AdConfig.TEST_BANNER_ID)
                    ?: AdConfig.TEST_BANNER_ID,
                interstitialUnitId = prefs.getString(KEY_INTERSTITIAL_UNIT_ID, AdConfig.TEST_INTERSTITIAL_ID)
                    ?: AdConfig.TEST_INTERSTITIAL_ID,
                rewardedUnitId = prefs.getString(KEY_REWARDED_UNIT_ID, AdConfig.TEST_REWARDED_ID)
                    ?: AdConfig.TEST_REWARDED_ID,
                interstitialCooldownSeconds = prefs.getLong(
                    KEY_INTERSTITIAL_COOLDOWN_SEC,
                    AdConfig.INTERSTITIAL_COOLDOWN_SECONDS
                ),
                interstitialEveryNLevels = prefs.getInt(
                    KEY_INTERSTITIAL_EVERY_N,
                    AdConfig.DEFAULT_INTERSTITIAL_EVERY_N_LEVELS
                ).coerceAtLeast(1),
                privacyPolicyUrl = prefs.getString(KEY_PRIVACY_POLICY_URL, "") ?: ""
            )
        } catch (_: Throwable) {
            RemoteAdConfigSnapshot()
        }
    }

    private fun persistToPrefs(context: Context, snapshot: RemoteAdConfigSnapshot) {
        try {
            val prefs = (context.applicationContext ?: context)
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putBoolean(KEY_ADS_ENABLED, snapshot.adsEnabled)
                .putBoolean(KEY_ADS_TEST_MODE, snapshot.adsTestMode)
                .putBoolean(KEY_BANNER_ENABLED, snapshot.bannerEnabled)
                .putBoolean(KEY_INTERSTITIAL_ENABLED, snapshot.interstitialEnabled)
                .putBoolean(KEY_REWARDED_ENABLED, snapshot.rewardedEnabled)
                .putString(KEY_BANNER_UNIT_ID, snapshot.bannerUnitId)
                .putString(KEY_INTERSTITIAL_UNIT_ID, snapshot.interstitialUnitId)
                .putString(KEY_REWARDED_UNIT_ID, snapshot.rewardedUnitId)
                .putLong(KEY_INTERSTITIAL_COOLDOWN_SEC, snapshot.interstitialCooldownSeconds)
                .putInt(KEY_INTERSTITIAL_EVERY_N, snapshot.interstitialEveryNLevels)
                .putString(KEY_PRIVACY_POLICY_URL, snapshot.privacyPolicyUrl)
                .apply()
        } catch (_: Throwable) {
            // Safe no-op in pure JVM tests.
        }
    }

    internal fun setSnapshotForTest(snapshot: RemoteAdConfigSnapshot?) {
        testOverrideSnapshot = snapshot
        cachedSnapshot = snapshot
    }
}
