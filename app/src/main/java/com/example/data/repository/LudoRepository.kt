package com.example.data.repository

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AppSetting
import com.example.data.model.LeaderboardEntry
import com.example.data.model.LudoMatchRecord
import com.example.data.model.LudoMode
import com.example.data.model.LudoRoom
import com.example.data.model.LudoRoomStatus
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.LudoVisibility
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionType
import com.example.ludo.LudoEngine
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.UUID

class LudoRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val walletRepository: WalletRepository
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Google Sign-In required.")

    fun observeLudoSettings(): Flow<LudoSettingsPayload> =
        db.collection("app_settings").document("ludo").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<LudoSettingsPayload>(setting.payloadJson) } catch (_: Exception) { LudoSettingsPayload() }
            } else LudoSettingsPayload()
        }

    fun observePublicRooms(): Flow<List<LudoRoom>> =
        db.collection("ludo_rooms")
            .whereEqualTo("visibility", LudoVisibility.PUBLIC.name)
            .snapshots()
            .map { snap ->
                snap.toObjects(LudoRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.status == LudoRoomStatus.WAITING.name || it.status == LudoRoomStatus.ACTIVE.name }
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeMyRooms(userId: String): Flow<List<LudoRoom>> =
        db.collection("ludo_rooms")
            .whereArrayContains("playerUids", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(LudoRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeRoom(roomId: String): Flow<LudoRoom?> =
        db.collection("ludo_rooms").document(roomId)
            .snapshots()
            .map { it.toObject(LudoRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

    fun observeMatchHistory(userId: String): Flow<List<LudoMatchRecord>> =
        db.collection("ludo_matches")
            .whereArrayContains("playerUids", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(LudoMatchRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeLeaderboard(): Flow<List<LeaderboardEntry>> =
        db.collection("leaderboard")
            .snapshots()
            .map { snap ->
                snap.toObjects(LeaderboardEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.ludoScore }
                    .take(50)
            }

    suspend fun createRoom(
        userId: String,
        displayName: String,
        mode: LudoMode,
        visibility: LudoVisibility,
        freePlay: Boolean,
        entryFeeBcp: Long,
        rewardBcp: Long
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))

        val effectiveFee = if (freePlay) 0L else entryFeeBcp.coerceAtLeast(0L)
        if (effectiveFee > 0L) {
            walletRepository.atomicDebitGamePoints(
                userId = uid,
                amount = effectiveFee,
                description = "Ludo ${mode.label} contest entry ($effectiveFee GP)",
                referenceId = null
            ).onFailure { return Result.failure(it) }
        }

        val roomId = "room_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val code = UUID.randomUUID().toString().replace("-", "").take(6).uppercase(Locale.US)
        val initialTokens = LudoEngine.encodeTokens(LudoEngine.createInitialTokens(listOf(uid)))
        val ref = db.collection("ludo_rooms").document(roomId)

        return try {
            ref.set(
                mapOf(
                    "roomCode" to code,
                    "hostUserId" to uid,
                    "mode" to mode.name,
                    "visibility" to visibility.name,
                    "entryFeeBcp" to effectiveFee,
                    "rewardBcp" to if (freePlay) rewardBcp.coerceAtMost(25L) else rewardBcp,
                    "freePlay" to freePlay,
                    "status" to LudoRoomStatus.WAITING.name,
                    "playerUids" to listOf(uid),
                    "playerNames" to mapOf(uid to displayName.take(40)),
                    "currentTurnIndex" to 0L,
                    "lastDiceValue" to 0L,
                    "awaitingMove" to false,
                    "consecutiveSixes" to 0L,
                    "tokensJson" to initialTokens,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(roomId)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun joinRoomByCode(userId: String, displayName: String, code: String): Result<String> {
        val normalized = code.trim().uppercase(Locale.US)
        if (normalized.length < 4) return Result.failure(IllegalArgumentException("Enter a valid room code."))
        return try {
            requireUserId()
            val query = db.collection("ludo_rooms")
                .whereEqualTo("visibility", LudoVisibility.PUBLIC.name)
                .whereEqualTo("roomCode", normalized)
                .get()
                .await()
            val room = query.documents.firstOrNull()?.toObject(LudoRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Public room '$normalized' not found. Private rooms require direct room ID invite."))
            joinRoom(userId, displayName, room).map { room.id }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "ludo_rooms")
            Result.failure(e)
        }
    }

    suspend fun joinRoom(userId: String, displayName: String, room: LudoRoom): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid in room.playerUids) return Result.success(Unit)
        val mode = LudoMode.entries.firstOrNull { it.name == room.mode } ?: LudoMode.TWO_PLAYER
        if (room.playerUids.size >= mode.playerCount) {
            return Result.failure(IllegalStateException("Room is already full."))
        }
        if (room.entryFeeBcp > 0L && !room.freePlay) {
            walletRepository.atomicDebitGamePoints(
                userId = uid,
                amount = room.entryFeeBcp,
                description = "Joined Ludo contest ${room.roomCode} (${room.entryFeeBcp} GP)",
                referenceId = room.id
            ).onFailure { return Result.failure(it) }
        }

        val roomRef = db.collection("ludo_rooms").document(room.id)
        return try {
            db.runTransaction { tx ->
                val snap = tx.get(roomRef)
                val currentUids = (snap.get("playerUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                if (uid in currentUids) return@runTransaction
                if (currentUids.size >= mode.playerCount) throw IllegalStateException("Room just filled up.")

                val updatedUids = currentUids + uid
                val existingNames = ((snap.get("playerNames") as? Map<*, *>)?.entries
                    ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }
                    ?.toMap() ?: emptyMap()) + (uid to displayName.take(40))

                val tokens = LudoEngine.decodeTokens(snap.getString("tokensJson") ?: "{}", updatedUids)
                val nextStatus = if (updatedUids.size >= mode.playerCount) LudoRoomStatus.ACTIVE.name else LudoRoomStatus.WAITING.name

                tx.update(
                    roomRef,
                    mapOf(
                        "playerUids" to updatedUids,
                        "playerNames" to existingNames,
                        "tokensJson" to LudoEngine.encodeTokens(tokens),
                        "status" to nextStatus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun startWaitingRoom(room: LudoRoom): Result<Unit> {
        if (room.playerUids.size < 2) return Result.failure(IllegalStateException("At least 2 players are required to start."))
        val ref = db.collection("ludo_rooms").document(room.id)
        return try {
            requireUserId()
            ref.update(
                mapOf("status" to LudoRoomStatus.ACTIVE.name, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun rollDiceInRoom(room: LudoRoom): Result<Int> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val activeUid = room.playerUids.getOrNull(room.currentTurnIndex.toInt())
        if (activeUid != uid) return Result.failure(IllegalStateException("Wait for your turn."))
        if (room.awaitingMove) return Result.failure(IllegalStateException("Select a token to move first."))

        val rolled = LudoEngine.rollDice()
        val newSixes = if (rolled == 6) room.consecutiveSixes + 1L else 0L
        val tokensMap = LudoEngine.decodeTokens(room.tokensJson, room.playerUids)
        val myTokens = tokensMap[uid] ?: listOf(-1, -1, -1, -1)
        val legal = LudoEngine.legalTokenIndices(myTokens, rolled)

        val forfeitThreeSixes = newSixes >= 3L
        val noLegalMoves = legal.isEmpty()
        val advanceTurn = forfeitThreeSixes || noLegalMoves
        val nextTurn = if (advanceTurn) (room.currentTurnIndex + 1L) % room.playerUids.size else room.currentTurnIndex

        val roomRef = db.collection("ludo_rooms").document(room.id)
        val eventId = "evt_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val eventRef = roomRef.collection("events").document(eventId)

        return try {
            db.runBatch { batch ->
                batch.update(
                    roomRef,
                    mapOf(
                        "lastDiceValue" to rolled.toLong(),
                        "awaitingMove" to !advanceTurn,
                        "consecutiveSixes" to if (advanceTurn) 0L else newSixes,
                        "currentTurnIndex" to nextTurn,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    eventRef,
                    mapOf(
                        "roomId" to room.id,
                        "userId" to uid,
                        "playerUids" to room.playerUids,
                        "eventType" to "ROLL",
                        "diceValue" to rolled.toLong(),
                        "tokenIndex" to -1L,
                        "fromPos" to -1L,
                        "toPos" to -1L,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(rolled)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun moveTokenInRoom(
        room: LudoRoom,
        tokenIndex: Int,
        settings: LudoSettingsPayload
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val activeUid = room.playerUids.getOrNull(room.currentTurnIndex.toInt())
        if (activeUid != uid) return Result.failure(IllegalStateException("Not your turn."))
        if (!room.awaitingMove || room.lastDiceValue !in 1L..6L) {
            return Result.failure(IllegalStateException("Roll the dice first."))
        }

        val mode = LudoMode.entries.firstOrNull { it.name == room.mode } ?: LudoMode.TWO_PLAYER
        val tokens = LudoEngine.decodeTokens(room.tokensJson, room.playerUids)
        val outcome = LudoEngine.applyMove(
            playerUids = room.playerUids,
            mode = mode,
            currentTurnIndex = room.currentTurnIndex.toInt(),
            dice = room.lastDiceValue.toInt(),
            consecutiveSixes = room.consecutiveSixes.toInt(),
            tokenIndex = tokenIndex,
            tokens = tokens,
            extraTurnOnSix = settings.extraTurnOnSix,
            extraTurnOnCapture = settings.extraTurnOnCapture
        ).getOrElse { return Result.failure(it) }

        val roomRef = db.collection("ludo_rooms").document(room.id)
        val eventId = "evt_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val eventRef = roomRef.collection("events").document(eventId)

        return try {
            db.runBatch { batch ->
                val updateMap = mutableMapOf<String, Any>(
                    "tokensJson" to LudoEngine.encodeTokens(outcome.updatedTokens),
                    "awaitingMove" to false,
                    "currentTurnIndex" to outcome.nextTurnIndex.toLong(),
                    "consecutiveSixes" to outcome.nextConsecutiveSixes.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (outcome.playerWon) {
                    updateMap["status"] = LudoRoomStatus.FINISHED.name
                    updateMap["winnerUserId"] = uid
                }
                batch.update(roomRef, updateMap)

                batch.set(
                    eventRef,
                    mapOf(
                        "roomId" to room.id,
                        "userId" to uid,
                        "playerUids" to room.playerUids,
                        "eventType" to when {
                            outcome.playerWon -> "WIN"
                            outcome.capturedUserId != null -> "CAPTURE"
                            else -> "MOVE"
                        },
                        "diceValue" to room.lastDiceValue,
                        "tokenIndex" to tokenIndex.toLong(),
                        "fromPos" to outcome.fromPos.toLong(),
                        "toPos" to outcome.toPos.toLong(),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                if (outcome.playerWon) {
                    val matchRef = db.collection("ludo_matches").document("match_${room.id}")
                    val winnerName = room.playerNames[uid] ?: "Champion"
                    batch.set(
                        matchRef,
                        mapOf(
                            "roomId" to room.id,
                            "playerUids" to room.playerUids,
                            "winnerUserId" to uid,
                            "winnerName" to winnerName.take(80),
                            "mode" to room.mode,
                            "entryFeeBcp" to room.entryFeeBcp,
                            "rewardBcp" to room.rewardBcp,
                            "freePlay" to room.freePlay,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()

            if (outcome.playerWon) {
                recordWinStatsAndReward(uid, room)
            }
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    private suspend fun recordWinStatsAndReward(winnerUid: String, room: LudoRoom) {
        try {
            val userRef = db.collection("users").document(winnerUid)
            val lbRef = db.collection("leaderboard").document(winnerUid)
            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val wins = (userSnap.getLong("ludoWins") ?: 0L) + 1L
                val played = (userSnap.getLong("ludoMatchesPlayed") ?: 0L) + 1L
                val name = userSnap.getString("displayName") ?: room.playerNames[winnerUid] ?: "Player"
                val photo = userSnap.getString("photoUrl")

                tx.update(
                    userRef,
                    mapOf(
                        "ludoWins" to wins,
                        "ludoMatchesPlayed" to played,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val lbPayload = mapOf(
                    "userId" to winnerUid,
                    "displayName" to name.take(80),
                    "photoUrl" to photo?.takeIf { it.isNotBlank() }?.take(500),
                    "ludoWins" to wins,
                    "ludoMatchesPlayed" to played,
                    "ludoScore" to (wins * 100L + played * 10L),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                tx.set(lbRef, lbPayload)
            }.await()

            if (room.rewardBcp > 0L) {
                walletRepository.atomicCreditGamePoints(
                    userId = winnerUid,
                    amount = room.rewardBcp,
                    source = TransactionSource.LUDO_MATCH,
                    description = "Ludo Contest Victory (+${room.rewardBcp} Game Points • Room ${room.roomCode})",
                    idempotencyKey = "ludo_win_${room.id}_$winnerUid",
                    referenceId = room.id
                )
            }
        } catch (_: Exception) { }
    }

    suspend fun claimDailyStarterGamePoints(
        userId: String,
        amountGp: Long,
        dateKey: String
    ): Result<Long> {
        val safeAmount = amountGp.coerceIn(5L, 500L)
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))
        val idem = "gp_starter_${uid}_$dateKey"
        val txRef = db.collection("transactions").document("tx_$idem")
        return try {
            val existing = txRef.get().await()
            if (existing.exists()) {
                return Result.failure(IllegalStateException("Daily Starter Game Points already claimed today!"))
            }
            walletRepository.atomicCreditGamePoints(
                userId = uid,
                amount = safeAmount,
                source = TransactionSource.GAME_POINTS_BONUS,
                description = "Daily Starter Game Points (+$safeAmount GP • Non-Cashable)",
                idempotencyKey = idem,
                referenceId = dateKey
            )
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, txRef.path)
            Result.failure(e)
        }
    }
}
