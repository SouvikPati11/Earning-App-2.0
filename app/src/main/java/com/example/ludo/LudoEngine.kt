package com.example.ludo

import com.example.data.model.LudoMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom

/**
 * Pure, deterministic Ludo rules engine.
 * Token step encoding per player:
 *  -1     = In home yard (requires rolling 6 to deploy onto step 0)
 *   0..50 = Main 52-tile circular outer track relative to player's start square
 *  51..55 = Player's colored 5-tile home column (safe from capture)
 *  56     = Central Home Goal (token finished)
 */
object LudoEngine {
    const val YARD = -1
    const val START_STEP = 0
    const val OUTER_LAST_STEP = 50
    const val HOME_GOAL = 56

    val SAFE_GLOBAL_INDICES = setOf(0, 8, 13, 21, 26, 34, 39, 47)
    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()

    fun rollDice(): Int = random.nextInt(6) + 1

    fun seatIndicesForMode(mode: LudoMode): List<Int> = when (mode) {
        LudoMode.TWO_PLAYER -> listOf(0, 2) // Red vs Yellow (diagonally opposite)
        LudoMode.THREE_PLAYER -> listOf(0, 1, 2)
        LudoMode.FOUR_PLAYER -> listOf(0, 1, 2, 3)
    }

    fun startOffsetForSeat(seatIndex: Int): Int = (seatIndex % 4) * 13

    fun toGlobalTrackIndex(seatIndex: Int, step: Int): Int? {
        if (step !in START_STEP..OUTER_LAST_STEP) return null
        return (startOffsetForSeat(seatIndex) + step) % 52
    }

    fun isSafeGlobalIndex(globalIdx: Int?): Boolean =
        globalIdx != null && globalIdx in SAFE_GLOBAL_INDICES

    fun createInitialTokens(playerUids: List<String>): Map<String, List<Int>> =
        playerUids.associateWith { listOf(YARD, YARD, YARD, YARD) }

    fun encodeTokens(tokens: Map<String, List<Int>>): String = json.encodeToString(tokens)

    fun decodeTokens(tokensJson: String, playerUids: List<String>): Map<String, List<Int>> {
        if (tokensJson.isBlank() || tokensJson == "{}") return createInitialTokens(playerUids)
        return try {
            val decoded = json.decodeFromString<Map<String, List<Int>>>(tokensJson)
            playerUids.associateWith { uid -> decoded[uid] ?: listOf(YARD, YARD, YARD, YARD) }
        } catch (_: Exception) {
            createInitialTokens(playerUids)
        }
    }

    fun legalTokenIndices(tokens: List<Int>, dice: Int): List<Int> {
        if (dice !in 1..6) return emptyList()
        return tokens.mapIndexedNotNull { idx, pos ->
            when {
                pos == HOME_GOAL -> null
                pos == YARD -> if (dice == 6) idx else null
                pos + dice <= HOME_GOAL -> idx
                else -> null
            }
        }
    }

    @Serializable
    data class MoveOutcome(
        val updatedTokens: Map<String, List<Int>>,
        val movedTokenIndex: Int,
        val fromPos: Int,
        val toPos: Int,
        val capturedUserId: String?,
        val capturedTokenIndex: Int?,
        val reachedHome: Boolean,
        val playerWon: Boolean,
        val nextTurnIndex: Int,
        val nextConsecutiveSixes: Int
    )

    fun applyMove(
        playerUids: List<String>,
        mode: LudoMode,
        currentTurnIndex: Int,
        dice: Int,
        consecutiveSixes: Int,
        tokenIndex: Int,
        tokens: Map<String, List<Int>>,
        extraTurnOnSix: Boolean = true,
        extraTurnOnCapture: Boolean = true
    ): Result<MoveOutcome> {
        if (playerUids.isEmpty() || currentTurnIndex !in playerUids.indices) {
            return Result.failure(IllegalStateException("Invalid turn state."))
        }
        val activeUid = playerUids[currentTurnIndex]
        val seats = seatIndicesForMode(mode)
        val activeSeat = seats.getOrElse(currentTurnIndex) { currentTurnIndex }
        val activeTokens = tokens[activeUid]?.toMutableList()
            ?: return Result.failure(IllegalStateException("Missing tokens for active player."))

        if (tokenIndex !in 0..3) return Result.failure(IllegalArgumentException("Invalid token index."))
        val legal = legalTokenIndices(activeTokens, dice)
        if (tokenIndex !in legal) {
            return Result.failure(IllegalArgumentException("Token $tokenIndex cannot legally move with roll $dice."))
        }

        val fromPos = activeTokens[tokenIndex]
        val toPos = if (fromPos == YARD) START_STEP else fromPos + dice
        activeTokens[tokenIndex] = toPos

        val mutableAll = tokens.mapValues { it.value.toMutableList() }.toMutableMap()
        mutableAll[activeUid] = activeTokens

        var capturedUid: String? = null
        var capturedIdx: Int? = null

        val landedGlobal = toGlobalTrackIndex(activeSeat, toPos)
        if (landedGlobal != null && !isSafeGlobalIndex(landedGlobal)) {
            playerUids.forEachIndexed { oppTurnIdx, oppUid ->
                if (oppUid != activeUid) {
                    val oppSeat = seats.getOrElse(oppTurnIdx) { oppTurnIdx }
                    val oppList = mutableAll[oppUid] ?: return@forEachIndexed
                    oppList.forEachIndexed { oppTokenIdx, oppStep ->
                        val oppGlobal = toGlobalTrackIndex(oppSeat, oppStep)
                        if (oppGlobal == landedGlobal) {
                            oppList[oppTokenIdx] = YARD
                            capturedUid = oppUid
                            capturedIdx = oppTokenIdx
                        }
                    }
                }
            }
        }

        val reachedHome = toPos == HOME_GOAL
        val playerWon = activeTokens.all { it == HOME_GOAL }
        val earnedExtraTurn = !playerWon && (
            (dice == 6 && extraTurnOnSix) ||
                (capturedUid != null && extraTurnOnCapture) ||
                reachedHome
            )

        val nextTurn = if (earnedExtraTurn) currentTurnIndex else (currentTurnIndex + 1) % playerUids.size
        val nextSixes = if (dice == 6 && earnedExtraTurn) consecutiveSixes else 0

        return Result.success(
            MoveOutcome(
                updatedTokens = mutableAll.mapValues { it.value.toList() },
                movedTokenIndex = tokenIndex,
                fromPos = fromPos,
                toPos = toPos,
                capturedUserId = capturedUid,
                capturedTokenIndex = capturedIdx,
                reachedHome = reachedHome,
                playerWon = playerWon,
                nextTurnIndex = nextTurn,
                nextConsecutiveSixes = nextSixes
            )
        )
    }

