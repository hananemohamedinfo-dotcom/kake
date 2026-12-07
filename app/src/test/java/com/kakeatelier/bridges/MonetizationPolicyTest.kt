package com.kakeatelier.bridges

import com.kakeatelier.bridges.monetization.AdConfig
import com.kakeatelier.bridges.monetization.ConsentAndAdsManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonetizationPolicyTest {

    @Test
    fun adConfig_forcesOfficialGoogleTestIdsInDebugMode() {
        assertEquals("ca-app-pub-3940256099942544~3347511713", AdConfig.TEST_APP_ID)
        assertEquals("ca-app-pub-3940256099942544/6300978111", AdConfig.TEST_BANNER_ID)
        assertEquals("ca-app-pub-3940256099942544/1033173712", AdConfig.TEST_INTERSTITIAL_ID)
        assertEquals("ca-app-pub-3940256099942544/5224354917", AdConfig.TEST_REWARDED_ID)

        assertEquals(AdConfig.TEST_BANNER_ID, AdConfig.bannerUnitId(isDebug = true))
        assertEquals(AdConfig.TEST_INTERSTITIAL_ID, AdConfig.interstitialUnitId(isDebug = true))
        assertEquals(AdConfig.TEST_REWARDED_ID, AdConfig.rewardedUnitId(isDebug = true))

        // Production IDs must return PROD_* constants and follow valid AdMob unit syntax
        assertEquals(AdConfig.PROD_BANNER_ID, AdConfig.bannerUnitId(isDebug = false))
        assertEquals(AdConfig.PROD_INTERSTITIAL_ID, AdConfig.interstitialUnitId(isDebug = false))
        assertEquals(AdConfig.PROD_REWARDED_ID, AdConfig.rewardedUnitId(isDebug = false))
        assertTrue(AdConfig.bannerUnitId(isDebug = false).startsWith("ca-app-pub-"))
        assertTrue(AdConfig.interstitialUnitId(isDebug = false).startsWith("ca-app-pub-"))
        assertTrue(AdConfig.rewardedUnitId(isDebug = false).startsWith("ca-app-pub-"))
    }

    @Test
    fun adConfig_enforcesFourMinuteCooldownProductSkuAndHttpsPrivacyUrl() {
        assertEquals(
            "Interstitial cooldown MUST be strictly 4 minutes (240_000 ms)",
            240_000L,
            AdConfig.INTERSTITIAL_COOLDOWN_MS
        )
        assertEquals("remove_ads_forever", AdConfig.PRODUCT_REMOVE_ADS)
        assertTrue(
            "Privacy policy URL must use HTTPS",
            AdConfig.PRIVACY_POLICY_URL.startsWith("https://")
        )
    }

    @Test
    fun interstitialCooldown_neverPermitsBackToBackInterstitials() {
        ConsentAndAdsManager.resetCooldownForTest()
        val t0 = 1_700_000_000_000L

        // Before any interstitial has been shown (-1L), first post-victory interstitial is permitted
        assertTrue(
            "First eligible post-victory interstitial should be allowed when none shown yet",
            ConsentAndAdsManager.isCooldownElapsed(lastShownMs = -1L, nowMs = t0)
        )

        // Immediately after showing (back-to-back = 0ms elapsed) -> STRICTLY BLOCKED
        assertFalse(
            "Back-to-back interstitial at 0ms MUST be blocked",
            ConsentAndAdsManager.isCooldownElapsed(lastShownMs = t0, nowMs = t0)
        )
        // 1ms, 15s (e.g. closing Daily & solving Practice), 60s, 3m59.999s -> ALL BLOCKED
        assertFalse(ConsentAndAdsManager.isCooldownElapsed(lastShownMs = t0, nowMs = t0 + 1L))
        assertFalse(ConsentAndAdsManager.isCooldownElapsed(lastShownMs = t0, nowMs = t0 + 15_000L))
        assertFalse(ConsentAndAdsManager.isCooldownElapsed(lastShownMs = t0, nowMs = t0 + 60_000L))
        assertFalse(ConsentAndAdsManager.isCooldownElapsed(lastShownMs = t0, nowMs = t0 + 180_000L))
        assertFalse(
            "Interstitial at 239_999ms (1ms before 4-minute cap) MUST be blocked",
            ConsentAndAdsManager.isCooldownElapsed(lastShownMs = t0, nowMs = t0 + AdConfig.INTERSTITIAL_COOLDOWN_MS - 1L)
        )

        // Clock moving backward (NTP sync skew) -> BLOCKED
        assertFalse(
            "Backward clock skew must not trigger back-to-back interstitial",
            ConsentAndAdsManager.isCooldownElapsed(lastShownMs = t0, nowMs = t0 - 5_000L)
        )

        // Exact 4-minute boundary (240_000ms) -> ALLOWED
        assertTrue(
            "Interstitial at exact 4-minute boundary (240_000ms) should be permitted",
            ConsentAndAdsManager.isCooldownElapsed(lastShownMs = t0, nowMs = t0 + AdConfig.INTERSTITIAL_COOLDOWN_MS)
        )

        // After second show at t1 = t0 + 240_000L, immediate retry is blocked again
        val t1 = t0 + AdConfig.INTERSTITIAL_COOLDOWN_MS
        assertFalse(ConsentAndAdsManager.isCooldownElapsed(lastShownMs = t1, nowMs = t1 + 10_000L))
        assertTrue(ConsentAndAdsManager.isCooldownElapsed(lastShownMs = t1, nowMs = t1 + 300_000L))
    }
}
