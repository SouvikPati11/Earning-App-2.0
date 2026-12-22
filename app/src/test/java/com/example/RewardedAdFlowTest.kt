package com.example

import com.example.data.remote.BackendClientProvider
import com.example.domain.AdRewardFlowPolicy
import com.example.ui.viewmodel.AdRewardVerificationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardedAdFlowTest {

    @Test
    fun precheckRewardedAdStart_failsClosedWhenBackendNotConfigured() {
        val result = AdRewardFlowPolicy.precheckRewardedAdStart(
            backendConfigured = false,
            adsEnabled = true,
            cooldownSecondsRemaining = 0L
        )
        assertTrue(result.isFailure)
        assertEquals(
            AdRewardFlowPolicy.BACKEND_NOT_CONFIGURED_MESSAGE,
            result.exceptionOrNull()?.message
        )
    }

    @Test
    fun precheckRewardedAdStart_rejectsPausedAdsAndActiveCooldown() {
        val paused = AdRewardFlowPolicy.precheckRewardedAdStart(
            backendConfigured = true,
            adsEnabled = false,
            cooldownSecondsRemaining = 0L
        )
        assertTrue(paused.isFailure)

        val cooling = AdRewardFlowPolicy.precheckRewardedAdStart(
            backendConfigured = true,
            adsEnabled = true,
            cooldownSecondsRemaining = 45L
        )
        assertTrue(cooling.isFailure)
        assertTrue(cooling.exceptionOrNull()?.message.orEmpty().contains("45"))

        val ready = AdRewardFlowPolicy.precheckRewardedAdStart(
            backendConfigured = true,
            adsEnabled = true,
            cooldownSecondsRemaining = 0L
        )
        assertTrue(ready.isSuccess)
    }

    @Test
    fun formatDualCreditMessage_includesDiamondOnlyWhenCredited() {
        assertEquals(
            "Reward Successful! +20 BCP Points added to your wallet.",
            AdRewardFlowPolicy.formatDualCreditMessage("Reward Successful!", 20L, 0L)
        )
        assertEquals(
            "Reward Successful! +20 BCP Points and +1 Diamond added to your wallet.",
            AdRewardFlowPolicy.formatDualCreditMessage("Reward Successful!", 20L, 1L)
        )
        assertEquals(
            "Reward Successful! +20 BCP Points and +5 Diamonds added to your wallet.",
            AdRewardFlowPolicy.formatDualCreditMessage("Reward Successful!", 20L, 5L)
        )
        assertEquals(
            "Reward Successful! +20 BCP Points and +10 Diamonds added to your wallet.",
            AdRewardFlowPolicy.formatDualCreditMessage(rewardBcp = 20L, diamondReward = 10L)
        )
        assertEquals(
            "Credited: +0 BCP Points added to your wallet.",
            AdRewardFlowPolicy.formatDualCreditMessage("Credited:", -10L, -3L)
        )
    }

    @Test
    fun resolveDialogDiamondAmount_neverFalselyClaimsUncreditedDiamonds() {
        // Pre-credit preview shows configured Diamond bonus
        assertEquals(
            5L,
            AdRewardFlowPolicy.resolveDialogDiamondAmount(
                configuredDiamonds = 5L,
                creditedDiamonds = null,
                isCredited = false
            )
        )
        // Post-credit with server-credited Diamond bonus shows exact server value
        assertEquals(
            5L,
            AdRewardFlowPolicy.resolveDialogDiamondAmount(
                configuredDiamonds = 5L,
                creditedDiamonds = 5L,
                isCredited = true
            )
        )
        // Post-credit when server credited 0 Diamonds (fault-isolated / disabled) shows 0
        assertEquals(
            0L,
            AdRewardFlowPolicy.resolveDialogDiamondAmount(
                configuredDiamonds = 5L,
                creditedDiamonds = 0L,
                isCredited = true
            )
        )
        // Post-credit when Diamond outcome unknown shows 0 rather than guessing configured value
        assertEquals(
            0L,
            AdRewardFlowPolicy.resolveDialogDiamondAmount(
                configuredDiamonds = 5L,
                creditedDiamonds = null,
                isCredited = true
            )
        )
    }

    @Test
    fun isDuplicateClaimId_blocksRepeatedCallbacks() {
        val processed = setOf("ad_claim_1", "ad_claim_2")
        assertTrue(AdRewardFlowPolicy.isDuplicateClaimId(processed, "ad_claim_1"))
        assertTrue(AdRewardFlowPolicy.isDuplicateClaimId(processed, " ad_claim_2 "))
        assertFalse(AdRewardFlowPolicy.isDuplicateClaimId(processed, "ad_claim_3"))
        assertFalse(AdRewardFlowPolicy.isDuplicateClaimId(processed, ""))
    }

    @Test
    fun shouldAutoRetryPending_enforcesRetryCap() {
        assertTrue(AdRewardFlowPolicy.shouldAutoRetryPending(0, maxAttempts = 3))
        assertTrue(AdRewardFlowPolicy.shouldAutoRetryPending(2, maxAttempts = 3))
        assertFalse(AdRewardFlowPolicy.shouldAutoRetryPending(3, maxAttempts = 3))
        assertFalse(AdRewardFlowPolicy.shouldAutoRetryPending(-1, maxAttempts = 3))
    }

    @Test
    fun backendClientProvider_reflectsBuildConfigUrlFailClosed() {
        assertEquals(BuildConfig.BACKEND_BASE_URL.isNotBlank(), BackendClientProvider.isConfigured())
    }

    @Test
    fun creditedState_supportsDualRewardWithBackwardCompatibleDefault() {
        val bcpOnly = AdRewardVerificationState.Credited(amountBcp = 20L, claimId = "c1")
        assertEquals(20L, bcpOnly.amountBcp)
        assertEquals(0L, bcpOnly.amountDiamonds)

        val dual = AdRewardVerificationState.Credited(amountBcp = 20L, claimId = "c2", amountDiamonds = 10L)
        assertEquals(20L, dual.amountBcp)
        assertEquals(10L, dual.amountDiamonds)
    }
}