    /**
     * Maps a player's seat + step to (col, row) coordinates on a 15x15 Ludo board grid (0..14).
     */
    fun gridCoordinate(seatIndex: Int, step: Int, tokenIdx: Int): Pair<Float, Float> {
        if (step == YARD) {
            val baseOrigins = listOf(
                Pair(1.4f, 1.4f),  // Seat 0: Red (top-left, centers at 1.9 / 3.7)
                Pair(10.4f, 1.4f), // Seat 1: Green (top-right, centers at 10.9 / 12.7)
                Pair(10.4f, 10.4f),// Seat 2: Yellow (bottom-right)
                Pair(1.4f, 10.4f)  // Seat 3: Blue (bottom-left)
            )
            val (bx, by) = baseOrigins[seatIndex % 4]
            val dx = (tokenIdx % 2) * 1.8f
            val dy = (tokenIdx / 2) * 1.8f
            return Pair(bx + dx, by + dy)
        }
        if (step >= HOME_GOAL) {
            val fan = (tokenIdx - 1.5f) * 0.24f
            return when (seatIndex % 4) {
                0 -> Pair(6.05f, 7.0f + fan)
                1 -> Pair(7.0f + fan, 6.05f)
                2 -> Pair(7.95f, 7.0f + fan)
                else -> Pair(7.0f + fan, 7.95f)
            }
        }
        if (step > OUTER_LAST_STEP) {
            val homeOffset = step - OUTER_LAST_STEP // 1..5
            return when (seatIndex % 4) {
                0 -> Pair(homeOffset.toFloat(), 7f)
                1 -> Pair(7f, homeOffset.toFloat())
                2 -> Pair((14 - homeOffset).toFloat(), 7f)
                else -> Pair(7f, (14 - homeOffset).toFloat())
            }
        }
        val globalIdx = toGlobalTrackIndex(seatIndex, step) ?: 0
        val (gx, gy) = OUTER_TRACK_COORDS[globalIdx]
        return Pair(gx.toFloat(), gy.toFloat())
    }

    // 52-square clockwise Ludo path around the 15x15 cross (0 = Red start at col 1, row 6)
    val OUTER_TRACK_COORDS: List<Pair<Int, Int>> = listOf(
        1 to 6, 2 to 6, 3 to 6, 4 to 6, 5 to 6, // 0..4
        6 to 5, 6 to 4, 6 to 3, 6 to 2, 6 to 1, 6 to 0, // 5..10
        7 to 0, 8 to 0, // 11..12
        8 to 1, 8 to 2, 8 to 3, 8 to 4, 8 to 5, // 13..17 (13 = Green start)
        9 to 6, 10 to 6, 11 to 6, 12 to 6, 13 to 6, 14 to 6, // 18..23
        14 to 7, 14 to 8, // 24..25
        13 to 8, 12 to 8, 11 to 8, 10 to 8, 9 to 8, // 26..30 (26 = Yellow start)
        8 to 9, 8 to 10, 8 to 11, 8 to 12, 8 to 13, 8 to 14, // 31..36
        7 to 14, 6 to 14, // 37..38
        6 to 13, 6 to 12, 6 to 11, 6 to 10, 6 to 9, // 39..43 (39 = Blue start)
        5 to 8, 4 to 8, 3 to 8, 2 to 8, 1 to 8, 0 to 8, // 44..49
        0 to 7, 0 to 6 // 50..51
    )
}
