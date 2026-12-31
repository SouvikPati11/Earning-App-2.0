package com.example

import com.example.data.model.MiniGameKeys
import com.example.data.model.MiniGameRule
import com.example.data.model.MiniGamesConfigPayload
import com.example.domain.WithdrawalEligibilitySourcePolicy
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FiveIssuesRegressionTest {

    @Test
    fun `mini games config encoded with encodeDefaults emits explicit rewardBcp even when matching data class default`() {
        val payload = MiniGamesConfigPayload(
            games = listOf(
                MiniGameRule(
                    gameKey = MiniGameKeys.QUIZ,
                    title = "Quiz",
                    subtitle = "Answer MCQs",
                    enabled = true,
                    rewardBcp = 15L, // Matches MiniGameRule default!
                    timeLimitSeconds = 0L,
                    interstitialEnabled = true,
                    rewardedAdEnabled = false,
                    dailyRewardLimit = 5L
                )
            )
        )

        val defaultOmitJson = Json { ignoreUnknownKeys = true }.encodeToString(payload)
        assertFalse(
            "Without encodeDefaults=true, rewardBcp=15L was silently omitted",
            defaultOmitJson.contains("\"rewardBcp\":15")
        )

        val fixedJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }.encodeToString(payload)
        assertTrue(
            "With encodeDefaults=true, rewardBcp=15L must be persisted explicitly",
            fixedJson.contains("\"rewardBcp\":15")
        )
        assertTrue(
            "With encodeDefaults=true, gameKey must be persisted explicitly",
            fixedJson.contains("\"gameKey\":\"quiz\"")
        )
    }

    @Test
    fun `withdrawal eligibility policy accepts AUTO_VIEW_60S task rewards and excludes unverified callbacks, referral, and fixed bonus`() {
        assertTrue(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "TASK_REWARD",
                status = "COMPLETED",
                withdrawableEligible = true,
                currencyBucket = "BCP",
                verificationMode = "AUTO_VIEW_60S",
                ssvVerified = false
            )
        )
        assertTrue(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "SCRATCH_CARD",
                status = "COMPLETED",
                withdrawableEligible = false,
                currencyBucket = "BCP"
            )
        )
        assertFalse(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "ADMOB_REWARD",
                status = "COMPLETED",
                withdrawableEligible = true,
                currencyBucket = "BCP",
                verificationMode = "CLIENT_CALLBACK",
                ssvVerified = false
            )
        )
        assertFalse(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "REFERRAL_BONUS",
                status = "COMPLETED",
                withdrawableEligible = true,
                currencyBucket = "BCP"
            )
        )
        assertFalse(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "FIXED_BCP",
                status = "COMPLETED",
                withdrawableEligible = true,
                currencyBucket = "BCP"
            )
        )
    }
}
