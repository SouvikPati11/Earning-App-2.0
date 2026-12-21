package com.example

import com.example.data.model.AdFormatType
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdPlacementConfig
import com.example.data.model.AdPlacementKeys
import com.example.ui.games.GameOnlyPerkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameOnlyUnityPerkPolicyTest {

    private fun baseSettings(
        adsEnabled: Boolean = true,
        unityEnabled: Boolean = true,
        rewardedEnabled: Boolean = true,
        unityCashApproved: Boolean = false,
        placementConfigs: Map<String, AdPlacementConfig> = emptyMap()
    ): AdMobSettingsPayload = AdMobSettingsPayload(
        adsEnabled = adsEnabled,
        unityEnabled = unityEnabled,
        rewardedEnabled = rewardedEnabled,
        unityCashRewardPolicyApproved = unityCashApproved,
        unityGameId = "800500675",
        unityRewardedPlacement = "BP_Rewarded_Android",
        placementConfigs = placementConfigs
    )

    @Test
    fun `isUnityPerkAvailable ignores S2S cash approval but honors Admin global and placement controls`() {
        // Available even when unityCashRewardPolicyApproved = false (game-only perk, no S2S/BCP needed)
        assertTrue(GameOnlyPerkPolicy.isUnityPerkAvailable(true, baseSettings(unityCashApproved = false), "quiz"))

        // Hidden when global ads, unity, or rewarded toggle is OFF
        assertFalse(GameOnlyPerkPolicy.isUnityPerkAvailable(false, baseSettings(), "quiz"))
        assertFalse(GameOnlyPerkPolicy.isUnityPerkAvailable(true, baseSettings(adsEnabled = false), "quiz"))
        assertFalse(GameOnlyPerkPolicy.isUnityPerkAvailable(true, baseSettings(unityEnabled = false), "quiz"))
        assertFalse(GameOnlyPerkPolicy.isUnityPerkAvailable(true, baseSettings(rewardedEnabled = false), "quiz"))

        // Hidden when placement explicitly disabled or excludes UNITY
        val onlyAdMobQuiz = baseSettings(
            placementConfigs = mapOf(
                "quiz" to AdPlacementConfig(
                    key = "quiz",
                    displayName = "Quiz",
                    category = "GAME",
                    enabled = true,
                    network = AdNetworkType.ADMOB.name,
                    format = AdFormatType.REWARDED.name,
                    enabledNetworks = listOf("ADMOB")
                )
            )
        )
        assertFalse(GameOnlyPerkPolicy.isUnityPerkAvailable(true, onlyAdMobQuiz, "quiz"))

        val disabledGame = baseSettings(
            placementConfigs = mapOf(
                AdPlacementKeys.TIC_TAC_TOE to AdPlacementConfig(
                    key = AdPlacementKeys.TIC_TAC_TOE,
                    displayName = "Tic Tac Toe",
                    category = "GAME",
                    enabled = false,
                    network = AdNetworkType.UNITY.name,
                    format = AdFormatType.REWARDED.name
                )
            )
        )
        assertFalse(GameOnlyPerkPolicy.isUnityPerkAvailable(true, disabledGame, AdPlacementKeys.TIC_TAC_TOE))
    }

    @Test
    fun `50-50 hint eliminates two wrong options and never removes the correct answer`() {
        for (correct in 0..3) {
            val eliminated = GameOnlyPerkPolicy.pickEliminatedOptionIndices(
                correctIndex = correct,
                optionCount = 4,
                countToEliminate = 2,
                random = Random(42 + correct)
            )
            assertEquals(2, eliminated.size)
            assertFalse("Correct index $correct must never be eliminated", correct in eliminated)
            assertTrue(eliminated.all { it in 0..3 })
        }
        assertTrue(GameOnlyPerkPolicy.pickEliminatedOptionIndices(0, 1, 2).isEmpty())
    }

    @Test
    fun `continue time, tower width restore, and extra move guards behave safely`() {
        assertEquals(45, GameOnlyPerkPolicy.applyExtraContinueTime(30, bonusSeconds = 15))
        assertEquals(180, GameOnlyPerkPolicy.applyExtraContinueTime(175, bonusSeconds = 15, maxCapSeconds = 180))
        assertEquals(0, GameOnlyPerkPolicy.applyExtraContinueTime(-5, bonusSeconds = 0))

        assertEquals(0.44f, GameOnlyPerkPolicy.applyTowerWidthRestore(0.12f), 0.0001f)
        assertEquals(0.50f, GameOnlyPerkPolicy.applyTowerWidthRestore(0.50f), 0.0001f)

        assertTrue(GameOnlyPerkPolicy.canUseExtraMove(hasPreviousSnapshot = true, usesRemaining = 1))
        assertFalse(GameOnlyPerkPolicy.canUseExtraMove(hasPreviousSnapshot = false, usesRemaining = 2))
        assertFalse(GameOnlyPerkPolicy.canUseExtraMove(hasPreviousSnapshot = true, usesRemaining = 0))
    }
}
