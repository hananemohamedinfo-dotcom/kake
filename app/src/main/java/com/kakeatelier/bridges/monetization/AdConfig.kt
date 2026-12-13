package com.kakeatelier.bridges.monetization

/**
 * Centralized Google AdMob & Google Play Billing configuration for KAKÉ — Pure Logic Bridges.
 *
 * Google Play & AdMob Policy Guardrails:
 * 1. Debug builds (`BuildConfig.DEBUG == true`) ALWAYS resolve to Google's official test ad unit
 *    IDs so local testing, emulators, and CI builds can never trigger invalid-traffic suspensions.
 * 2. Before generating a signed production release bundle (`.aab`), replace `PROD_BANNER_ID`,
 *    `PROD_INTERSTITIAL_ID`, and `PROD_REWARDED_ID` below AND `com.google.android.gms.ads.APPLICATION_ID`
 *    in `AndroidManifest.xml` with your live AdMob IDs (see `PLAY_STORE_LAUNCH_KIT.md`).
 * 3. Interstitial ads enforce a strict minimum 4-minute (`240_000L` ms) cooldown and are NEVER
 *    displayed on app launch, back press, or mid-puzzle.
 */
object AdConfig {
    // Official Google AdMob Test IDs (safe for development, QA, and automated tests)
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
    const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
    const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"

    // Replace with real AdMob Unit IDs before publishing production release
    const val PROD_BANNER_ID = TEST_BANNER_ID
    const val PROD_INTERSTITIAL_ID = TEST_INTERSTITIAL_ID
    const val PROD_REWARDED_ID = TEST_REWARDED_ID

    const val INTERSTITIAL_COOLDOWN_SECONDS = 240L
    const val INTERSTITIAL_COOLDOWN_MS = INTERSTITIAL_COOLDOWN_SECONDS * 1000L // Strict 4-minute cap
    const val DEFAULT_INTERSTITIAL_EVERY_N_LEVELS = 2
    const val PRODUCT_REMOVE_ADS = "remove_ads_forever"
    const val PRIVACY_POLICY_URL = "https://kakeatelier.github.io/kake-bridges/privacy.html"

    fun bannerUnitId(isDebug: Boolean): String = if (isDebug) TEST_BANNER_ID else PROD_BANNER_ID
    fun interstitialUnitId(isDebug: Boolean): String = if (isDebug) TEST_INTERSTITIAL_ID else PROD_INTERSTITIAL_ID
    fun rewardedUnitId(isDebug: Boolean): String = if (isDebug) TEST_REWARDED_ID else PROD_REWARDED_ID
}
