package com.example.data.repository

import com.example.core.AnalyticsManager
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AdCooldownConfigPayload
import com.example.data.model.AdCooldownRecord
import com.example.data.model.AdNetworkType
import com.example.data.model.AdRewardRecord
import com.example.data.model.AppSetting
import com.example.data.model.Campaign
import com.example.data.model.DailyCheckinRecord
import com.example.data.model.EarningTask
import com.example.data.model.MiniGameRule
import com.example.data.model.HtmlGameConfig
import com.example.data.model.MiniGamesConfigPayload
import com.example.data.model.QuizConfigPayload
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.RewardConfig
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.ScratchSession
import com.example.data.model.SpinSegment
import com.example.data.model.SpinSession
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TaskVerificationMode
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionStatus
import com.example.data.model.TransactionType
import com.example.data.remote.BackendClientProvider
import com.example.data.remote.IdempotentActionRequest
import com.example.domain.AdCooldownPolicy
import com.example.domain.AdGatePolicy
import com.example.domain.MiniGamePolicy
import com.example.domain.QuizPolicy
import com.example.domain.ReferralPolicy
import com.example.domain.RewardEngineLogic
import com.example.domain.SpinWheelPolicy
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

    private fun todayKey(offsetMillis: Long = 0L): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() + offsetMillis))

    private fun yesterdayKey(offsetMillis: Long = 0L): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() + offsetMillis - 86_400_000L))

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Google Sign-In required.")

    fun observeRewardConfigs(): Flow<Map<String, RewardConfig>> =
        db.collection("reward_configs")
            .snapshots()
            .map { snap ->
                snap.toObjects(RewardConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .associateBy { it.featureKey.ifBlank { it.id } }
            }

    fun observeAdCooldownConfig(): Flow<AdCooldownConfigPayload> =
        db.collection("app_settings").document("ad_cooldowns")
            .snapshots()
            .map { snap ->
                val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (setting != null && setting.payloadJson.isNotBlank()) {
                    try {
                        json.decodeFromString<AdCooldownConfigPayload>(setting.payloadJson)
                    } catch (_: Exception) {
                        AdCooldownConfigPayload()
                    }
                } else AdCooldownConfigPayload()
            }

    fun observeAdCooldowns(userId: String): Flow<Map<String, AdCooldownRecord>> =
        db.collection("users").document(userId).collection("ad_cooldowns")
            .snapshots()
            .map { snap ->
                snap.toObjects(AdCooldownRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .associateBy { it.featureKey.ifBlank { it.id } }
            }

    fun observeMiniGamesConfig(): Flow<MiniGamesConfigPayload> =
        db.collection("app_settings").document("mini_games")
            .snapshots()
            .map { snap ->
                val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (setting != null && setting.payloadJson.isNotBlank()) {
                    try {
                        json.decodeFromString<MiniGamesConfigPayload>(setting.payloadJson)
                    } catch (_: Exception) {
                        MiniGamesConfigPayload()
                    }
                } else MiniGamesConfigPayload()
            }

    fun observeQuizConfig(): Flow<QuizConfigPayload> =
        db.collection("app_settings").document("quiz_config")
            .snapshots()
            .map { snap ->
                val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (setting != null && setting.payloadJson.isNotBlank()) {
                    try {
                        json.decodeFromString<QuizConfigPayload>(setting.payloadJson)
                    } catch (_: Exception) {
                        QuizConfigPayload()
                    }
                } else QuizConfigPayload()
            }

    fun observeHtmlGames(): Flow<List<HtmlGameConfig>> =
        db.collection("html_games")
            .snapshots()
            .map { snap ->
                snap.toObjects(HtmlGameConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedWith(compareBy({ it.displayOrder }, { it.title.lowercase() }))
            }

    suspend fun fetchServerClockOffsetMillis(): Long {
        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            try {
                val res = backendApi.getServerTime()
                val body = res.body()
                if (res.isSuccessful && body != null && body.serverTimeMillis > 0L) {
                    return body.serverTimeMillis - System.currentTimeMillis()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        return 0L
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

    private fun parseReferralSettingsFromSnap(refSettingsSnap: DocumentSnapshot?): ReferralSettingsPayload {
        val rawJson = refSettingsSnap?.getString("payloadJson")
        if (!rawJson.isNullOrBlank()) {
            try {
                return json.decodeFromString<ReferralSettingsPayload>(rawJson)
            } catch (_: Exception) {
            }
        }
        return ReferralSettingsPayload()
    }

    private fun queueUplineCommissionsInTx(
        tx: Transaction,
        userId: String,
        userSnap: DocumentSnapshot,
        refSettingsSnap: DocumentSnapshot?,
        earnedBcp: Long,
        sourceKey: String
    ) {
        if (earnedBcp <= 0L || !userSnap.exists()) return
        val chain = (userSnap.get("referralChain") as? List<*>)
            ?.mapNotNull { it as? String }
            .orEmpty()
        if (chain.isEmpty()) return
        val settings = parseReferralSettingsFromSnap(refSettingsSnap)
        val payouts = ReferralPolicy.resolveCommissionPayouts(userId, chain, earnedBcp, settings)
        if (payouts.isEmpty()) return

        val referredName = (userSnap.getString("displayName") ?: "Student").ifBlank { "Student" }.take(80)
        val refCode = (userSnap.getString("referredByCode") ?: userSnap.getString("referralCode") ?: "COMM")
            .ifBlank { "COMM" }
            .take(32)
            .let { if (it.length < 4) "COMM" else it }

        payouts.forEach { (level, pair) ->
            val (ancestorUid, commBcp) = pair
            val docId = WalletLedgerPolicy.sanitizeKey("comm_${sourceKey}_L$level").take(128)
            val payoutRef = db.collection("referral_payouts").document(docId)
            tx.set(
                payoutRef,
                mapOf(
                    "referrerUserId" to ancestorUid,
                    "referredUserId" to userId,
                    "referredUserName" to referredName,
                    "referralCode" to refCode,
                    "level" to level.toLong(),
                    "referrerRewardBcp" to commBcp,
                    "refereeRewardBcp" to 0L,
                    "withdrawableEligible" to settings.rewardWithdrawableEligible,
                    "status" to "PENDING_REFERRER_CLAIM",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
        }
    }

    suspend fun claimDailyCheckin(
        userId: String,
        config: RewardConfig?,
        pastCheckins: List<DailyCheckinRecord>,
        verifiedAdClaimId: String? = null,
        serverClockOffsetMillis: Long = 0L
    ): Result<DailyCheckinRecord> {
        val dateKey = todayKey(serverClockOffsetMillis)
        RewardEngineLogic.canClaimCheckinToday(
            configEnabled = config?.enabled ?: true,
            dateKey = dateKey,
            existingDateKeys = pastCheckins.map { it.dateKey }
        ).onFailure { return Result.failure(it) }
        AdGatePolicy.canCreditRewardedAction(
            requireRewardedAd = config?.requireRewardedAd ?: false,
            verifiedClaimId = verifiedAdClaimId
        ).onFailure { return Result.failure(it) }

        val lastCheckin = pastCheckins.firstOrNull()
        val streakDay = if (lastCheckin != null && lastCheckin.dateKey == yesterdayKey(serverClockOffsetMillis)) {
            RewardEngineLogic.computeCheckinStreakDay(lastCheckin.streakDay)
        } else {
            1L
        }
        val safeKey = WalletLedgerPolicy.sanitizeKey("checkin_${userId}_$dateKey")

        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            return try {
                val payload = if (!verifiedAdClaimId.isNullOrBlank()) mapOf("adClaimId" to verifiedAdClaimId) else emptyMap()
                val resp = backendApi.claimDailyCheckin(
                    IdempotentActionRequest(idempotencyKey = safeKey, payload = payload)
                )
                val body = resp.body()
                if (resp.isSuccessful && body?.success == true) {
                    Result.success(
                        DailyCheckinRecord(
                            id = dateKey,
                            userId = userId,
                            dateKey = dateKey,
                            streakDay = streakDay,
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

        val checkinCfg = RewardEngineLogic.parseCheckinConfig(
            optionsJson = config?.optionsJson,
            fallbackBase = config?.baseRewardBcp ?: 20L,
            fallbackBonus = config?.streakBonusBcp ?: 5L,
            fallbackBudget = config?.dailyBudgetBcp ?: 1000L,
            json = json
        )
        val reward = RewardEngineLogic.computeCheckinRewardForDay(
            streakDay = streakDay,
            configPayload = checkinCfg,
            baseRewardBcp = config?.baseRewardBcp ?: 20L,
            streakBonusBcp = config?.streakBonusBcp ?: 5L,
            dailyBudgetBcp = config?.dailyBudgetBcp ?: 1000L
        )
        val eligible = config?.withdrawableEligible ?: false
        val safeClaimId = verifiedAdClaimId?.takeIf { it.isNotBlank() }?.let { WalletLedgerPolicy.sanitizeKey(it) }

        val checkinRef = db.collection("users").document(uid).collection("checkins").document(dateKey)
        val adClaimRef = safeClaimId?.let { db.collection("users").document(uid).collection("ad_claims").document(it) }
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(safeKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)
        val refSettingsRef = db.collection("app_settings").document("referral")

        return try {
            db.runTransaction { tx ->
                val checkinSnap = tx.get(checkinRef)
                val adClaimSnap = adClaimRef?.let { tx.get(it) }
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)
                val refSettingsSnap = tx.get(refSettingsRef)

                if (checkinSnap.exists() || txSnap.exists()) {
                    throw IllegalStateException("Today's check-in has already been claimed.")
                }
                if (adClaimSnap != null && adClaimSnap.exists()) {
                    throw IllegalStateException("Rewarded ad claim was already redeemed.")
                }

                if (adClaimRef != null && safeClaimId != null) {
                    tx.set(
                        adClaimRef,
                        mapOf(
                            "userId" to uid,
                            "claimId" to safeClaimId,
                            "featureKey" to "daily_checkin",
                            "rewardBcp" to reward,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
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
                queueUplineCommissionsInTx(tx, uid, userSnap, refSettingsSnap, reward, safeKey)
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
        verifiedAdClaimId: String? = null,
        clientRoundId: String? = null,
        fixedRewardBcp: Long? = null,
        cooldownConfig: AdCooldownConfigPayload = AdCooldownConfigPayload(),
        currentScratchCooldown: AdCooldownRecord? = null,
        serverClockOffsetMillis: Long = 0L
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

        val requireAd = true
        val nowServerMillis = System.currentTimeMillis() + serverClockOffsetMillis
        if (requireAd && cooldownConfig.scratchCooldownEnabled && currentScratchCooldown != null) {
            val remMillis = AdCooldownPolicy.remainingCooldownMillis(
                cooldownUntilMillis = currentScratchCooldown.cooldownUntilMillis,
                serverNowMillis = nowServerMillis
            )
            if (remMillis > 0L) {
                val remSec = (remMillis + 999L) / 1000L
                return Result.failure(
                    IllegalStateException("Scratch cooldown active. Wait ${AdCooldownPolicy.formatCooldownSeconds(remSec)}.")
                )
            }
        }

        AdGatePolicy.canCreditRewardedAction(
            requireRewardedAd = requireAd,
            verifiedClaimId = verifiedAdClaimId
        ).onFailure { return Result.failure(it) }

        val dateKey = todayKey(serverClockOffsetMillis)
        val roundSuffix = clientRoundId?.trim()?.takeIf { it.isNotBlank() } ?: "${dateKey}_${UUID.randomUUID().toString().take(8)}"
        val idempotencyKey = WalletLedgerPolicy.sanitizeKey("scratch_${userId}_$roundSuffix")

        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            return try {
                val payload = buildMap {
                    if (!verifiedAdClaimId.isNullOrBlank()) put("adClaimId", verifiedAdClaimId)
                    if (fixedRewardBcp != null) put("previewRewardBcp", fixedRewardBcp.toString())
                }
                val resp = backendApi.playScratchCard(IdempotentActionRequest(idempotencyKey = idempotencyKey, payload = payload))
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
        val basePicked = fixedRewardBcp?.coerceIn(0L, 1000L)
            ?: RewardEngineLogic.selectScratchPrize(scratchCfg, secureRandom.nextDouble()).coerceIn(0L, 1000L)
        val eligible = config?.withdrawableEligible ?: false
        val safeClaimId = verifiedAdClaimId?.takeIf { it.isNotBlank() }?.let { WalletLedgerPolicy.sanitizeKey(it) }

        val sessionRef = db.collection("users").document(uid).collection("scratch_sessions").document(idempotencyKey)
        val adClaimRef = safeClaimId?.let { db.collection("users").document(uid).collection("ad_claims").document(it) }
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(idempotencyKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)
        val scratchCooldownRef = db.collection("users").document(uid).collection("ad_cooldowns").document("scratch")
        val refSettingsRef = db.collection("app_settings").document("referral")

        return try {
            val finalReward = db.runTransaction { tx ->
                val sessionSnap = tx.get(sessionRef)
                val adClaimSnap = adClaimRef?.let { tx.get(it) }
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)
                val scratchCooldownSnap = if (requireAd && safeClaimId != null) tx.get(scratchCooldownRef) else null
                val refSettingsSnap = tx.get(refSettingsRef)

                if (sessionSnap.exists() || txSnap.exists()) {
                    throw IllegalStateException("Duplicate scratch session blocked.")
                }
                if (adClaimSnap != null && adClaimSnap.exists()) {
                    throw IllegalStateException("Rewarded ad claim was already redeemed.")
                }
                if (scratchCooldownSnap != null && scratchCooldownSnap.exists() && cooldownConfig.scratchCooldownEnabled) {
                    val existingUntil = scratchCooldownSnap.getLong("cooldownUntilMillis") ?: 0L
                    if (existingUntil > nowServerMillis) {
                        val remSec = ((existingUntil - nowServerMillis) + 999L) / 1000L
                        throw IllegalStateException("Scratch cooldown active. Wait ${AdCooldownPolicy.formatCooldownSeconds(remSec)}.")
                    }
                }

                val prevDate = scratchCooldownSnap?.getString("dateKey") ?: ""
                val prevDaily = if (prevDate == dateKey) (scratchCooldownSnap?.getLong("dailyCount") ?: todayCount.toLong()) else todayCount.toLong()
                val prevTotal = scratchCooldownSnap?.getLong("totalCount") ?: totalCount.toLong()
                val adNumber = prevDaily + 1L
                val picked = if (fixedRewardBcp != null) {
                    fixedRewardBcp.coerceIn(0L, 1000L)
                } else {
                    AdCooldownPolicy.rewardBcpForAdNumber(
                        adNumber = adNumber,
                        tiers = cooldownConfig.scratchTiers,
                        fallbackRewardBcp = basePicked
                    ).coerceIn(0L, 1000L)
                }

                if (adClaimRef != null && safeClaimId != null) {
                    tx.set(
                        adClaimRef,
                        mapOf(
                            "userId" to uid,
                            "claimId" to safeClaimId,
                            "featureKey" to "scratch_card",
                            "rewardBcp" to picked,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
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

                if (scratchCooldownSnap != null) {
                    val cooldownSec = AdCooldownPolicy.cooldownSecondsForAdNumber(
                        adNumber = adNumber,
                        featureCooldownEnabled = cooldownConfig.scratchCooldownEnabled,
                        tiers = cooldownConfig.scratchTiers
                    )
                    val cooldownUntil = if (cooldownSec > 0L) nowServerMillis + cooldownSec * 1000L else 0L
                    tx.set(
                        scratchCooldownRef,
                        mapOf(
                            "userId" to uid,
                            "featureKey" to "scratch",
                            "dateKey" to dateKey,
                            "dailyCount" to adNumber,
                            "totalCount" to (prevTotal + 1L),
                            "lastAdNumber" to adNumber,
                            "cooldownSecondsApplied" to cooldownSec,
                            "cooldownUntilMillis" to cooldownUntil,
                            "lastAdWatchedAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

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
                    queueUplineCommissionsInTx(tx, uid, userSnap, refSettingsSnap, picked, idempotencyKey)
                }
                picked
            }.await()

            Result.success(
                ScratchSession(
                    id = idempotencyKey,
                    userId = uid,
                    dateKey = dateKey,
                    rewardBcp = finalReward,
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
        verifiedAdClaimId: String? = null,
        preferredSegmentIndex: Int? = null,
        clientRoundId: String? = null,
        fixedRewardBcp: Long? = null,
        cooldownConfig: AdCooldownConfigPayload = AdCooldownConfigPayload(),
        currentSpinCooldown: AdCooldownRecord? = null,
        serverClockOffsetMillis: Long = 0L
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

        val requireAd = true
        val nowServerMillis = System.currentTimeMillis() + serverClockOffsetMillis
        if (requireAd && cooldownConfig.spinCooldownEnabled && currentSpinCooldown != null) {
            val remMillis = AdCooldownPolicy.remainingCooldownMillis(
                cooldownUntilMillis = currentSpinCooldown.cooldownUntilMillis,
                serverNowMillis = nowServerMillis
            )
            if (remMillis > 0L) {
                val remSec = (remMillis + 999L) / 1000L
                return Result.failure(
                    IllegalStateException("Spin Ad cooldown active. Wait ${AdCooldownPolicy.formatCooldownSeconds(remSec)}.")
                )
            }
        }

        AdGatePolicy.canCreditRewardedAction(
            requireRewardedAd = requireAd,
            verifiedClaimId = verifiedAdClaimId
        ).onFailure { return Result.failure(it) }

        val enabledSegments = parseEnabledSpinSegments(config?.optionsJson)
        val dateKey = todayKey(serverClockOffsetMillis)
        val roundSuffix = clientRoundId?.trim()?.takeIf { it.isNotBlank() } ?: "${dateKey}_${UUID.randomUUID().toString().take(8)}"
        val idempotencyKey = WalletLedgerPolicy.sanitizeKey("spin_${userId}_$roundSuffix")

        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            return try {
                val payload = buildMap {
                    if (!verifiedAdClaimId.isNullOrBlank()) put("adClaimId", verifiedAdClaimId)
                    if (preferredSegmentIndex != null && preferredSegmentIndex in enabledSegments.indices) {
                        put("preferredSegmentIndex", preferredSegmentIndex.toString())
                    }
                }
                val resp = backendApi.playSpinWheel(
                    IdempotentActionRequest(idempotencyKey = idempotencyKey, payload = payload)
                )
                val b = resp.body()
                if (resp.isSuccessful && b?.success == true) {
                    val resolvedIndex = if (b.segmentIndex >= 0) {
                        b.segmentIndex.toLong()
                    } else {
                        enabledSegments.indexOfFirst { it.label == b.label }.coerceAtLeast(0).toLong()
                    }
                    Result.success(
                        SpinSession(
                            id = idempotencyKey,
                            userId = userId,
                            dateKey = dateKey,
                            segmentLabel = b.label,
                            segmentIndex = resolvedIndex,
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
        val chosenIdxInt = if (preferredSegmentIndex != null && preferredSegmentIndex in enabledSegments.indices) {
            preferredSegmentIndex
        } else {
            SpinWheelPolicy.selectWeightedSegment(enabledSegments, secureRandom.nextDouble()).enabledIndex
        }
        val chosen = enabledSegments[chosenIdxInt]
        val chosenIdx = chosenIdxInt.toLong()
        val eligible = config?.withdrawableEligible ?: false
        val safeClaimId = verifiedAdClaimId?.takeIf { it.isNotBlank() }?.let { WalletLedgerPolicy.sanitizeKey(it) }
        val sessionRef = db.collection("users").document(uid).collection("spin_sessions").document(idempotencyKey)
        val adClaimRef = safeClaimId?.let { db.collection("users").document(uid).collection("ad_claims").document(it) }
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(idempotencyKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)
        val spinCooldownRef = db.collection("users").document(uid).collection("ad_cooldowns").document("spin")
        val refSettingsRef = db.collection("app_settings").document("referral")

        return try {
            val finalReward = db.runTransaction { tx ->
                val sessionSnap = tx.get(sessionRef)
                val adClaimSnap = adClaimRef?.let { tx.get(it) }
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)
                val spinCooldownSnap = if (requireAd && !verifiedAdClaimId.isNullOrBlank()) tx.get(spinCooldownRef) else null
                val refSettingsSnap = tx.get(refSettingsRef)

                if (sessionSnap.exists() || txSnap.exists()) {
                    throw IllegalStateException("Duplicate spin session blocked.")
                }
                if (adClaimSnap != null && adClaimSnap.exists()) {
                    throw IllegalStateException("Rewarded ad claim was already redeemed.")
                }

                if (spinCooldownSnap != null && spinCooldownSnap.exists() && cooldownConfig.spinCooldownEnabled) {
                    val existingUntil = spinCooldownSnap.getLong("cooldownUntilMillis") ?: 0L
                    if (existingUntil > nowServerMillis) {
                        val remSec = ((existingUntil - nowServerMillis) + 999L) / 1000L
                        throw IllegalStateException("Spin Ad cooldown active. Wait ${AdCooldownPolicy.formatCooldownSeconds(remSec)}.")
                    }
                }

                val prevDate = spinCooldownSnap?.getString("dateKey") ?: ""
                val prevDaily = if (prevDate == dateKey) (spinCooldownSnap?.getLong("dailyCount") ?: todayCount.toLong()) else todayCount.toLong()
                val prevTotal = spinCooldownSnap?.getLong("totalCount") ?: totalCount.toLong()
                val adNumber = prevDaily + 1L
                val rewardBcp = if (fixedRewardBcp != null) {
                    fixedRewardBcp.coerceIn(0L, 1000L)
                } else {
                    AdCooldownPolicy.rewardBcpForAdNumber(
                        adNumber = adNumber,
                        tiers = cooldownConfig.spinTiers,
                        fallbackRewardBcp = chosen.rewardBcp
                    ).coerceIn(0L, 1000L)
                }

                if (adClaimRef != null && safeClaimId != null) {
                    tx.set(
                        adClaimRef,
                        mapOf(
                            "userId" to uid,
                            "claimId" to safeClaimId,
                            "featureKey" to "spin_wheel",
                            "rewardBcp" to rewardBcp,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    sessionRef,
                    mapOf(
                        "userId" to uid,
                        "dateKey" to dateKey,
                        "segmentLabel" to chosen.label.take(60),
                        "segmentIndex" to chosenIdx,
                        "rewardBcp" to rewardBcp,
                        "probabilityPercent" to chosen.probabilityPercent,
                        "verifiedByBackend" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                if (spinCooldownSnap != null) {
                    val cooldownSec = AdCooldownPolicy.cooldownSecondsForAdNumber(
                        adNumber = adNumber,
                        featureCooldownEnabled = cooldownConfig.spinCooldownEnabled,
                        tiers = cooldownConfig.spinTiers
                    )
                    val cooldownUntil = if (cooldownSec > 0L) nowServerMillis + cooldownSec * 1000L else 0L
                    tx.set(
                        spinCooldownRef,
                        mapOf(
                            "userId" to uid,
                            "featureKey" to "spin",
                            "dateKey" to dateKey,
                            "dailyCount" to adNumber,
                            "totalCount" to (prevTotal + 1L),
                            "lastAdNumber" to adNumber,
                            "cooldownSecondsApplied" to cooldownSec,
                            "cooldownUntilMillis" to cooldownUntil,
                            "lastAdWatchedAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (rewardBcp > 0L) {
                    applyWalletAndUserCreditInTx(
                        tx = tx,
                        userId = uid,
                        walletSnap = walletSnap,
                        userSnap = userSnap,
                        walletRef = walletRef,
                        userRef = userRef,
                        txRef = txRef,
                        amount = rewardBcp,
                        source = TransactionSource.SPIN_WHEEL,
                        requestedWithdrawable = eligible,
                        description = "Spin Wheel: ${chosen.label} (+$rewardBcp BCP)",
                        safeKey = idempotencyKey,
                        referenceId = idempotencyKey
                    )
                    queueUplineCommissionsInTx(tx, uid, userSnap, refSettingsSnap, rewardBcp, idempotencyKey)
                }
                rewardBcp
            }.await()

            Result.success(
                SpinSession(
                    id = idempotencyKey,
                    userId = uid,
                    dateKey = dateKey,
                    segmentLabel = chosen.label,
                    segmentIndex = chosenIdx,
                    rewardBcp = finalReward,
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
     * Policy-compliant Rewarded Ad credit (AdMob or Unity Ads).
     * ALWAYS non-withdrawable (withdrawableEligible = false) and enforces tiered cooldown.
     */
    suspend fun recordAdMobReward(
        userId: String,
        adUnitId: String,
        claimId: String,
        rewardBcp: Long,
        dailyLimit: Long,
        todayCount: Int,
        perUserTotalLimit: Long = 0L,
        totalCount: Int = 0,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB,
        featureKey: String = "watch_ad",
        cooldownConfig: AdCooldownConfigPayload = AdCooldownConfigPayload(),
        currentWatchCooldown: AdCooldownRecord? = null,
        serverClockOffsetMillis: Long = 0L
    ): Result<AdRewardRecord> {
        AdGatePolicy.canWatchRewardedAd(
            adsEnabled = true,
            dailyLimit = dailyLimit,
            todayCount = todayCount,
            perUserTotalLimit = perUserTotalLimit,
            totalCount = totalCount
        ).onFailure { return Result.failure(it) }

        val nowServerMillis = System.currentTimeMillis() + serverClockOffsetMillis
        if (cooldownConfig.watchAdCooldownEnabled && currentWatchCooldown != null) {
            val remMillis = AdCooldownPolicy.remainingCooldownMillis(
                cooldownUntilMillis = currentWatchCooldown.cooldownUntilMillis,
                serverNowMillis = nowServerMillis
            )
            if (remMillis > 0L) {
                val remSec = (remMillis + 999L) / 1000L
                return Result.failure(
                    IllegalStateException("Cooldown active. Wait ${AdCooldownPolicy.formatCooldownSeconds(remSec)} before next ad.")
                )
            }
        }

        val safeKey = WalletLedgerPolicy.sanitizeKey(
            claimId.ifBlank { "ad_${userId}_${todayKey(serverClockOffsetMillis)}_${UUID.randomUUID().toString().take(10)}" }
        )
        val dateKey = todayKey(serverClockOffsetMillis)
        val safeReward = rewardBcp.coerceIn(1L, 500L)

        val backendApi = BackendClientProvider.createOrNull(auth)
        if (backendApi != null) {
            return try {
                val resp = backendApi.verifyAdMobReward(
                    IdempotentActionRequest(
                        idempotencyKey = safeKey,
                        payload = mapOf(
                            "adUnitId" to adUnitId.take(128),
                            "adNetwork" to adNetwork.name,
                            "featureKey" to featureKey
                        )
                    )
                )
                val body = resp.body()
                if (resp.isSuccessful && body?.success == true) {
                    Result.success(
                        AdRewardRecord(
                            id = safeKey,
                            userId = userId,
                            dateKey = dateKey,
                            adNetwork = adNetwork.name,
                            adUnitId = adUnitId,
                            featureKey = featureKey,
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
        val adClaimRef = db.collection("users").document(uid).collection("ad_claims").document(safeKey)
        val cooldownRef = db.collection("users").document(uid).collection("ad_cooldowns").document("watch_ad")
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(safeKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)
        val refSettingsRef = db.collection("app_settings").document("referral")
        val txSource = when (adNetwork) {
            AdNetworkType.UNITY -> TransactionSource.UNITY_AD_REWARD
            AdNetworkType.META -> TransactionSource.META_AD_REWARD
            AdNetworkType.ADMOB -> TransactionSource.ADMOB_REWARD
        }

        return try {
            db.runTransaction { tx ->
                val adSnap = tx.get(adRef)
                val adClaimSnap = tx.get(adClaimRef)
                val txSnap = tx.get(txRef)
                val cooldownSnap = tx.get(cooldownRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)
                val refSettingsSnap = tx.get(refSettingsRef)

                if (adSnap.exists() && txSnap.exists()) {
                    return@runTransaction adSnap.getLong("rewardBcp") ?: safeReward
                }
                if (adClaimSnap.exists() && !adSnap.exists()) {
                    throw IllegalStateException("Rewarded ad claim was already redeemed.")
                }

                if (cooldownSnap.exists() && cooldownConfig.watchAdCooldownEnabled) {
                    val existingUntil = cooldownSnap.getLong("cooldownUntilMillis") ?: 0L
                    if (existingUntil > nowServerMillis) {
                        val remSec = ((existingUntil - nowServerMillis) + 999L) / 1000L
                        throw IllegalStateException("Cooldown active. Wait ${AdCooldownPolicy.formatCooldownSeconds(remSec)}.")
                    }
                }

                val prevDate = cooldownSnap.getString("dateKey") ?: ""
                val prevDaily = if (prevDate == dateKey) (cooldownSnap.getLong("dailyCount") ?: todayCount.toLong()) else todayCount.toLong()
                val prevTotal = cooldownSnap.getLong("totalCount") ?: totalCount.toLong()
                val adNumber = prevDaily + 1L
                val tierRewardBcp = AdCooldownPolicy.rewardBcpForAdNumber(
                    adNumber = adNumber,
                    tiers = cooldownConfig.watchAdTiers,
                    fallbackRewardBcp = safeReward
                ).coerceIn(1L, 500L)
                val cooldownSec = AdCooldownPolicy.cooldownSecondsForAdNumber(
                    adNumber = adNumber,
                    featureCooldownEnabled = cooldownConfig.watchAdCooldownEnabled,
                    tiers = cooldownConfig.watchAdTiers
                )
                val cooldownUntil = if (cooldownSec > 0L) nowServerMillis + cooldownSec * 1000L else 0L

                if (!adClaimSnap.exists()) {
                    tx.set(
                        adClaimRef,
                        mapOf(
                            "userId" to uid,
                            "claimId" to safeKey,
                            "featureKey" to "watch_ad",
                            "rewardBcp" to tierRewardBcp,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (!adSnap.exists()) {
                    tx.set(
                        adRef,
                        mapOf(
                            "userId" to uid,
                            "dateKey" to dateKey,
                            "adNetwork" to adNetwork.name,
                            "featureKey" to featureKey,
                            "adUnitId" to adUnitId.take(128),
                            "rewardBcp" to tierRewardBcp,
                            "withdrawableEligible" to false,
                            "idempotencyKey" to safeKey,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    cooldownRef,
                    mapOf(
                        "userId" to uid,
                        "featureKey" to "watch_ad",
                        "dateKey" to dateKey,
                        "dailyCount" to adNumber,
                        "totalCount" to (prevTotal + 1L),
                        "lastAdNumber" to adNumber,
                        "cooldownSecondsApplied" to cooldownSec,
                        "cooldownUntilMillis" to cooldownUntil,
                        "lastAdWatchedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (!txSnap.exists()) {
                    applyWalletAndUserCreditInTx(
                        tx = tx,
                        userId = uid,
                        walletSnap = walletSnap,
                        userSnap = userSnap,
                        walletRef = walletRef,
                        userRef = userRef,
                        txRef = txRef,
                        amount = tierRewardBcp,
                        source = txSource,
                        requestedWithdrawable = false,
                        description = "Watch Ad Reward (+$tierRewardBcp BCP)",
                        safeKey = safeKey,
                        referenceId = adUnitId
                    )
                    queueUplineCommissionsInTx(tx, uid, userSnap, refSettingsSnap, tierRewardBcp, safeKey)
                }
                tierRewardBcp
            }.await().let { creditedAmount ->
                Result.success(
                    AdRewardRecord(
                        id = safeKey,
                        userId = uid,
                        dateKey = dateKey,
                        adNetwork = adNetwork.name,
                        adUnitId = adUnitId,
                        featureKey = featureKey,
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
    ): Result<SubmissionStatus> {
        TaskFilterLogic.canSubmitTask(task, existingSubmissions).onFailure { return Result.failure(it) }
        TaskFilterLogic.validateSubmissionInputs(task, answerText, proofUrl).onFailure { return Result.failure(it) }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))

        val mode = task.verificationModeEnum()
        val trimmedAnswer = answerText.trim().take(1000)
        val trimmedProof = proofUrl.trim().takeIf { it.isNotEmpty() }?.take(150_000)

        if (mode == TaskVerificationMode.AUTOMATIC) {
            val subId = WalletLedgerPolicy.sanitizeKey("auto_${uid}_${task.id}")
            val safeKey = WalletLedgerPolicy.sanitizeKey("task_auto_${uid}_${task.id}")
            val subRef = db.collection("task_submissions").document(subId)
            val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(safeKey))
            val walletRef = db.collection("wallets").document(uid)
            val userRef = db.collection("users").document(uid)
            val refSettingsRef = db.collection("app_settings").document("referral")
            return try {
                db.runTransaction { tx ->
                    val subSnap = tx.get(subRef)
                    val txSnap = tx.get(txRef)
                    val walletSnap = tx.get(walletRef)
                    val userSnap = tx.get(userRef)
                    val refSettingsSnap = tx.get(refSettingsRef)

                    if (subSnap.exists() || txSnap.exists()) {
                        throw IllegalStateException("Task reward already claimed.")
                    }

                    val subPayload = mapOf(
                        "userId" to uid,
                        "taskId" to task.id,
                        "taskTitle" to task.title.take(120),
                        "rewardBcp" to task.rewardBcp,
                        "withdrawableEligible" to task.withdrawableEligible,
                        "verificationMode" to TaskVerificationMode.AUTOMATIC.name,
                        "answerText" to trimmedAnswer,
                        "proofUrl" to trimmedProof,
                        "status" to SubmissionStatus.APPROVED.name,
                        "reviewNote" to "Auto-verified completion",
                        "reviewedBy" to "AUTOMATIC",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null } as Map<String, Any>
                    tx.set(subRef, subPayload)

                    applyWalletAndUserCreditInTx(
                        tx = tx,
                        userId = uid,
                        walletSnap = walletSnap,
                        userSnap = userSnap,
                        walletRef = walletRef,
                        userRef = userRef,
                        txRef = txRef,
                        amount = task.rewardBcp,
                        source = TransactionSource.TASK_REWARD,
                        requestedWithdrawable = task.withdrawableEligible,
                        description = "Task completed: ${task.title}",
                        safeKey = safeKey,
                        referenceId = subId
                    )
                    queueUplineCommissionsInTx(tx, uid, userSnap, refSettingsSnap, task.rewardBcp, safeKey)
                }.await()
                Result.success(SubmissionStatus.APPROVED)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, subRef.path)
                Result.failure(e)
            }
        }

        val subId = "sub_${uid}_${task.id}_${UUID.randomUUID().toString().take(6)}"
        val subRef = db.collection("task_submissions").document(subId)
        return try {
            val payload = mapOf(
                "userId" to uid,
                "taskId" to task.id,
                "taskTitle" to task.title.take(120),
                "rewardBcp" to task.rewardBcp,
                "withdrawableEligible" to task.withdrawableEligible,
                "verificationMode" to TaskVerificationMode.MANUAL.name,
                "answerText" to trimmedAnswer,
                "referenceNumber" to referenceNumber.trim().takeIf { it.isNotEmpty() }?.take(120),
                "proofUrl" to trimmedProof,
                "status" to SubmissionStatus.PENDING.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            subRef.set(payload).await()
            AnalyticsManager.logTaskEvent(
                eventName = AnalyticsManager.EVENT_TASK_SUBMITTED,
                verificationMode = TaskVerificationMode.MANUAL.name,
                result = SubmissionStatus.PENDING.name
            )
            Result.success(SubmissionStatus.PENDING)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, subRef.path)
            Result.failure(e)
        }
    }

    /**
     * Atomically and idempotently claims an Admin-APPROVED task submission AFTER
     * a verified rewarded video ad completes. If the ad fails or is skipped, callers
     * never invoke this method and the submission remains APPROVED for retry.
     */
    suspend fun claimApprovedTaskReward(
        userId: String,
        submission: TaskSubmission,
        verifiedAdClaimId: String,
        adNetwork: String
    ): Result<Long> {
        val cleanClaimId = verifiedAdClaimId.trim().take(100)
        if (cleanClaimId.isEmpty()) {
            return Result.failure(IllegalStateException("Rewarded ad must be completed before claiming."))
        }
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId || submission.userId != uid) {
            return Result.failure(IllegalStateException("Unauthorized task reward claim."))
        }
        if (submission.status != SubmissionStatus.APPROVED.name) {
            return Result.failure(IllegalStateException("Only approved tasks can be claimed."))
        }
        val rewardAmount = submission.rewardBcp.coerceAtLeast(0L)
        val safeKey = WalletLedgerPolicy.sanitizeKey("task_claim_${uid}_${submission.id}")
        val txDocId = WalletLedgerPolicy.txDocId(safeKey)
        val subRef = db.collection("task_submissions").document(submission.id)
        val txRef = db.collection("transactions").document(txDocId)
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)
        val refSettingsRef = db.collection("app_settings").document("referral")

        return try {
            db.runTransaction { tx ->
                // Execute ALL reads strictly before ANY writes
                val subSnap = tx.get(subRef)
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)
                val refSettingsSnap = tx.get(refSettingsRef)

                if (!subSnap.exists()) {
                    throw IllegalStateException("Task submission not found.")
                }
                if (subSnap.getString("userId") != uid) {
                    throw IllegalStateException("Unauthorized task reward claim.")
                }
                val currentStatus = subSnap.getString("status").orEmpty()
                if (currentStatus == SubmissionStatus.CLAIMED.name || txSnap.exists()) {
                    throw IllegalStateException("Task reward has already been claimed.")
                }
                if (currentStatus != SubmissionStatus.APPROVED.name) {
                    throw IllegalStateException("Task is not approved for reward claiming.")
                }

                val actualReward = (subSnap.getLong("rewardBcp") ?: rewardAmount).coerceAtLeast(0L)
                val actualWithdrawable = subSnap.getBoolean("withdrawableEligible") ?: submission.withdrawableEligible
                val actualTitle = subSnap.getString("taskTitle") ?: submission.taskTitle

                tx.update(
                    subRef,
                    mapOf(
                        "status" to SubmissionStatus.CLAIMED.name,
                        "claimTransactionId" to txDocId,
                        "claimAdNetwork" to adNetwork.trim().take(24),
                        "verifiedAdClaimId" to cleanClaimId,
                        "claimedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (actualReward > 0L) {
                    applyWalletAndUserCreditInTx(
                        tx = tx,
                        userId = uid,
                        walletSnap = walletSnap,
                        userSnap = userSnap,
                        walletRef = walletRef,
                        userRef = userRef,
                        txRef = txRef,
                        amount = actualReward,
                        source = TransactionSource.TASK_REWARD,
                        requestedWithdrawable = actualWithdrawable,
                        description = "Task reward claimed: $actualTitle",
                        safeKey = safeKey,
                        referenceId = submission.id
                    )
                    queueUplineCommissionsInTx(tx, uid, userSnap, refSettingsSnap, actualReward, safeKey)
                }

                val notifRef = db.collection("users").document(uid)
                    .collection("notifications")
                    .document("notif_task_claim_${submission.id}".take(120))
                tx.set(
                    notifRef,
                    mapOf(
                        "userId" to uid,
                        "title" to "Task Reward Claimed",
                        "body" to "Your approved task reward has been added to your wallet.",
                        "category" to "TASK_CLAIMED",
                        "deepLinkRoute" to "tasks",
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            AnalyticsManager.logTaskEvent(
                eventName = AnalyticsManager.EVENT_TASK_REWARD_CLAIMED,
                verificationMode = submission.verificationMode,
                result = "claimed"
            )
            Result.success(rewardAmount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AnalyticsManager.logTaskEvent(
                eventName = AnalyticsManager.EVENT_TASK_CLAIM_FAILED,
                verificationMode = submission.verificationMode,
                result = "failed",
                failureReason = e.message.orEmpty().take(80)
            )
            handleFirestoreError(e, OperationType.UPDATE, subRef.path)
            Result.failure(e)
        }
    }

    suspend fun claimMiniGameReward(
        userId: String,
        rule: MiniGameRule,
        sessionId: String,
        verifiedAdClaimId: String?
    ): Result<Long> {
        if (!rule.enabled) {
            return Result.failure(IllegalStateException("${rule.title} is currently disabled by Admin."))
        }
        AdGatePolicy.canCreditRewardedAction(
            requireRewardedAd = rule.rewardedAdEnabled,
            verifiedClaimId = verifiedAdClaimId
        ).onFailure { return Result.failure(it) }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User session mismatch."))

        val rewardBcp = rule.rewardBcp.coerceIn(0L, 1000L)
        if (rewardBcp <= 0L) return Result.success(0L)

        val safeKey = MiniGamePolicy.sessionIdempotencyKey(rule.gameKey, "${uid}_$sessionId")
        val safeClaimId = verifiedAdClaimId?.takeIf { it.isNotBlank() }?.let { WalletLedgerPolicy.sanitizeKey(it) }
        val adClaimRef = safeClaimId?.let { db.collection("users").document(uid).collection("ad_claims").document(it) }
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(safeKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)
        val refSettingsRef = db.collection("app_settings").document("referral")

        return try {
            db.runTransaction { tx ->
                val adClaimSnap = adClaimRef?.let { tx.get(it) }
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)
                val refSettingsSnap = tx.get(refSettingsRef)

                if (txSnap.exists()) {
                    throw IllegalStateException("Reward already claimed for this game session.")
                }
                if (adClaimSnap != null && adClaimSnap.exists()) {
                    throw IllegalStateException("Rewarded ad claim was already redeemed.")
                }

                if (adClaimRef != null && safeClaimId != null) {
                    tx.set(
                        adClaimRef,
                        mapOf(
                            "userId" to uid,
                            "claimId" to safeClaimId,
                            "featureKey" to "mini_game",
                            "rewardBcp" to rewardBcp,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                applyWalletAndUserCreditInTx(
                    tx = tx,
                    userId = uid,
                    walletSnap = walletSnap,
                    userSnap = userSnap,
                    walletRef = walletRef,
                    userRef = userRef,
                    txRef = txRef,
                    amount = rewardBcp,
                    source = TransactionSource.MINI_GAME_REWARD,
                    requestedWithdrawable = false,
                    description = "${rule.title} reward (+$rewardBcp BCP)",
                    safeKey = safeKey,
                    referenceId = sessionId.take(128)
                )
                queueUplineCommissionsInTx(tx, uid, userSnap, refSettingsSnap, rewardBcp, safeKey)
            }.await()
            Result.success(rewardBcp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, txRef.path)
            Result.failure(e)
        }
    }

    suspend fun claimQuizQuestionReward(
        userId: String,
        questionId: String,
        attemptId: String,
        isCorrect: Boolean,
        rule: MiniGameRule,
        verifiedAdClaimId: String?
    ): Result<Long> {
        if (!rule.enabled) {
            return Result.failure(IllegalStateException("Quiz is currently disabled by Admin."))
        }
        AdGatePolicy.canCreditRewardedAction(
            requireRewardedAd = rule.rewardedAdEnabled,
            verifiedClaimId = verifiedAdClaimId
        ).onFailure { return Result.failure(it) }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User session mismatch."))

        val rewardBcp = rule.rewardBcp.coerceIn(0L, 1000L)
        if (rewardBcp <= 0L) return Result.success(0L)

        val safeKey = QuizPolicy.attemptIdempotencyKey(questionId, "${uid}_$attemptId")
        val safeClaimId = verifiedAdClaimId?.takeIf { it.isNotBlank() }?.let { WalletLedgerPolicy.sanitizeKey(it) }
        val adClaimRef = safeClaimId?.let { db.collection("users").document(uid).collection("ad_claims").document(it) }
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(safeKey))
        val walletRef = db.collection("wallets").document(uid)
        val userRef = db.collection("users").document(uid)
        val refSettingsRef = db.collection("app_settings").document("referral")

        return try {
            db.runTransaction { tx ->
                val adClaimSnap = adClaimRef?.let { tx.get(it) }
                val txSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)
                val refSettingsSnap = tx.get(refSettingsRef)

                if (txSnap.exists()) {
                    throw IllegalStateException("Reward already claimed for this question.")
                }
                if (adClaimSnap != null && adClaimSnap.exists()) {
                    throw IllegalStateException("Rewarded ad claim was already redeemed.")
                }

                if (adClaimRef != null && safeClaimId != null) {
                    tx.set(
                        adClaimRef,
                        mapOf(
                            "userId" to uid,
                            "claimId" to safeClaimId,
                            "featureKey" to "quiz",
                            "rewardBcp" to rewardBcp,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val statusLabel = if (isCorrect) "Correct Answer" else "Participation Bonus"
                applyWalletAndUserCreditInTx(
                    tx = tx,
                    userId = uid,
                    walletSnap = walletSnap,
                    userSnap = userSnap,
                    walletRef = walletRef,
                    userRef = userRef,
                    txRef = txRef,
                    amount = rewardBcp,
                    source = TransactionSource.QUIZ_REWARD,
                    requestedWithdrawable = false,
                    description = "Quiz ($statusLabel): +$rewardBcp BCP",
                    safeKey = safeKey,
                    referenceId = questionId.take(128)
                )
                queueUplineCommissionsInTx(tx, uid, userSnap, refSettingsSnap, rewardBcp, safeKey)
            }.await()
            Result.success(rewardBcp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, txRef.path)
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
        return SpinWheelPolicy.defaultSegments()
    }

    fun parseEnabledSpinSegments(optionsJson: String?): List<SpinSegment> =
        parseSpinSegments(optionsJson)
            .filter { it.enabled && it.probabilityPercent > 0.0 }
            .ifEmpty { SpinWheelPolicy.defaultSegments() }

    companion object {
        fun defaultSpinSegments(): List<SpinSegment> = SpinWheelPolicy.defaultSegments()
    }
}
