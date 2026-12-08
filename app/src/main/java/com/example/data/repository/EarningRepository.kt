package com.example.data.repository

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AdRewardRecord
import com.example.data.model.Campaign
import com.example.data.model.DailyCheckinRecord
import com.example.data.model.EarningTask
import com.example.data.model.RewardConfig
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.ScratchSession
import com.example.data.model.SpinSegment
import com.example.data.model.SpinSession
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionStatus
import com.example.data.model.TransactionType
import com.example.data.remote.BackendClientProvider
import com.example.data.remote.IdempotentActionRequest
import com.example.domain.AdGatePolicy
import com.example.domain.RewardEngineLogic
import com.example.domain.TaskFilterLogic
import com.example.domain.WalletLedgerPolicy
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Transaction
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class EarningRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val walletRepository: WalletRepository
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val secureRandom = SecureRandom()

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Google Sign-In required.")

    fun observeRewardConfigs(): Flow<Map<String, RewardConfig>> =
        db.collection("reward_configs")
            .snapshots()
            .map { snap ->
                snap.toObjects(RewardConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .associateBy { it.featureKey.ifBlank { it.id } }
            }

    fun observeCheckins(userId: String): Flow<List<DailyCheckinRecord>> =
        db.collection("users").document(userId).collection("checkins")
            .snapshots()
            .map { snap ->
                snap.toObjects(DailyCheckinRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.dateKey }
            }

    fun observeScratchSessions(userId: String): Flow<List<ScratchSession>> =
        db.collection("users").document(userId).collection("scratch_sessions")
            .snapshots()
            .map { snap ->
                snap.toObjects(ScratchSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeSpinSessions(userId: String): Flow<List<SpinSession>> =
        db.collection("users").document(userId).collection("spin_sessions")
            .snapshots()
            .map { snap ->
                snap.toObjects(SpinSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeAdRewards(userId: String): Flow<List<AdRewardRecord>> =
        db.collection("users").document(userId).collection("ad_rewards")
            .snapshots()
            .map { snap ->
                snap.toObjects(AdRewardRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeActiveTasks(): Flow<List<EarningTask>> =
        db.collection("tasks")
            .snapshots()
            .map { snap ->
                snap.toObjects(EarningTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.active }
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeUserSubmissions(userId: String): Flow<List<TaskSubmission>> =
        db.collection("task_submissions")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(TaskSubmission::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeCampaigns(): Flow<List<Campaign>> =
        db.collection("campaigns")
            .snapshots()
            .map { snap ->
                snap.toObjects(Campaign::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.active }
            }

    private fun extractServerErrorMessage(rawError: String?, fallback: String): String {
        if (!rawError.isNullOrBlank()) {
            try {
                val obj = JSONObject(rawError)
                val msg = obj.optString("message").ifBlank { obj.optString("error") }
                if (msg.isNotBlank()) return msg
            } catch (_: Exception) {
            }
        }
        return fallback
    }

    private fun applyWalletAndUserCreditInTx(
        tx: Transaction,
        userId: String,
        walletSnap: DocumentSnapshot,
        userSnap: DocumentSnapshot,
        walletRef: DocumentReference,
        userRef: DocumentReference,
        txRef: DocumentReference,
        amount: Long,
        source: TransactionSource,
        requestedWithdrawable: Boolean,
        description: String,
        safeKey: String,
        referenceId: String?
    ): Long {
        val effectiveWithdrawable = WalletLedgerPolicy.isWithdrawableAllowedForSource(source, requestedWithdrawable)
        val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
        val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
        val pending = walletSnap.getLong("pendingReserved") ?: 0L
        val lifetimeEarned = walletSnap.getLong("lifetimeEarned") ?: 0L
        val lifetimeWithdrawn = walletSnap.getLong("lifetimeWithdrawn") ?: 0L

        val newEligible = if (effectiveWithdrawable) eligible + amount else eligible
        val newNonCashable = if (!effectiveWithdrawable) nonCashable + amount else nonCashable
        val updatedTotal = newEligible + newNonCashable

        if (!walletSnap.exists()) {
            tx.set(
                walletRef,
                mapOf(
                    "userId" to userId,
                    "totalBalance" to updatedTotal,
                    "eligibleBalance" to newEligible,
                    "nonCashableBalance" to newNonCashable,
                    "pendingReserved" to pending,
                    "lifetimeEarned" to lifetimeEarned + amount,
                    "lifetimeWithdrawn" to lifetimeWithdrawn,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        } else {
            tx.update(
                walletRef,
                mapOf(
                    "totalBalance" to updatedTotal,
                    "eligibleBalance" to newEligible,
                    "nonCashableBalance" to newNonCashable,
                    "lifetimeEarned" to lifetimeEarned + amount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        if (userSnap.exists()) {
            val prevEarned = userSnap.getLong("totalBcpEarned") ?: 0L
            tx.update(
                userRef,
                mapOf(
                    "totalBcpEarned" to prevEarned + amount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        val txPayload = mapOf(
            "userId" to userId,
            "type" to TransactionType.CREDIT.name,
            "source" to source.name,
            "amount" to amount,
            "withdrawableEligible" to effectiveWithdrawable,
            "status" to TransactionStatus.COMPLETED.name,
            "description" to description.take(240),
            "referenceId" to referenceId?.take(128),
            "idempotencyKey" to safeKey,
            "balanceAfter" to updatedTotal,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>

        tx.set(txRef, txPayload)
        return updatedTotal
    }

    suspend fun claimDailyCheckin(
        userId: String,
        config: RewardConfig?,
        pastCheckins: List<DailyCheckinRecord>,
        verifiedAdClaimId: String? = null
    ): Result<DailyCheckinRecord> {
        val dateKey = todayKey()
        RewardEngineLogic.canClaimCheckinToday(
            configEnabled = config?.enabled ?: true,
            dateKey = dateKey,
            existingDateKeys = pastCheckins.map { it.dateKey }
        ).onFailure { return Result.failure(it) }
        AdGatePolicy.canCreditRewardedAction(
            requireRewardedAd = config?.requireRewardedAd ?: false,
            verifiedClaimId = verifiedAdClaimId
        ).onFailure { return Result.failure(it) }

        val safeKey = WalletLedgerPolicy.sanitizeKey("checkin_${userId}_$dateKey")

        // When trusted Worker URL is configured, server is strictly authoritative.
        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            return try {
                val resp = backendApi.claimDailyCheckin(
                    IdempotentActionRequest(idempotencyKey = safeKey)
                )
                val body = resp.body()
                if (resp.isSuccessful && body?.success == true) {
                    Result.success(
                        DailyCheckinRecord(
                            id = dateKey,
                            userId = userId,
                            dateKey = dateKey,
                            streakDay = RewardEngineLogic.computeCheckinStreakDay(pastCheckins.firstOrNull()?.streakDay),
                            rewardBcp = body.rewardBcp
                        )
                    )
                } else {
                    val msg = extractServerErrorMessage(resp.errorBody()?.string(), body?.message ?: "Daily check-in rejected by server.")
                    Result.failure(IllegalStateException(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Network error contacting reward server. Tap Check-in again to safely retry.", e))
            }
        }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))

        val streakDay = RewardEngineLogic.computeCheckinStreakDay(pastCheckins.firstOrNull()?.streakDay)
        val reward = RewardEngineLogic.computeCheckinReward(
            baseRewardBcp = config?.baseRewardBcp ?: 20L,
            streakBonusBcp = config?.streakBonusBcp ?: 5L,
            streakDay = streakDay,
            dailyBudgetBcp = config?.dailyBudgetBcp ?: 1000L
        )
        val eligible = config?.withdrawableEligible ?: false

        val checkinRef = db.collection("users").document(uid).collection("checkins").document(dateKey)
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(safeKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)

        return try {
            db.runTransaction { tx ->
                // All reads first
                val checkinSnap = tx.get(checkinRef)
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)

                if (checkinSnap.exists() || txSnap.exists()) {
                    throw IllegalStateException("Today's check-in has already been claimed.")
                }

                tx.set(
                    checkinRef,
                    mapOf(
                        "userId" to uid,
                        "dateKey" to dateKey,
                        "streakDay" to streakDay,
                        "rewardBcp" to reward,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                applyWalletAndUserCreditInTx(
                    tx = tx,
                    userId = uid,
                    walletSnap = walletSnap,
                    userSnap = userSnap,
                    walletRef = walletRef,
                    userRef = userRef,
                    txRef = txRef,
                    amount = reward,
                    source = TransactionSource.DAILY_CHECKIN,
                    requestedWithdrawable = eligible,
                    description = "Daily Check-in Day $streakDay ($dateKey)",
                    safeKey = safeKey,
                    referenceId = dateKey
                )
            }.await()

            Result.success(
                DailyCheckinRecord(
                    id = dateKey,
                    userId = uid,
                    dateKey = dateKey,
                    streakDay = streakDay,
                    rewardBcp = reward
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, checkinRef.path)
            Result.failure(e)
        }
    }

    suspend fun playScratchCard(
        userId: String,
        config: RewardConfig?,
        todayCount: Int,
        totalCount: Int = 0,
        verifiedAdClaimId: String? = null
    ): Result<ScratchSession> {
        val limit = (config?.dailyLimit ?: 3L)
        RewardEngineLogic.canAttemptDailyFeature(
            featureLabel = "Scratch Card",
            enabled = config?.enabled ?: true,
            dailyLimit = limit,
            todayCount = todayCount,
            perUserTotalLimit = config?.perUserTotalLimit ?: 0L,
            totalCount = totalCount
        ).onFailure { return Result.failure(it) }
        AdGatePolicy.canCreditRewardedAction(
            requireRewardedAd = config?.requireRewardedAd ?: false,
            verifiedClaimId = verifiedAdClaimId
        ).onFailure { return Result.failure(it) }

        val dateKey = todayKey()
        val idempotencyKey = WalletLedgerPolicy.sanitizeKey("scratch_${userId}_${dateKey}_${UUID.randomUUID().toString().take(8)}")

        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            return try {
                val resp = backendApi.playScratchCard(IdempotentActionRequest(idempotencyKey = idempotencyKey))
                val body = resp.body()
                if (resp.isSuccessful && body?.success == true) {
                    Result.success(
                        ScratchSession(
                            id = idempotencyKey,
                            userId = userId,
                            dateKey = dateKey,
                            rewardBcp = body.rewardBcp,
                            verifiedByBackend = true
                        )
                    )
                } else {
                    val msg = extractServerErrorMessage(resp.errorBody()?.string(), body?.message ?: "Scratch card rejected by server.")
                    Result.failure(IllegalStateException(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Network error contacting reward server. Please try again.", e))
            }
        }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val scratchCfg = RewardEngineLogic.parseScratchConfig(config?.optionsJson, json)
        val picked = scratchCfg.prizes[secureRandom.nextInt(scratchCfg.prizes.size)].coerceIn(0L, 1000L)
        val eligible = config?.withdrawableEligible ?: false

        val sessionRef = db.collection("users").document(uid).collection("scratch_sessions").document(idempotencyKey)
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(idempotencyKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)

        return try {
            db.runTransaction { tx ->
                val sessionSnap = tx.get(sessionRef)
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)

                if (sessionSnap.exists() || txSnap.exists()) {
                    throw IllegalStateException("Duplicate scratch session blocked.")
                }

                tx.set(
                    sessionRef,
                    mapOf(
                        "userId" to uid,
                        "dateKey" to dateKey,
                        "rewardBcp" to picked,
                        "verifiedByBackend" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                if (picked > 0L) {
                    applyWalletAndUserCreditInTx(
                        tx = tx,
                        userId = uid,
                        walletSnap = walletSnap,
                        userSnap = userSnap,
                        walletRef = walletRef,
                        userRef = userRef,
                        txRef = txRef,
                        amount = picked,
                        source = TransactionSource.SCRATCH_CARD,
                        requestedWithdrawable = eligible,
                        description = "Scratch Card reward (+$picked BCP)",
                        safeKey = idempotencyKey,
                        referenceId = idempotencyKey
                    )
                }
            }.await()

            Result.success(
                ScratchSession(
                    id = idempotencyKey,
                    userId = uid,
                    dateKey = dateKey,
                    rewardBcp = picked,
                    verifiedByBackend = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, sessionRef.path)
            Result.failure(e)
        }
    }

    suspend fun playSpinWheel(
        userId: String,
        config: RewardConfig?,
        todayCount: Int,
        totalCount: Int = 0,
        verifiedAdClaimId: String? = null
    ): Result<SpinSession> {
        val limit = (config?.dailyLimit ?: 3L)
        RewardEngineLogic.canAttemptDailyFeature(
            featureLabel = "Spin Wheel",
            enabled = config?.enabled ?: true,
            dailyLimit = limit,
            todayCount = todayCount,
            perUserTotalLimit = config?.perUserTotalLimit ?: 0L,
            totalCount = totalCount
        ).onFailure { return Result.failure(it) }
        AdGatePolicy.canCreditRewardedAction(
            requireRewardedAd = config?.requireRewardedAd ?: false,
            verifiedClaimId = verifiedAdClaimId
        ).onFailure { return Result.failure(it) }

        val segments = parseSpinSegments(config?.optionsJson)
        val dateKey = todayKey()
        val idempotencyKey = WalletLedgerPolicy.sanitizeKey("spin_${userId}_${dateKey}_${UUID.randomUUID().toString().take(8)}")

        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            return try {
                val resp = backendApi.playSpinWheel(IdempotentActionRequest(idempotencyKey = idempotencyKey))
                val b = resp.body()
                if (resp.isSuccessful && b?.success == true) {
                    Result.success(
                        SpinSession(
                            id = idempotencyKey,
                            userId = userId,
                            dateKey = dateKey,
                            segmentLabel = b.label,
                            rewardBcp = b.rewardBcp,
                            probabilityPercent = b.probabilityPercent,
                            verifiedByBackend = true
                        )
                    )
                } else {
                    val msg = extractServerErrorMessage(resp.errorBody()?.string(), b?.message ?: "Spin rejected by server.")
                    Result.failure(IllegalStateException(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Network error contacting reward server. Please try again.", e))
            }
        }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val chosen = pickWeightedSegment(segments)
        val eligible = config?.withdrawableEligible ?: false
        val sessionRef = db.collection("users").document(uid).collection("spin_sessions").document(idempotencyKey)
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(idempotencyKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)

        return try {
            db.runTransaction { tx ->
                val sessionSnap = tx.get(sessionRef)
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)

                if (sessionSnap.exists() || txSnap.exists()) {
                    throw IllegalStateException("Duplicate spin session blocked.")
                }

                tx.set(
                    sessionRef,
                    mapOf(
                        "userId" to uid,
                        "dateKey" to dateKey,
                        "segmentLabel" to chosen.label.take(60),
                        "rewardBcp" to chosen.rewardBcp,
                        "probabilityPercent" to chosen.probabilityPercent,
                        "verifiedByBackend" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                if (chosen.rewardBcp > 0L) {
                    applyWalletAndUserCreditInTx(
                        tx = tx,
                        userId = uid,
                        walletSnap = walletSnap,
                        userSnap = userSnap,
                        walletRef = walletRef,
                        userRef = userRef,
                        txRef = txRef,
                        amount = chosen.rewardBcp,
                        source = TransactionSource.SPIN_WHEEL,
                        requestedWithdrawable = eligible,
                        description = "Spin Wheel: ${chosen.label} (+${chosen.rewardBcp} BCP)",
                        safeKey = idempotencyKey,
                        referenceId = idempotencyKey
                    )
                }
            }.await()

            Result.success(
                SpinSession(
                    id = idempotencyKey,
                    userId = uid,
                    dateKey = dateKey,
                    segmentLabel = chosen.label,
                    rewardBcp = chosen.rewardBcp,
                    probabilityPercent = chosen.probabilityPercent,
                    verifiedByBackend = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, sessionRef.path)
            Result.failure(e)
        }
    }

    /**
     * Policy-compliant AdMob Rewarded Ad credit.
     * ALWAYS non-withdrawable (withdrawableEligible = false).
     * Reuses caller-provided claimId so network retries are 100% idempotent (zero duplicate credit,
     * and safe recovery if network failed after server/Firestore commit).
     */
    suspend fun recordAdMobReward(
        userId: String,
        adUnitId: String,
        claimId: String,
        rewardBcp: Long,
        dailyLimit: Long,
        todayCount: Int,
        perUserTotalLimit: Long = 0L,
        totalCount: Int = 0
    ): Result<AdRewardRecord> {
        AdGatePolicy.canWatchRewardedAd(
            adsEnabled = true,
            dailyLimit = dailyLimit,
            todayCount = todayCount,
            perUserTotalLimit = perUserTotalLimit,
            totalCount = totalCount
        ).onFailure { return Result.failure(it) }
        val safeKey = WalletLedgerPolicy.sanitizeKey(
            claimId.ifBlank { "ad_${userId}_${todayKey()}_${UUID.randomUUID().toString().take(10)}" }
        )
        val dateKey = todayKey()
        val safeReward = rewardBcp.coerceIn(1L, 500L)

        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            return try {
                val resp = backendApi.verifyAdMobReward(
                    IdempotentActionRequest(
                        idempotencyKey = safeKey,
                        payload = mapOf("adUnitId" to adUnitId.take(128))
                    )
                )
                val body = resp.body()
                if (resp.isSuccessful && body?.success == true) {
                    Result.success(
                        AdRewardRecord(
                            id = safeKey,
                            userId = userId,
                            dateKey = dateKey,
                            adUnitId = adUnitId,
                            rewardBcp = body.rewardBcp.coerceAtLeast(1L),
                            withdrawableEligible = false,
                            idempotencyKey = safeKey
                        )
                    )
                } else {
                    val msg = extractServerErrorMessage(resp.errorBody()?.string(), body?.message ?: "Ad reward verification rejected.")
                    Result.failure(IllegalStateException(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Network interruption verifying ad reward. Tap Retry Verification.", e))
            }
        }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val adRef = db.collection("users").document(uid).collection("ad_rewards").document(safeKey)
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(safeKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)

        return try {
            db.runTransaction { tx ->
                val adSnap = tx.get(adRef)
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)

                if (adSnap.exists() && txSnap.exists()) {
                    // Already atomically credited for this exact claimId — return idempotently without double-credit!
                    return@runTransaction adSnap.getLong("rewardBcp") ?: safeReward
                }

                if (!adSnap.exists()) {
                    tx.set(
                        adRef,
                        mapOf(
                            "userId" to uid,
                            "dateKey" to dateKey,
                            "adUnitId" to adUnitId.take(128),
                            "rewardBcp" to safeReward,
                            "withdrawableEligible" to false,
                            "idempotencyKey" to safeKey,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (!txSnap.exists()) {
                    applyWalletAndUserCreditInTx(
                        tx = tx,
                        userId = uid,
                        walletSnap = walletSnap,
                        userSnap = userSnap,
                        walletRef = walletRef,
                        userRef = userRef,
                        txRef = txRef,
                        amount = safeReward,
                        source = TransactionSource.ADMOB_REWARD,
                        requestedWithdrawable = false,
                        description = "Watch Ad in-app bonus (+$safeReward non-cashable BCP)",
                        safeKey = safeKey,
                        referenceId = adUnitId
                    )
                }
                safeReward
            }.await().let { creditedAmount ->
                Result.success(
                    AdRewardRecord(
                        id = safeKey,
                        userId = uid,
                        dateKey = dateKey,
                        adUnitId = adUnitId,
                        rewardBcp = creditedAmount,
                        withdrawableEligible = false,
                        idempotencyKey = safeKey
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, adRef.path)
            Result.failure(e)
        }
    }

    suspend fun submitTask(
        userId: String,
        task: EarningTask,
        existingSubmissions: List<TaskSubmission>,
        answerText: String,
        referenceNumber: String,
        proofUrl: String
    ): Result<Unit> {
        TaskFilterLogic.canSubmitTask(task, existingSubmissions).onFailure { return Result.failure(it) }
        val trimmedAnswer = answerText.trim()
        if (trimmedAnswer.isBlank()) {
            return Result.failure(IllegalArgumentException("Please enter your task response."))
        }
        if (task.requiresReference && referenceNumber.isBlank()) {
            return Result.failure(IllegalArgumentException("Reference number is required for this task."))
        }
        if (task.requiresUrl && proofUrl.isBlank()) {
            return Result.failure(IllegalArgumentException("Proof URL is required for this task."))
        }
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val subId = "sub_${uid}_${task.id}_${UUID.randomUUID().toString().take(6)}"
        val subRef = db.collection("task_submissions").document(subId)

        return try {
            val payload = mapOf(
                "userId" to uid,
                "taskId" to task.id,
                "taskTitle" to task.title.take(120),
                "rewardBcp" to task.rewardBcp,
                "withdrawableEligible" to task.withdrawableEligible,
                "answerText" to trimmedAnswer.take(1000),
                "referenceNumber" to referenceNumber.trim().takeIf { it.isNotEmpty() }?.take(120),
                "proofUrl" to proofUrl.trim().takeIf { it.isNotEmpty() }?.take(500),
                "status" to SubmissionStatus.PENDING.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            subRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, subRef.path)
            Result.failure(e)
        }
    }

    fun parseScratchConfig(optionsJson: String?): ScratchConfigPayload =
        RewardEngineLogic.parseScratchConfig(optionsJson, json)

    fun parseScratchOptions(optionsJson: String?): List<Long> =
        parseScratchConfig(optionsJson).prizes

    fun parseSpinSegments(optionsJson: String?): List<SpinSegment> {
        if (!optionsJson.isNullOrBlank()) {
            try {
                val parsed = json.decodeFromString<List<SpinSegment>>(optionsJson)
                if (parsed.isNotEmpty()) return parsed
            } catch (_: Exception) { }
        }
        return defaultSpinSegments()
    }

    private fun pickWeightedSegment(segments: List<SpinSegment>): SpinSegment {
        val totalWeight = segments.sumOf { it.probabilityPercent.coerceAtLeast(0.1) }
        var roll = secureRandom.nextDouble() * totalWeight
        for (seg in segments) {
            roll -= seg.probabilityPercent.coerceAtLeast(0.1)
            if (roll <= 0.0) return seg
        }
        return segments.last()
    }

    companion object {
        fun defaultSpinSegments(): List<SpinSegment> = listOf(
            SpinSegment("5 BCP", 5L, 35.0, 0xFF2563EB),
            SpinSegment("10 BCP", 10L, 25.0, 0xFF059669),
            SpinSegment("15 BCP", 15L, 18.0, 0xFF4F46E5),
            SpinSegment("25 BCP", 25L, 12.0, 0xFFF59E0B),
            SpinSegment("50 BCP", 50L, 7.0, 0xFFE11D48),
            SpinSegment("100 BCP", 100L, 3.0, 0xFFD97706)
        )
    }
}
