package com.example

import com.example.data.model.LudoMode
import com.example.ludo.LudoEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LudoEngineTest {

    @Test
    fun `tokens start in yard and require six to deploy`() {
        val tokens = listOf(LudoEngine.YARD, LudoEngine.YARD, LudoEngine.YARD, LudoEngine.YARD)
        assertTrue(LudoEngine.legalTokenIndices(tokens, 3).isEmpty())
        assertEquals(listOf(0, 1, 2, 3), LudoEngine.legalTokenIndices(tokens, 6))
    }

    @Test
    fun `deploying on six places token at start step and grants extra turn`() {
        val players = listOf("u1", "u2")
        val initial = LudoEngine.createInitialTokens(players)
        val outcome = LudoEngine.applyMove(
            playerUids = players,
            mode = LudoMode.TWO_PLAYER,
            currentTurnIndex = 0,
            dice = 6,
            consecutiveSixes = 1,
            tokenIndex = 0,
            tokens = initial,
            extraTurnOnSix = true,
            extraTurnOnCapture = true
        ).getOrThrow()

        assertEquals(LudoEngine.START_STEP, outcome.updatedTokens["u1"]?.get(0))
        assertEquals(0, outcome.nextTurnIndex)
    }

    @Test
    fun `capturing opponent on non-safe tile returns opponent token to yard`() {
        val players = listOf("u1", "u2")
        // In 2P mode seats are 0 and 2. Seat 2 step 0 -> global 26.
        // Seat 0 step 27 -> global 27. Seat 2 step 1 -> global 27 (not safe!).
        val tokens = mapOf(
            "u1" to listOf(27, LudoEngine.YARD, LudoEngine.YARD, LudoEngine.YARD),
            "u2" to listOf(0, LudoEngine.YARD, LudoEngine.YARD, LudoEngine.YARD)
        )
        val outcome = LudoEngine.applyMove(
            playerUids = players,
            mode = LudoMode.TWO_PLAYER,
            currentTurnIndex = 1,
            dice = 1,
            consecutiveSixes = 0,
            tokenIndex = 0,
            tokens = tokens,
            extraTurnOnSix = true,
            extraTurnOnCapture = true
        ).getOrThrow()

        assertEquals("u1", outcome.capturedUserId)
        assertEquals(0, outcome.capturedTokenIndex)
        assertEquals(LudoEngine.YARD, outcome.updatedTokens["u1"]?.get(0))
        assertEquals(1, outcome.nextTurnIndex) // u2 gets extra turn on capture
    }

    @Test
    fun `safe star tiles protect opponent tokens from capture`() {
        val players = listOf("u1", "u2")
        // Global index 34 is a safe star! For seat 2 (offset 26), step 8 = global 34.
        // For seat 0 (offset 0), step 34 = global 34.
        val tokens = mapOf(
            "u1" to listOf(34, LudoEngine.YARD, LudoEngine.YARD, LudoEngine.YARD),
            "u2" to listOf(5, LudoEngine.YARD, LudoEngine.YARD, LudoEngine.YARD)
        )
        val outcome = LudoEngine.applyMove(
            playerUids = players,
            mode = LudoMode.TWO_PLAYER,
            currentTurnIndex = 1,
            dice = 3,
            consecutiveSixes = 0,
            tokenIndex = 0,
            tokens = tokens
        ).getOrThrow()

        assertNull(outcome.capturedUserId)
        assertEquals(34, outcome.updatedTokens["u1"]?.get(0))
    }

    @Test
    fun `exact roll required to reach home goal and win`() {
        val players = listOf("u1", "u2")
        val tokens = mapOf(
            "u1" to listOf(56, 56, 56, 54),
            "u2" to listOf(0, -1, -1, -1)
        )
        assertFalse(3 in LudoEngine.legalTokenIndices(tokens["u1"]!!, 3))
        assertTrue(3 in LudoEngine.legalTokenIndices(tokens["u1"]!!, 2))

        val winOutcome = LudoEngine.applyMove(
            playerUids = players,
            mode = LudoMode.TWO_PLAYER,
            currentTurnIndex = 0,
            dice = 2,
            consecutiveSixes = 0,
            tokenIndex = 3,
            tokens = tokens
        ).getOrThrow()

        assertTrue(winOutcome.reachedHome)
        assertTrue(winOutcome.playerWon)
        assertNotNull(LudoEngine.encodeTokens(winOutcome.updatedTokens))
    }
}
