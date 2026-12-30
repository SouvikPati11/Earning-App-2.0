package com.example

import com.example.data.model.LeaderboardType
import com.example.domain.ActionInterstitialConfig
import com.example.domain.ActionInterstitialRequest
import com.example.domain.ActionInterstitialSessionTracker
import com.example.domain.AdRewardFlowPolicy
import com.example.domain.WithdrawalEligibilitySourcePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FiveUpdatesRegressionTest {

    @Test
    fun `withdrawal eligibility counts all valid BCP sources including legacy withdrawableEligible false`() {
        val eligibleSources = listOf(
            "SCRATCH_CARD",
            "SPIN_WHEEL",
            "DAILY_CHECKIN",
            "TASK_REWARD",
            "QUIZ_REWARD",
            "ADMOB_REWARD",
            "UNITY_AD_REWARD",
            "META_AD_REWARD",
            "MINI_GAME_REWARD",
            "WINNER_AD_BONUS",
            "LUDO_MATCH",
            "CHAMPION_BONUS",
            "GAME_POINTS_BONUS",
            "CAMPAIGN",
            "ADMIN_ADJUSTMENT"
        )
        eligibleSources.forEach { src ->
            assertTrue(
                "$src should be eligible even with withdrawableEligible=false",
                WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                    type = "CREDIT",
                    source = src,
                    status = "COMPLETED",
                    withdrawableEligible = false,
                    currencyBucket = "BCP"
                )
            )
        }

        val excludedSources = listOf(
            "REFERRAL",
            "REFERRAL_BONUS",
            "FIXED_BCP",
            "FIXED_BONUS",
            "FIXED_REWARD",
            "WITHDRAWAL",
            "REMOVE_ADS",
            "BCP_TO_DIAMOND_CONVERSION",
            "UNKNOWN_CUSTOM_SOURCE"
        )
        excludedSources.forEach { src ->
            assertFalse(
                "$src must be excluded from withdrawal eligibility",
                WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                    type = "CREDIT",
                    source = src,
                    status = "COMPLETED",
                    withdrawableEligible = true,
                    currencyBucket = "BCP"
                )
            )
        }

        assertFalse(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "ADMOB_REWARD",
                status = "COMPLETED",
                withdrawableEligible = true,
                verificationMode = "CLIENT_CALLBACK",
                ssvVerified = false
            )
        )
    }

    @Test
    fun `ranking filter labels match User Panel specification while keeping API keys`() {
        assertEquals("Today Most Earning", LeaderboardType.TODAY_EARNING.label)
        assertEquals("TODAY_EARNING", LeaderboardType.TODAY_EARNING.apiKey)
        assertEquals("Highest BCP", LeaderboardType.HIGH_BCP.label)
        assertEquals("HIGH_BCP", LeaderboardType.HIGH_BCP.apiKey)
        assertEquals("Most Refer", LeaderboardType.MOST_REFER.label)
        assertEquals("MOST_REFER", LeaderboardType.MOST_REFER.apiKey)
    }

    @Test
    fun `action interstitial tracker protects critical flows and honors cooldown and cap`() {
        val tracker = ActionInterstitialSessionTracker()
        val cfg = ActionInterstitialConfig(cooldownSeconds = 60L, maxPerSession = 2, rapidTapDebounceMs = 2_000L)

        // Safe placements allowed
        assertTrue(ActionInterstitialSessionTracker.isSafePlacement("open_referral"))
        assertTrue(ActionInterstitialSessionTracker.isSafePlacement("open_notifications"))
        assertTrue(ActionInterstitialSessionTracker.isSafePlacement("open_support"))
        assertTrue(ActionInterstitialSessionTracker.isSafePlacement("open_wallet_history"))

        // Critical flows strictly blocked
        listOf(
            "youtube_video",
            "quiz_answer",
            "quiz_complete",
            "task_proof",
            "withdraw_submit",
            "payment_checkout",
            "auth_login",
            "admin_panel",
            "ludo_match"
        ).forEach { blocked ->
            assertFalse("$blocked must be blocked", ActionInterstitialSessionTracker.isSafePlacement(blocked))
            val dec = tracker.evaluate(
                cfg,
                ActionInterstitialRequest(
                    placementTag = blocked,
                    adsGloballyEnabled = true,
                    removeAdsUnlocked = false,
                    hasInFlightTransactionOrClaim = false,
                    nowMs = 10_000L
                )
            )
            assertFalse(dec.shouldShow)
        }

        // First safe call eligible
        assertTrue(
            tracker.evaluate(
                cfg,
                ActionInterstitialRequest("open_referral", true, false, false, 10_000L)
            ).shouldShow
        )

        // No-fill does NOT consume cooldown or session cap
        tracker.markAdDisplayStarted(10_000L)
        // Rapid tap debounced while within 2s
        assertEquals(
            "ad_in_flight",
            tracker.evaluate(cfg, ActionInterstitialRequest("open_support", true, false, false, 10_500L)).reason
        )
        tracker.markAdDisplayCompleted(10_800L, actuallyShown = false)
        assertEquals(0, tracker.shownCount())
        assertEquals(
            "rapid_tap_debounced",
            tracker.evaluate(cfg, ActionInterstitialRequest("open_support", true, false, false, 11_000L)).reason
        )
        assertTrue(
            tracker.evaluate(cfg, ActionInterstitialRequest("open_support", true, false, false, 13_000L)).shouldShow
        )

        // Shown ad DOES consume cooldown & session count
        tracker.markAdDisplayStarted(13_000L)
        tracker.markAdDisplayCompleted(13_500L, actuallyShown = true)
        assertEquals(1, tracker.shownCount())
        assertEquals(
            "cooldown_active",
            tracker.evaluate(cfg, ActionInterstitialRequest("open_terms", true, false, false, 30_000L)).reason
        )
        assertTrue(
            tracker.evaluate(cfg, ActionInterstitialRequest("open_terms", true, false, false, 74_000L)).shouldShow
        )

        // Second shown ad hits session cap (maxPerSession = 2)
        tracker.markAdDisplayStarted(74_000L)
        tracker.markAdDisplayCompleted(74_500L, actuallyShown = true)
        assertEquals(
            "session_cap_reached",
            tracker.evaluate(cfg, ActionInterstitialRequest("open_privacy", true, false, false, 200_000L)).reason
        )

        // Remove Ads and in-flight transactions always block
        tracker.resetSession()
        assertEquals(
            "remove_ads_unlocked",
            tracker.evaluate(cfg, ActionInterstitialRequest("open_support", true, true, false, 10_000L)).reason
        )
        assertEquals(
            "sensitive_action_in_flight",
            tracker.evaluate(cfg, ActionInterstitialRequest("open_support", true, false, true, 10_000L)).reason
        )
    }

    @Test
    fun `dual credit message and pending SSV retry schedule remain accurate`() {
        assertEquals(
            "Reward Successful! +15 BCP Points added to your wallet.",
            AdRewardFlowPolicy.formatDualCreditMessage("Reward Successful!", 15L, 0L)
        )
        assertEquals(
            "Reward Successful! +15 BCP Points and +2 Diamonds added to your wallet.",
            AdRewardFlowPolicy.formatDualCreditMessage("Reward Successful!", 15L, 2L)
        )
        assertTrue(AdRewardFlowPolicy.pendingSsvRetryDelayMs(0) != null)
        assertTrue(AdRewardFlowPolicy.pendingSsvRetryDelayMs(99) == null)
    }
}
