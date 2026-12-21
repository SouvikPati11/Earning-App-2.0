package com.example.data.repository

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AdNetworkType
import com.example.data.model.AppSetting
import com.example.data.model.GameContestsPayload
import com.example.data.model.LeaderboardEntry
import com.example.data.model.LudoMatchRecord
import com.example.data.model.LudoMode
import com.example.data.model.LudoRoom
import com.example.data.model.LudoRoomStatus
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.LudoVisibility
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionStatus
import com.example.data.model.TransactionType
import com.example.data.remote.BackendClientProvider
import com.example.data.remote.CancelLudoRoomRequest
import com.example.data.remote.CreateLudoRoomRequest
import com.example.data.remote.IdempotentActionRequest
import com.example.data.remote.JoinLudoRoomRequest
import com.example.domain.GamePointsPolicy
import com.example.domain.WalletLedgerPolicy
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
import org.json.JSONObject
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

    fun observeGameContests(): Flow<GameContestsPayload> =
        db.collection("app_settings").document("contests").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<GameContestsPayload>(setting.payloadJson) } catch (_: Exception) { GameContestsPayload() }
            } else GameContestsPayload()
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
        rewardBcp: Long,
        contestId: String = "",
        contestTitle: String = "",
        winnerAdBonusBcp: Long = 10L
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))

        val effectiveFee = if (freePlay) 0L else entryFeeBcp.coerceAtLeast(0L)
        if (effectiveFee > 0L) {
            if (contestId.isBlank()) {
                return Result.failure(IllegalStateException("A valid contest configuration is required for paid rooms."))
            }
            val backendApi = BackendClientProvider.createOrNull(auth)
                ?: return Result.failure(
                    IllegalStateException("Game contest backend is not configured. Paid rooms require server settlement.")
                )
            val idemKey = UUID.randomUUID().toString().replace("-", "").take(16)
            return try {
                val resp = backendApi.createLudoRoom(
                    CreateLudoRoomRequest(
                        displayName = displayName.take(40),
                        mode = mode.name,
                        visibility = visibility.name,
                        freePlay = false,
                        contestId = contestId.take(80),
                        idempotencyKey = idemKey
                    )
                )
                val body = resp.body()
                if (resp.isSuccessful && body?.success == true && body.roomId.isNotBlank()) {
                    Result.success(body.roomId)
                } else {
                    val msg = BackendClientProvider.parseErrorMessage(
                        resp,
                        body?.message ?: "Could not create contest room."
                    )
                    Result.failure(IllegalStateException(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Network error creating room. No balance was permanently debited.", e))
            }
        }

        val roomId = "room_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val code = UUID.randomUUID().toString().replace("-", "").take(6).uppercase(Locale.US)
        val initialTokens = LudoEngine.encodeTokens(LudoEngine.createInitialTokens(listOf(uid)))
        val ref = db.collection("ludo_rooms").document(roomId)

        return try {
            val payload = mutableMapOf<String, Any>(
                "roomCode" to code,
                "hostUserId" to uid,
                "mode" to mode.name,
                "visibility" to visibility.name,
                "entryFeeBcp" to 0L,
                "rewardBcp" to 0L,
                "winnerAdBonusBcp" to 0L,
                "winnerAdBonusClaimed" to false,
                "freePlay" to true,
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
            if (contestId.isNotBlank()) payload["contestId"] = contestId.take(128)
            if (contestTitle.isNotBlank()) payload["contestTitle"] = contestTitle.take(120)
            ref.set(payload).await()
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
            val backendApi = BackendClientProvider.createOrNull(auth)
                ?: return Result.failure(
                    IllegalStateException("Game contest backend is not configured. Paid rooms require server settlement.")
                )
            return try {
                val resp = backendApi.joinLudoRoom(
                    JoinLudoRoomRequest(
                        roomId = room.id,
                        displayName = displayName.take(40)
                    )
                )
                val body = resp.body()
                if (resp.isSuccessful && body?.success == true) {
                    Result.success(Unit)
                } else {
                    val msg = BackendClientProvider.parseErrorMessage(
                        resp,
                        body?.message ?: "Could not join contest room."
                    )
                    Result.failure(IllegalStateException(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Network error joining room. Please refresh and try again.", e))
            }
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

    suspend fun cancelWaitingRoom(room: LudoRoom): Result<Int> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (room.hostUserId != uid) {
            return Result.failure(IllegalStateException("Only the host can cancel this waiting room."))
        }
        if (room.status != LudoRoomStatus.WAITING.name) {
            return Result.failure(IllegalStateException("Only WAITING rooms can be cancelled."))
        }
        if (room.entryFeeBcp > 0L && !room.freePlay) {
            val backendApi = BackendClientProvider.createOrNull(auth)
                ?: return Result.failure(
                    IllegalStateException("Game contest backend is not configured. Please try again later.")
                )
            return try {
                val resp = backendApi.cancelLudoRoom(CancelLudoRoomRequest(roomId = room.id))
                val body = resp.body()
                if (resp.isSuccessful && body?.success == true) {
                    Result.success(body.refundedCount)
                } else {
                    val msg = BackendClientProvider.parseErrorMessage(
                        resp,
                        body?.message ?: "Could not cancel contest room."
                    )
                    Result.failure(IllegalStateException(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Network error cancelling room. Please retry.", e))
            }
        }
        val ref = db.collection("ludo_rooms").document(room.id)
        return try {
            ref.update(
                mapOf(
                    "status" to LudoRoomStatus.CANCELLED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(0)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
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
                    val matchMap = mutableMapOf<String, Any>(
                        "roomId" to room.id,
                        "playerUids" to room.playerUids,
                        "winnerUserId" to uid,
                        "winnerName" to winnerName.take(80),
                        "mode" to room.mode,
                        "entryFeeBcp" to room.entryFeeBcp,
                        "rewardBcp" to room.rewardBcp,
                        "winnerAdBonusBcp" to room.winnerAdBonusBcp,
                        "winnerAdBonusClaimed" to false,
                        "freePlay" to room.freePlay,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                    if (room.contestId.isNotBlank()) matchMap["contestId"] = room.contestId
                    batch.set(matchRef, matchMap)
                }
            }.await()

            if (outcome.playerWon) {
                val claimRes = recordWinStatsAndReward(uid, room)
                if (claimRes.isFailure) {
                    val reason = claimRes.exceptionOrNull()?.localizedMessage ?: "Please retry reward claim."
                    return Result.failure(IllegalStateException("Match finished, but reward claim failed: $reason"))
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun retryClaimOnlineLudoWin(room: LudoRoom): Result<Long> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (room.status != LudoRoomStatus.FINISHED.name || room.winnerUserId != uid) {
            return Result.failure(IllegalStateException("Only the match winner can claim this victory reward."))
        }
        return claimOnlineLudoWinReward(uid, room)
    }

    private suspend fun claimOnlineLudoWinReward(winnerUid: String, room: LudoRoom): Result<Long> {
        if (room.rewardBcp <= 0L) return Result.success(0L)
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Game reward backend is not configured. Please try again later.")
            )
        return try {
            val idem = WalletLedgerPolicy.sanitizeKey("ludo_win_${room.id}_$winnerUid")
            val resp = backendApi.claimOnlineLudoWin(
                IdempotentActionRequest(
                    idempotencyKey = idem,
                    payload = mapOf("roomId" to room.id)
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body.rewardBcp)
            } else {
                val msg = BackendClientProvider.parseErrorMessage(
                    resp,
                    body?.message ?: "Could not claim online victory reward."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error claiming victory reward. Please retry.", e))
        }
    }

    private suspend fun recordWinStatsAndReward(winnerUid: String, room: LudoRoom): Result<Long> {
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$winnerUid")
            if (room.rewardBcp <= 0L) {
                return Result.failure(e)
            }
        }
        return claimOnlineLudoWinReward(winnerUid, room)
    }

    /**
     * Post-win voluntary Winner Ad Bonus claim.
     * Can be claimed ONLY ONCE per won match by the verified match winner and is ALWAYS non-withdrawable.
     */
    suspend fun claimWinnerAdBonus(
        room: LudoRoom,
        adNetwork: AdNetworkType,
        verifiedAdClaimId: String,
        onDiamondCredited: ((rewardDiamonds: Long, newDiamondBalance: Long) -> Unit)? = null
    ): Result<Long> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        GamePointsPolicy.validateWinnerAdBonusClaim(
            requesterUid = uid,
            winnerUid = room.winnerUserId,
            bonusBcp = room.winnerAdBonusBcp,
            alreadyClaimed = room.winnerAdBonusClaimed,
            verifiedAdClaimId = verifiedAdClaimId
        ).onFailure { return Result.failure(it) }

        val safeKey = WalletLedgerPolicy.sanitizeKey("winner_ad_${room.id}_$uid")
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )
        return try {
            val resp = backendApi.claimWinnerAdBonus(
                IdempotentActionRequest(
                    idempotencyKey = safeKey,
                    payload = mapOf(
                        "matchType" to "online",
                        "roomId" to room.id,
                        "adNetwork" to adNetwork.name,
                        "adClaimId" to verifiedAdClaimId
                    )
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                onDiamondCredited?.invoke(
                    body.diamondReward.coerceAtLeast(0L),
                    body.newDiamondBalance.coerceAtLeast(0L)
                )
                Result.success(body.rewardBcp.coerceAtLeast(1L))
            } else if (body?.pending == true || body?.code == "SSV_PENDING_OR_MISSING" || resp.code() == 202) {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: "Waiting for ${adNetwork.name} server verification before crediting BCP Points."
                Result.failure(
                    EarningRepository.AdRewardVerificationPendingException(
                        adNetwork = adNetwork.name,
                        pendingId = body?.pendingId.orEmpty(),
                        message = msg
                    )
                )
            } else {
                val msg = BackendClientProvider.parseErrorMessage(
                    resp,
                    body?.message ?: "Winner Ad Bonus rejected."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error claiming Winner Ad Bonus. Please retry.", e))
        }
    }

    /**
     * Records a local vs Bot match victory reward strictly through the authenticated backend Worker.
     * Reward amount is resolved server-side from app_settings/contests (never trusted from client).
     */
    suspend fun recordLocalBotWin(
        userId: String,
        contestId: String,
        contestTitle: String,
        rewardBcp: Long,
        matchKey: String
    ): Result<Long> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))
        if (contestId.isBlank() || matchKey.isBlank()) return Result.success(0L)
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Game reward backend is not configured. Please try again later.")
            )
        val idem = WalletLedgerPolicy.sanitizeKey("bot_win_${uid}_$matchKey")
        return try {
            val resp = backendApi.claimLocalBotWin(
                IdempotentActionRequest(
                    idempotencyKey = idem,
                    payload = mapOf(
                        "contestId" to contestId,
                        "matchSessionId" to matchKey
                    )
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body.rewardBcp.coerceAtLeast(0L))
            } else {
                val msg = BackendClientProvider.parseErrorMessage(
                    resp,
                    body?.message ?: "Game victory reward rejected."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error claiming game reward. Please retry.", e))
        }
    }

    suspend fun claimLocalWinnerAdBonus(
        userId: String,
        matchSessionId: String,
        contestTitle: String,
        bonusBcp: Long,
        adNetwork: AdNetworkType,
        adUnitId: String,
        verifiedAdClaimId: String,
        contestId: String = "",
        onDiamondCredited: ((rewardDiamonds: Long, newDiamondBalance: Long) -> Unit)? = null
    ): Result<Long> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))
        if (verifiedAdClaimId.isBlank()) {
            return Result.failure(IllegalStateException("Complete the rewarded ad before claiming bonus."))
        }
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )
        val safeKey = WalletLedgerPolicy.sanitizeKey("winner_local_${matchSessionId}_$uid")
        return try {
            val payload = buildMap {
                put("matchType", "local")
                put("matchSessionId", matchSessionId)
                put("contestId", contestId)
                put("contestTitle", contestTitle.take(60))
                put("adNetwork", adNetwork.name)
                put("adUnitId", adUnitId.take(128))
                put("adClaimId", verifiedAdClaimId)
            }
            val resp = backendApi.claimWinnerAdBonus(
                IdempotentActionRequest(idempotencyKey = safeKey, payload = payload)
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                onDiamondCredited?.invoke(
                    body.diamondReward.coerceAtLeast(0L),
                    body.newDiamondBalance.coerceAtLeast(0L)
                )
                Result.success(body.rewardBcp.coerceAtLeast(1L))
            } else if (body?.pending == true || body?.code == "SSV_PENDING_OR_MISSING" || resp.code() == 202) {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: "Waiting for ${adNetwork.name} server verification before crediting BCP Points."
                Result.failure(
                    EarningRepository.AdRewardVerificationPendingException(
                        adNetwork = adNetwork.name,
                        pendingId = body?.pendingId.orEmpty(),
                        message = msg
                    )
                )
            } else {
                val msg = BackendClientProvider.parseErrorMessage(
                    resp,
                    body?.message ?: "Winner Ad Bonus rejected."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error claiming Winner Ad Bonus. Please retry.", e))
        }
    }

    suspend fun settleContestEntryFee(
        userId: String,
        amountBcp: Long,
        contestTitle: String,
        contestId: String,
        sessionKey: String = UUID.randomUUID().toString().replace("-", "").take(12)
    ): Result<Long> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))
        if (amountBcp <= 0L) return Result.success(0L)
        if (contestId.isBlank()) {
            return Result.failure(IllegalArgumentException("contestId is required to settle entry fee."))
        }
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Game entry backend is not configured. Please try again later.")
            )
        val idem = WalletLedgerPolicy.sanitizeKey("contest_entry_${uid}_${contestId}_$sessionKey")
        return try {
            val resp = backendApi.settleContestEntryFee(
                IdempotentActionRequest(
                    idempotencyKey = idem,
                    payload = mapOf(
                        "contestId" to contestId,
                        "sessionKey" to sessionKey
                    )
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body.newBalance)
            } else {
                val msg = BackendClientProvider.parseErrorMessage(
                    resp,
                    body?.message ?: "Contest entry settlement failed."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error settling entry fee. Please retry.", e))
        }
    }

    private suspend fun settleRoomEntryFee(uid: String, roomId: String): Result<Long> {
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Game entry backend is not configured. Please try again later.")
            )
        val sessionKey = UUID.randomUUID().toString().replace("-", "").take(12)
        val idem = WalletLedgerPolicy.sanitizeKey("contest_entry_${uid}_${roomId}_$sessionKey")
        return try {
            val resp = backendApi.settleContestEntryFee(
                IdempotentActionRequest(
                    idempotencyKey = idem,
                    payload = mapOf(
                        "roomId" to roomId,
                        "sessionKey" to sessionKey
                    )
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body.newBalance)
            } else {
                val msg = BackendClientProvider.parseErrorMessage(
                    resp,
                    body?.message ?: "Room entry settlement failed."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error settling room entry fee. Please retry.", e))
        }
    }
}
