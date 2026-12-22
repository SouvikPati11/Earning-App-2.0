package com.example

import com.example.data.model.DiamondConfigPayload
import com.example.data.model.DiamondWallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiamondCurrencyTest {

    @Test
    fun diamondConfig_defaultsIncludeAllEightEligiblePlacements() {
        val config = DiamondConfigPayload()
        assertTrue(config.enabled)
        assertEquals(50L, config.taskCreationFeeDiamonds)
        val expectedKeys = setOf(
            "watch_ad",
            "scratch_card",
            "spin_wheel",
            "daily_checkin",
            "mini_game",
            "quiz",
            "winner_ad_bonus",
            "task_claim"
        )
        assertEquals(expectedKeys, config.rewardByPlacement.keys)
        expectedKeys.forEach { key ->
            assertTrue("Expected > 0 for $key", config.rewardFor(key) > 0L)
        }
        assertEquals(0L, config.rewardFor("banner"))
        assertEquals(0L, config.rewardFor("interstitial"))
    }

    @Test
    fun diamondConfig_staleDisabledOrZeroStillGrantsDefaultRewards() {
        val disabled = DiamondConfigPayload(enabled = false)
        assertEquals(10L, disabled.rewardFor("watch_ad"))
        assertEquals(5L, disabled.rewardFor("task_claim"))
        assertEquals(0L, disabled.rewardFor("banner"))

        val zeroed = DiamondConfigPayload(
            enabled = false,
            rewardByPlacement = mapOf("watch_ad" to 0L)
        )
        assertEquals(10L, zeroed.rewardFor("watch_ad"))

        val missing = DiamondConfigPayload(
            enabled = true,
            rewardByPlacement = emptyMap()
        )
        assertEquals(10L, missing.rewardFor("watch_ad"))
    }

    @Test
    fun diamondConfig_normalizationForcesEnabledAndRestoresDefaultForNonPositive() {
        val raw = DiamondConfigPayload(
            enabled = false,
            taskCreationFeeDiamonds = 0L,
            rewardByPlacement = mapOf("watch_ad" to -10L, "quiz" to 50_000L)
        )
        val normalized = raw.normalized()
        assertTrue(normalized.enabled)
        assertEquals(1L, normalized.taskCreationFeeDiamonds)
        assertEquals(10L, normalized.rewardByPlacement["watch_ad"])
        assertEquals(10_000L, normalized.rewardByPlacement["quiz"])
    }

    @Test
    fun diamondWallet_neverNegativeAndChecksTaskAffordability() {
        val negative = DiamondWallet(userId = "u1", balance = -15L)
        assertEquals(0L, negative.safeBalance())
        assertFalse(negative.canAfford(50L))
        assertEquals(0L, negative.remainingAfter(50L))

        val sufficient = DiamondWallet(userId = "u1", balance = 75L)
        assertTrue(sufficient.canAfford(50L))
        assertEquals(25L, sufficient.remainingAfter(50L))
        assertFalse(sufficient.canAfford(80L))
        assertEquals(0L, sufficient.remainingAfter(80L))
    }
}
