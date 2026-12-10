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
import com.example.data.remote.IdempotentActionRequest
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
            walletRepository.atomicDebitBcp(
                userId = uid,
                amount = effectiveFee,
                type = TransactionType.LUDO_ENTRY,
                source = TransactionSource.LUDO_MATCH,
                description = "Game ${mode.label} contest entry ($effectiveFee BCP)",
                referenceId = contestId.ifBlank { null }
            ).onFailure { return Result.failure(it) }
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
                "entryFeeBcp" to effectiveFee,
                "rewardBcp" to rewardBcp.coerceAtLeast(0L),
                "winnerAdBonusBcp" to winnerAdBonusBcp.coerceIn(0L, 500L),
                "winnerAdBonusClaimed" to false,
                "freePlay" to (freePlay || effectiveFee == 0L),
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
            walletRepository.atomicDebitBcp(
                userId = uid,
                amount = room.entryFeeBcp,
                type = TransactionType.LUDO_ENTRY,
                source = TransactionSource.LUDO_MATCH,
                description = "Joined Game contest ${room.roomCode} (${room.entryFeeBcp} BCP)",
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
                walletRepository.atomicCreditBcp(
                    userId = winnerUid,
                    amount = room.rewardBcp,
                    source = TransactionSource.LUDO_MATCH,
                    withdrawableEligible = false,
                    description = "Ludo Contest Victory (+${room.rewardBcp} BCP • Room ${room.roomCode})",
                    idempotencyKey = "ludo_win_${room.id}_$winnerUid",
                    referenceId = room.id
                )
            }
        } catch (_: Exception) { }
    }

    /**
     * Post-win voluntary Winner Ad Bonus claim.
     * Can be claimed ONLY ONCE per won match by the verified match winner and is ALWAYS non-withdrawable.
     */
    suspend fun claimWinnerAdBonus(
        room: LudoRoom,
        adNetwork: AdNetworkType,
        verifiedAdClaimId: String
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
        val safeClaimId = WalletLedgerPolicy.sanitizeKey(verifiedAdClaimId)
        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            return try {
                val resp = backendApi.claimWinnerAdBonus(
                    IdempotentActionRequest(
                        idempotencyKey = safeKey,
                        payload = mapOf(
                            "roomId" to room.id,
                            "adNetwork" to adNetwork.name,
                            "adClaimId" to verifiedAdClaimId
                        )
                    )
                )
                val body = resp.body()
                if (resp.isSuccessful && body?.success == true) {
                    Result.success(body.rewardBcp.coerceAtLeast(1L))
                } else {
                    val raw = resp.errorBody()?.string()
                    val msg = try {
                        if (!raw.isNullOrBlank()) JSONObject(raw).optString("message").ifBlank { body?.message ?: "Winner Ad Bonus rejected." }
                        else body?.message ?: "Winner Ad Bonus rejected."
                    } catch (_: Exception) {
                        body?.message ?: "Winner Ad Bonus rejected."
                    }
                    Result.failure(IllegalStateException(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Network error claiming Winner Ad Bonus. Please retry.", e))
            }
        }

        val roomRef = db.collection("ludo_rooms").document(room.id)
        val matchRef = db.collection("ludo_matches").document("match_${room.id}")
        val claimRef = db.collection("users").document(uid).collection("winner_ad_claims").document(room.id)
        val adClaimRef = db.collection("users").document(uid).collection("ad_claims").document(safeClaimId)
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(safeKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)
        val bonusBcp = room.winnerAdBonusBcp.coerceIn(1L, 500L)

        return try {
            db.runTransaction { tx ->
                val roomSnap = tx.get(roomRef)
                val matchSnap = tx.get(matchRef)
                val claimSnap = tx.get(claimRef)
                val adClaimSnap = tx.get(adClaimRef)
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)

                if (claimSnap.exists() || txSnap.exists() || (roomSnap.getBoolean("winnerAdBonusClaimed") == true)) {
                    throw IllegalStateException("Winner Ad Bonus for this match has already been claimed.")
                }
                if (adClaimSnap.exists()) {
                    throw IllegalStateException("Rewarded ad claim was already redeemed.")
                }
                if (roomSnap.getString("status") != LudoRoomStatus.FINISHED.name || roomSnap.getString("winnerUserId") != uid) {
                    throw IllegalStateException("Only the verified match winner can claim Winner Ad Bonus.")
                }

                val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                val lifetimeEarned = walletSnap.getLong("lifetimeEarned") ?: 0L
                val newNonCashable = nonCashable + bonusBcp
                val newTotal = eligible + newNonCashable

                tx.set(
                    adClaimRef,
                    mapOf(
                        "userId" to uid,
                        "claimId" to safeClaimId,
                        "featureKey" to "winner_ad_bonus",
                        "rewardBcp" to bonusBcp,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    claimRef,
                    mapOf(
                        "userId" to uid,
                        "roomId" to room.id,
                        "rewardBcp" to bonusBcp,
                        "adNetwork" to adNetwork.name,
                        "idempotencyKey" to safeKey,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    roomRef,
                    mapOf(
                        "winnerAdBonusClaimed" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (matchSnap.exists()) {
                    tx.update(matchRef, mapOf("winnerAdBonusClaimed" to true))
                }
                tx.update(
                    walletRef,
                    mapOf(
                        "totalBalance" to newTotal,
                        "nonCashableBalance" to newNonCashable,
                        "lifetimeEarned" to lifetimeEarned + bonusBcp,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (userSnap.exists()) {
                    val prevEarned = userSnap.getLong("totalBcpEarned") ?: 0L
                    tx.update(
                        userRef,
                        mapOf("totalBcpEarned" to prevEarned + bonusBcp, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
                tx.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "type" to TransactionType.CREDIT.name,
                        "source" to TransactionSource.WINNER_AD_BONUS.name,
                        "amount" to bonusBcp,
                        "withdrawableEligible" to false,
                        "currencyBucket" to "BCP",
                        "status" to TransactionStatus.COMPLETED.name,
                        "description" to "Winner Ad Bonus (${adNetwork.label}) • Room ${room.roomCode}",
                        "referenceId" to room.id,
                        "idempotencyKey" to safeKey,
                        "balanceAfter" to newTotal,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                bonusBcp
            }.await().let { Result.success(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, claimRef.path)
            Result.failure(e)
        }
    }

    /**
     * Records a local vs Bot match victory/completion reward cleanly in unified BCP Points.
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
        val safeReward = rewardBcp.coerceIn(0L, 500L)
        if (safeReward <= 0L) return Result.success(0L)
        val idem = WalletLedgerPolicy.sanitizeKey("bot_win_${uid}_$matchKey")
        return walletRepository.atomicCreditBcp(
            userId = uid,
            amount = safeReward,
            source = TransactionSource.LUDO_MATCH,
            withdrawableEligible = false,
            description = "Game Victory: $contestTitle (+$safeReward BCP)",
            idempotencyKey = idem,
            referenceId = contestId.ifBlank { null }
        )
    }

    suspend fun claimLocalWinnerAdBonus(
        userId: String,
        matchSessionId: String,
        contestTitle: String,
        bonusBcp: Long,
        adNetwork: AdNetworkType,
        adUnitId: String,
        verifiedAdClaimId: String
    ): Result<Long> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))
        if (verifiedAdClaimId.isBlank()) {
            return Result.failure(IllegalStateException("Complete the rewarded ad before claiming bonus."))
        }
        val safeBonus = bonusBcp.coerceIn(1L, 500L)
        val safeMatchId = WalletLedgerPolicy.sanitizeKey("local_$matchSessionId")
        val safeClaimId = WalletLedgerPolicy.sanitizeKey(verifiedAdClaimId)
        val safeKey = WalletLedgerPolicy.sanitizeKey("winner_local_${matchSessionId}_$uid")

        val claimRef = db.collection("users").document(uid).collection("winner_ad_claims").document(safeMatchId)
        val adClaimRef = db.collection("users").document(uid).collection("ad_claims").document(safeClaimId)
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(safeKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)

        return try {
            db.runTransaction { tx ->
                val claimSnap = tx.get(claimRef)
                val adClaimSnap = tx.get(adClaimRef)
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)

                if (claimSnap.exists() || txSnap.exists()) {
                    throw IllegalStateException("Winner Ad Bonus for this match has already been claimed.")
                }
                if (adClaimSnap.exists()) {
                    throw IllegalStateException("Rewarded ad claim was already redeemed.")
                }

                val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                val lifetimeEarned = walletSnap.getLong("lifetimeEarned") ?: 0L
                val newNonCashable = nonCashable + safeBonus
                val newTotal = eligible + newNonCashable

                tx.set(
                    adClaimRef,
                    mapOf(
                        "userId" to uid,
                        "claimId" to safeClaimId,
                        "featureKey" to "winner_ad_bonus",
                        "rewardBcp" to safeBonus,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    claimRef,
                    mapOf(
                        "userId" to uid,
                        "roomId" to safeMatchId,
                        "rewardBcp" to safeBonus,
                        "adNetwork" to adNetwork.name,
                        "idempotencyKey" to safeKey,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                if (!walletSnap.exists()) {
                    tx.set(
                        walletRef,
                        mapOf(
                            "userId" to uid,
                            "totalBalance" to newTotal,
                            "eligibleBalance" to eligible,
                            "nonCashableBalance" to newNonCashable,
                            "pendingReserved" to 0L,
                            "lifetimeEarned" to lifetimeEarned + safeBonus,
                            "lifetimeWithdrawn" to 0L,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.update(
                        walletRef,
                        mapOf(
                            "totalBalance" to newTotal,
                            "nonCashableBalance" to newNonCashable,
                            "lifetimeEarned" to lifetimeEarned + safeBonus,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                if (userSnap.exists()) {
                    val prevEarned = userSnap.getLong("totalBcpEarned") ?: 0L
                    tx.update(
                        userRef,
                        mapOf("totalBcpEarned" to prevEarned + safeBonus, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
                tx.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "type" to TransactionType.CREDIT.name,
                        "source" to TransactionSource.WINNER_AD_BONUS.name,
                        "amount" to safeBonus,
                        "withdrawableEligible" to false,
                        "currencyBucket" to "BCP",
                        "status" to TransactionStatus.COMPLETED.name,
                        "description" to "Winner Ad Bonus (${adNetwork.label}) • ${contestTitle.ifBlank { "Game Match" }}",
                        "referenceId" to adUnitId.take(128),
                        "idempotencyKey" to safeKey,
                        "balanceAfter" to newTotal,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                safeBonus
            }.await().let { Result.success(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, claimRef.path)
            Result.failure(e)
        }
    }

    suspend fun settleContestEntryFee(
        userId: String,
        amountBcp: Long,
        contestTitle: String,
        contestId: String
    ): Result<Long> {
        if (amountBcp <= 0L) return Result.success(0L)
        return walletRepository.atomicDebitBcp(
            userId = userId,
            amount = amountBcp,
            type = TransactionType.LUDO_ENTRY,
            source = TransactionSource.LUDO_MATCH,
            description = "Game contest entry: $contestTitle (-$amountBcp BCP)",
            referenceId = contestId.ifBlank { null }
        )
    }
}
