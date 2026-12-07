package com.example.data.repository

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AdRewardRecord
import com.example.data.model.Campaign
import com.example.data.model.DailyCheckinRecord
import com.example.data.model.EarningTask
import com.example.data.model.RewardConfig
import com.example.data.model.ScratchSession
import com.example.data.model.SpinSegment
import com.example.data.model.SpinSession
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TransactionSource
import com.example.data.remote.BackendClientProvider
import com.example.data.remote.IdempotentActionRequest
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

    suspend fun claimDailyCheckin(
        userId: String,
        config: RewardConfig?,
        pastCheckins: List<DailyCheckinRecord>
    ): Result<DailyCheckinRecord> {
        val dateKey = todayKey()
        if (config != null && !config.enabled) {
            return Result.failure(IllegalStateException("Daily check-in is currently paused by Admin."))
        }
        if (pastCheckins.any { it.dateKey == dateKey }) {
            return Result.failure(IllegalStateException("Today's check-in has already been claimed."))
        }

        // If Cloudflare trusted backend is configured, route through server endpoint
        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            try {
                val resp = backendApi.claimDailyCheckin(
                    IdempotentActionRequest(idempotencyKey = "checkin_${userId}_$dateKey")
                )
                if (resp.isSuccessful && resp.body()?.success == true) {
                    val body = resp.body()!!
                    return Result.success(
                        DailyCheckinRecord(
                            id = dateKey,
                            userId = userId,
                            dateKey = dateKey,
                            streakDay = (pastCheckins.firstOrNull()?.streakDay ?: 0L) + 1L,
                            rewardBcp = body.rewardBcp
                        )
                    )
                }
            } catch (_: Exception) {
                // Fall back to Firestore atomic transaction if network/worker unreachable
            }
        }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))

        val base = (config?.baseRewardBcp ?: 20L).coerceIn(1L, 500L)
        val bonus = (config?.streakBonusBcp ?: 5L).coerceIn(0L, 100L)
        val streakDay = ((pastCheckins.firstOrNull()?.streakDay ?: 0L) % 7L) + 1L
        val reward = (base + (streakDay - 1L) * bonus).coerceAtMost(config?.dailyBudgetBcp ?: 1000L)
        val eligible = config?.withdrawableEligible ?: false

        val checkinRef = db.collection("users").document(uid).collection("checkins").document(dateKey)
        return try {
            val already = checkinRef.get().await().exists()
            if (already) return Result.failure(IllegalStateException("Already checked in today."))

            checkinRef.set(
                mapOf(
                    "userId" to uid,
                    "dateKey" to dateKey,
                    "streakDay" to streakDay,
                    "rewardBcp" to reward,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            walletRepository.atomicCreditBcp(
                userId = uid,
                amount = reward,
                source = TransactionSource.DAILY_CHECKIN,
                withdrawableEligible = eligible,
                description = "Daily Check-in Day $streakDay ($dateKey)",
                idempotencyKey = "checkin_${uid}_$dateKey",
                referenceId = dateKey
            ).getOrThrow()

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
        todayCount: Int
    ): Result<ScratchSession> {
        if (config != null && !config.enabled) {
            return Result.failure(IllegalStateException("Scratch Card is currently disabled by Admin."))
        }
        val limit = (config?.dailyLimit ?: 3L).toInt()
        if (todayCount >= limit) {
            return Result.failure(IllegalStateException("Daily scratch limit ($limit) reached. Come back tomorrow!"))
        }

        val dateKey = todayKey()
        val idempotencyKey = "scratch_${userId}_${dateKey}_${UUID.randomUUID().toString().take(8)}"

        val backendApi = BackendClientProvider.createOrNull(auth)
        var backendVerified = false
        var rewardBcp: Long? = null

        if (backendApi != null) {
            try {
                val resp = backendApi.playScratchCard(IdempotentActionRequest(idempotencyKey = idempotencyKey))
                if (resp.isSuccessful && resp.body()?.success == true) {
                    backendVerified = true
                    rewardBcp = resp.body()!!.rewardBcp
                }
            } catch (_: Exception) { }
        }

        if (rewardBcp != null && backendVerified) {
            return Result.success(
                ScratchSession(
                    id = idempotencyKey,
                    userId = userId,
                    dateKey = dateKey,
                    rewardBcp = rewardBcp,
                    verifiedByBackend = true
                )
            )
        }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val options = parseScratchOptions(config?.optionsJson)
        val picked = options[secureRandom.nextInt(options.size)].coerceIn(0L, 1000L)
        val eligible = config?.withdrawableEligible ?: false

        val sessionRef = db.collection("users").document(uid).collection("scratch_sessions").document(idempotencyKey)
        return try {
            sessionRef.set(
                mapOf(
                    "userId" to uid,
                    "dateKey" to dateKey,
                    "rewardBcp" to picked,
                    "verifiedByBackend" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (picked > 0L) {
                walletRepository.atomicCreditBcp(
                    userId = uid,
                    amount = picked,
                    source = TransactionSource.SCRATCH_CARD,
                    withdrawableEligible = eligible,
                    description = "Scratch Card reward (+$picked BCP)",
                    idempotencyKey = idempotencyKey,
                    referenceId = idempotencyKey
                ).getOrThrow()
            }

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
        todayCount: Int
    ): Result<SpinSession> {
        if (config != null && !config.enabled) {
            return Result.failure(IllegalStateException("Spin Wheel is currently disabled by Admin."))
        }
        val limit = (config?.dailyLimit ?: 3L).toInt()
        if (todayCount >= limit) {
            return Result.failure(IllegalStateException("Daily spin limit ($limit) reached."))
        }

        val segments = parseSpinSegments(config?.optionsJson)
        val dateKey = todayKey()
        val idempotencyKey = "spin_${userId}_${dateKey}_${UUID.randomUUID().toString().take(8)}"

        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            try {
                val resp = backendApi.playSpinWheel(IdempotentActionRequest(idempotencyKey = idempotencyKey))
                if (resp.isSuccessful && resp.body()?.success == true) {
                    val b = resp.body()!!
                    return Result.success(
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
                }
            } catch (_: Exception) { }
        }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val chosen = pickWeightedSegment(segments)
        val eligible = config?.withdrawableEligible ?: false
        val sessionRef = db.collection("users").document(uid).collection("spin_sessions").document(idempotencyKey)

        return try {
            sessionRef.set(
                mapOf(
                    "userId" to uid,
                    "dateKey" to dateKey,
                    "segmentLabel" to chosen.label.take(60),
                    "rewardBcp" to chosen.rewardBcp,
                    "probabilityPercent" to chosen.probabilityPercent,
                    "verifiedByBackend" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (chosen.rewardBcp > 0L) {
                walletRepository.atomicCreditBcp(
                    userId = uid,
                    amount = chosen.rewardBcp,
                    source = TransactionSource.SPIN_WHEEL,
                    withdrawableEligible = eligible,
                    description = "Spin Wheel: ${chosen.label} (+${chosen.rewardBcp} BCP)",
                    idempotencyKey = idempotencyKey,
                    referenceId = idempotencyKey
                ).getOrThrow()
            }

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
     */
    suspend fun recordAdMobReward(
        userId: String,
        adUnitId: String,
        rewardBcp: Long,
        dailyLimit: Long,
        todayCount: Int
    ): Result<AdRewardRecord> {
        if (todayCount >= dailyLimit) {
            return Result.failure(IllegalStateException("Daily Watch Ad reward limit ($dailyLimit) reached."))
        }
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val dateKey = todayKey()
        val idempotencyKey = "ad_${uid}_${dateKey}_${UUID.randomUUID().toString().take(10)}"
        val safeReward = rewardBcp.coerceIn(1L, 500L)
        val adRef = db.collection("users").document(uid).collection("ad_rewards").document(idempotencyKey)

        return try {
            adRef.set(
                mapOf(
                    "userId" to uid,
                    "dateKey" to dateKey,
                    "adUnitId" to adUnitId.take(128),
                    "rewardBcp" to safeReward,
                    "withdrawableEligible" to false,
                    "idempotencyKey" to idempotencyKey,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            walletRepository.atomicCreditBcp(
                userId = uid,
                amount = safeReward,
                source = TransactionSource.ADMOB_REWARD,
                withdrawableEligible = false,
                description = "Watch Ad in-app bonus (+$safeReward non-cashable BCP)",
                idempotencyKey = idempotencyKey,
                referenceId = adUnitId
            ).getOrThrow()

            Result.success(
                AdRewardRecord(
                    id = idempotencyKey,
                    userId = uid,
                    dateKey = dateKey,
                    adUnitId = adUnitId,
                    rewardBcp = safeReward,
                    withdrawableEligible = false,
                    idempotencyKey = idempotencyKey
                )
            )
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
        answerText: String,
        referenceNumber: String,
        proofUrl: String
    ): Result<Unit> {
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

    fun parseScratchOptions(optionsJson: String?): List<Long> {
        if (!optionsJson.isNullOrBlank()) {
            try {
                val parsed = json.decodeFromString<List<Long>>(optionsJson)
                if (parsed.isNotEmpty()) return parsed
            } catch (_: Exception) { }
        }
        return listOf(5L, 10L, 15L, 20L, 25L, 50L)
    }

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
            SpinSegment("5 BCP", 5L, 35.0, 0xFF3B82F6),
            SpinSegment("10 BCP", 10L, 25.0, 0xFF10B981),
            SpinSegment("15 BCP", 15L, 18.0, 0xFF8B5CF6),
            SpinSegment("25 BCP", 25L, 12.0, 0xFFF59E0B),
            SpinSegment("50 BCP", 50L, 7.0, 0xFFE11D48),
            SpinSegment("100 BCP", 100L, 3.0, 0xFFF5B700)
        )
    }
}
