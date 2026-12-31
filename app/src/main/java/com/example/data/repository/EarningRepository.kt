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
import com.example.data.model.LeaderboardType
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
import com.example.data.model.TaskCategoriesConfigPayload
import com.example.data.model.TaskSubmission
import com.example.data.model.TaskVerificationMode
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionStatus
import com.example.data.model.TransactionType
import com.example.data.remote.BackendClientProvider
import com.example.data.remote.ChampionClaimRequest
import com.example.data.remote.ChampionClaimResponse
import com.example.data.remote.ChampionsProgressResponse
import com.example.data.remote.ConvertBcpToDiamondRequest
import com.example.data.remote.ConvertBcpToDiamondResponse
import com.example.data.remote.CreateTaskWithDiamondPayload
import com.example.data.remote.CreateTaskWithDiamondRequest
import com.example.data.remote.CreateTaskWithDiamondResponse
import com.example.data.remote.IdempotentActionRequest
import com.example.data.remote.LeaderboardResponse
import com.example.data.remote.TaskClaimResponse
import com.example.data.remote.YouTubeViewTaskClaimRequest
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

    data class AdVerificationAvailability(
        val admob: Boolean = true,
        val unity: Boolean = false,
        val meta: Boolean = false
    )

    class AdRewardVerificationPendingException(
        val adNetwork: String,
        val pendingId: String,
        override val message: String
    ) : IllegalStateException(message)

    /**
     * Queries the Worker for live SSV capability status. Always fails closed (unity/meta = false)
     * when offline, unconfigured, or on any error.
     */
    suspend fun fetchAdVerificationStatus(): AdVerificationAvailability {
        val backendApi = BackendClientProvider.createOrNull(auth) ?: return AdVerificationAvailability()
        return try {
            val res = backendApi.getAdVerificationStatus()
            val body = res.body()
            if (res.isSuccessful && body != null && body.success) {
                AdVerificationAvailability(
                    admob = body.admob,
                    unity = body.unity,
                    meta = body.meta
                )
            } else {
                AdVerificationAvailability()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AdVerificationAvailability()
        }
    }

    suspend fun fetchUnityS2sVerified(): Boolean = fetchAdVerificationStatus().unity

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
                val all = snap.toObjects(Campaign::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                com.example.domain.CampaignVisibilityHelper.filterActive(all, System.currentTimeMillis())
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


    suspend fun claimDailyCheckin(
        userId: String,
        config: RewardConfig?,
        pastCheckins: List<DailyCheckinRecord>,
        verifiedAdClaimId: String? = null,
        serverClockOffsetMillis: Long = 0L,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB,
        onDiamondCredited: ((rewardDiamonds: Long, newDiamondBalance: Long) -> Unit)? = null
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
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )

        return try {
            val payload = if (!verifiedAdClaimId.isNullOrBlank()) {
                mapOf("adClaimId" to verifiedAdClaimId, "adNetwork" to adNetwork.name)
            } else {
                emptyMap()
            }
            val resp = backendApi.claimDailyCheckin(
                IdempotentActionRequest(idempotencyKey = safeKey, payload = payload)
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                onDiamondCredited?.invoke(
                    body.diamondReward.coerceAtLeast(0L),
                    body.newDiamondBalance.coerceAtLeast(0L)
                )
                Result.success(
                    DailyCheckinRecord(
                        id = dateKey,
                        userId = userId,
                        dateKey = dateKey,
                        streakDay = streakDay,
                        rewardBcp = body.rewardBcp
                    )
                )
            } else if (body?.pending == true || body?.code == "SSV_PENDING_OR_MISSING" || resp.code() == 202) {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: "Waiting for ${adNetwork.name} server verification before crediting BCP Points."
                Result.failure(
                    AdRewardVerificationPendingException(
                        adNetwork = adNetwork.name,
                        pendingId = body?.pendingId.orEmpty(),
                        message = msg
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
        serverClockOffsetMillis: Long = 0L,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB,
        onDiamondCredited: ((rewardDiamonds: Long, newDiamondBalance: Long) -> Unit)? = null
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
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )

        return try {
            val payload = buildMap {
                if (!verifiedAdClaimId.isNullOrBlank()) {
                    put("adClaimId", verifiedAdClaimId)
                    put("adNetwork", adNetwork.name)
                }
            }
            val resp = backendApi.playScratchCard(IdempotentActionRequest(idempotencyKey = idempotencyKey, payload = payload))
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                onDiamondCredited?.invoke(
                    body.diamondReward.coerceAtLeast(0L),
                    body.newDiamondBalance.coerceAtLeast(0L)
                )
                Result.success(
                    ScratchSession(
                        id = idempotencyKey,
                        userId = userId,
                        dateKey = dateKey,
                        rewardBcp = body.rewardBcp,
                        verifiedByBackend = true
                    )
                )
            } else if (body?.pending == true || body?.code == "SSV_PENDING_OR_MISSING" || resp.code() == 202) {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: "Waiting for ${adNetwork.name} server verification before crediting BCP Points."
                Result.failure(
                    AdRewardVerificationPendingException(
                        adNetwork = adNetwork.name,
                        pendingId = body?.pendingId.orEmpty(),
                        message = msg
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
        serverClockOffsetMillis: Long = 0L,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB,
        onDiamondCredited: ((rewardDiamonds: Long, newDiamondBalance: Long) -> Unit)? = null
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
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )

        return try {
            val payload = buildMap {
                if (!verifiedAdClaimId.isNullOrBlank()) {
                    put("adClaimId", verifiedAdClaimId)
                    put("adNetwork", adNetwork.name)
                }
            }
            val resp = backendApi.playSpinWheel(
                IdempotentActionRequest(idempotencyKey = idempotencyKey, payload = payload)
            )
            val b = resp.body()
            if (resp.isSuccessful && b?.success == true) {
                onDiamondCredited?.invoke(
                    b.diamondReward.coerceAtLeast(0L),
                    b.newDiamondBalance.coerceAtLeast(0L)
                )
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
            } else if (b?.pending == true || b?.code == "SSV_PENDING_OR_MISSING" || resp.code() == 202) {
                val msg = b?.message?.takeIf { it.isNotBlank() }
                    ?: "Waiting for ${adNetwork.name} server verification before crediting BCP Points."
                Result.failure(
                    AdRewardVerificationPendingException(
                        adNetwork = adNetwork.name,
                        pendingId = b?.pendingId.orEmpty(),
                        message = msg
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
        serverClockOffsetMillis: Long = 0L,
        onDiamondCredited: ((rewardDiamonds: Long, newDiamondBalance: Long) -> Unit)? = null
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
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )

        return try {
            val resp = backendApi.verifyAdMobReward(
                IdempotentActionRequest(
                    idempotencyKey = safeKey,
                    payload = mapOf(
                        "adUnitId" to adUnitId.take(128),
                        "adNetwork" to adNetwork.name,
                        "featureKey" to featureKey,
                        "adClaimId" to safeKey
                    )
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                onDiamondCredited?.invoke(
                    body.diamondReward.coerceAtLeast(0L),
                    body.newDiamondBalance.coerceAtLeast(0L)
                )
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
            } else if (body?.pending == true || body?.code == "SSV_PENDING_OR_MISSING" || resp.code() == 202) {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: "Waiting for ${adNetwork.name} server verification before crediting BCP Points."
                Result.failure(
                    AdRewardVerificationPendingException(
                        adNetwork = adNetwork.name,
                        pendingId = body?.pendingId.orEmpty(),
                        message = msg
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
            val safeKey = WalletLedgerPolicy.sanitizeKey("task_auto_${uid}_${task.id}")
            val backendApi = BackendClientProvider.createOrNull(auth)
                ?: return Result.failure(
                    IllegalStateException("Task verification backend is not configured. Please try again later.")
                )
            return try {
                val payload = buildMap {
                    put("taskId", task.id)
                    put("answerText", trimmedAnswer)
                    referenceNumber.trim().takeIf { it.isNotEmpty() }?.let { put("referenceNumber", it.take(120)) }
                    trimmedProof?.let { put("proofUrl", it) }
                }
                val resp = backendApi.submitAutoTask(
                    IdempotentActionRequest(idempotencyKey = safeKey, payload = payload)
                )
                val body = resp.body()
                if (resp.isSuccessful && body?.success == true) {
                    AnalyticsManager.logTaskEvent(
                        eventName = AnalyticsManager.EVENT_TASK_SUBMITTED,
                        verificationMode = TaskVerificationMode.AUTOMATIC.name,
                        result = SubmissionStatus.CLAIMED.name
                    )
                    Result.success(SubmissionStatus.CLAIMED)
                } else {
                    val msg = BackendClientProvider.parseErrorMessage(
                        resp,
                        body?.message ?: "Automatic task verification failed."
                    )
                    Result.failure(IllegalStateException(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Network error submitting task. Please retry.", e))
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
     * Claims an Admin-APPROVED task submission strictly through the trusted backend Worker
     * after Google AdMob Server-Side Verification (SSV) completes.
     *
     * Never falls back to direct Firestore wallet writes when the backend is unavailable,
     * and rejects unverified ad networks (Unity / Meta) for cash-convertible task claims.
     */
    suspend fun claimApprovedTaskReward(
        userId: String,
        submission: TaskSubmission,
        verifiedAdClaimId: String,
        adNetwork: String,
        allowUnityS2s: Boolean = false,
        onDiamondCredited: ((rewardDiamonds: Long, newDiamondBalance: Long) -> Unit)? = null
    ): Result<Long> {
        val cleanClaimId = verifiedAdClaimId.trim().take(120)
        if (cleanClaimId.isEmpty()) {
            return Result.failure(IllegalStateException("Rewarded ad must be completed and verified before claiming."))
        }
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId || submission.userId != uid) {
            return Result.failure(IllegalStateException("Unauthorized task reward claim."))
        }
        if (submission.status != SubmissionStatus.APPROVED.name) {
            return Result.failure(IllegalStateException("Only approved tasks can be claimed."))
        }
        val normalizedNetwork = adNetwork.trim().uppercase()
        val networkAllowed = normalizedNetwork == "ADMOB" || (normalizedNetwork == "UNITY" && allowUnityS2s)
        if (!networkAllowed) {
            return Result.failure(
                IllegalStateException(
                    "$normalizedNetwork does not have server-side verification enabled for task claims. Please use AdMob verified ads."
                )
            )
        }

        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )

        return try {
            val response = api.claimApprovedTaskReward(
                com.example.data.remote.TaskClaimRequest(
                    submissionId = submission.id,
                    adNetwork = normalizedNetwork,
                    verifiedAdClaimId = cleanClaimId
                )
            )
            val body = response.body()
            if (response.isSuccessful && body != null && body.success) {
                onDiamondCredited?.invoke(
                    body.diamondReward.coerceAtLeast(0L),
                    body.newDiamondBalance.coerceAtLeast(0L)
                )
                AnalyticsManager.logTaskEvent(
                    eventName = AnalyticsManager.EVENT_TASK_REWARD_CLAIMED,
                    verificationMode = submission.verificationMode,
                    result = if (body.alreadyClaimed) "already_claimed" else "claimed"
                )
                Result.success(body.rewardBcp)
            } else if (body?.pending == true || body?.code == "SSV_PENDING_OR_MISSING" || response.code() == 202) {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: "Waiting for $normalizedNetwork server verification before crediting BCP Points."
                AnalyticsManager.logTaskEvent(
                    eventName = AnalyticsManager.EVENT_TASK_CLAIM_FAILED,
                    verificationMode = submission.verificationMode,
                    result = "pending_verification",
                    failureReason = msg.take(80)
                )
                Result.failure(
                    AdRewardVerificationPendingException(
                        adNetwork = normalizedNetwork,
                        pendingId = body?.pendingId.orEmpty(),
                        message = msg
                    )
                )
            } else {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: BackendClientProvider.parseErrorMessage(
                        response,
                        "Reward verification failed (${response.code()}). Your approved task remains ready to retry."
                    )
                AnalyticsManager.logTaskEvent(
                    eventName = AnalyticsManager.EVENT_TASK_CLAIM_FAILED,
                    verificationMode = submission.verificationMode,
                    result = "rejected",
                    failureReason = msg.take(80)
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AnalyticsManager.logTaskEvent(
                eventName = AnalyticsManager.EVENT_TASK_CLAIM_FAILED,
                verificationMode = submission.verificationMode,
                result = "failed",
                failureReason = e.message.orEmpty().take(80)
            )
            Result.failure(IllegalStateException(e.localizedMessage ?: "Unable to verify task reward. Please retry."))
        }
    }

    suspend fun claimMiniGameReward(
        userId: String,
        rule: MiniGameRule,
        sessionId: String,
        verifiedAdClaimId: String?,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB,
        onDiamondCredited: ((rewardDiamonds: Long, newDiamondBalance: Long) -> Unit)? = null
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

        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )
        val safeKey = MiniGamePolicy.sessionIdempotencyKey(rule.gameKey, "${uid}_$sessionId")

        return try {
            val payload = buildMap {
                put("gameKey", rule.gameKey)
                put("sessionId", sessionId)
                if (!verifiedAdClaimId.isNullOrBlank()) {
                    put("adClaimId", verifiedAdClaimId)
                    put("adNetwork", adNetwork.name)
                }
            }
            val resp = backendApi.claimMiniGameReward(
                IdempotentActionRequest(idempotencyKey = safeKey, payload = payload)
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                onDiamondCredited?.invoke(
                    body.diamondReward.coerceAtLeast(0L),
                    body.newDiamondBalance.coerceAtLeast(0L)
                )
                Result.success(body.rewardBcp.coerceAtLeast(0L))
            } else if (body?.pending == true || body?.code == "SSV_PENDING_OR_MISSING" || resp.code() == 202) {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: "Waiting for ${adNetwork.name} server verification before crediting BCP Points."
                Result.failure(
                    AdRewardVerificationPendingException(
                        adNetwork = adNetwork.name,
                        pendingId = body?.pendingId.orEmpty(),
                        message = msg
                    )
                )
            } else {
                val msg = extractServerErrorMessage(resp.errorBody()?.string(), body?.message ?: "Mini-game reward rejected by server.")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error contacting reward server. Please try again.", e))
        }
    }

    suspend fun claimQuizQuestionReward(
        userId: String,
        questionId: String,
        attemptId: String,
        isCorrect: Boolean,
        rule: MiniGameRule,
        verifiedAdClaimId: String?,
        selectedOptionIndex: Int? = null,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB,
        onDiamondCredited: ((rewardDiamonds: Long, newDiamondBalance: Long) -> Unit)? = null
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

        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )
        val safeKey = QuizPolicy.attemptIdempotencyKey(questionId, "${uid}_$attemptId")

        return try {
            val payload = buildMap {
                put("questionId", questionId)
                put("attemptId", attemptId)
                put("isCorrect", isCorrect.toString())
                if (selectedOptionIndex != null) put("selectedOptionIndex", selectedOptionIndex.toString())
                if (!verifiedAdClaimId.isNullOrBlank()) {
                    put("adClaimId", verifiedAdClaimId)
                    put("adNetwork", adNetwork.name)
                }
            }
            val resp = backendApi.claimQuizQuestionReward(
                IdempotentActionRequest(idempotencyKey = safeKey, payload = payload)
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                val creditedBcp = body.rewardBcp.coerceAtLeast(0L)
                if (creditedBcp <= 0L) {
                    val msg = body.message.takeIf { it.isNotBlank() }
                        ?: "Quiz reward returned 0 BCP. No points were credited — please retry or contact support."
                    return Result.failure(IllegalStateException(msg))
                }
                onDiamondCredited?.invoke(
                    body.diamondReward.coerceAtLeast(0L),
                    body.newDiamondBalance.coerceAtLeast(0L)
                )
                Result.success(creditedBcp)
            } else if (body?.pending == true || body?.code == "SSV_PENDING_OR_MISSING" || resp.code() == 202) {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: "Waiting for ${adNetwork.name} server verification before crediting BCP Points."
                Result.failure(
                    AdRewardVerificationPendingException(
                        adNetwork = adNetwork.name,
                        pendingId = body?.pendingId.orEmpty(),
                        message = msg
                    )
                )
            } else {
                val msg = extractServerErrorMessage(resp.errorBody()?.string(), body?.message ?: "Quiz reward rejected by server.")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error contacting reward server. Please try again.", e))
        }
    }

    suspend fun createTaskWithDiamond(
        idempotencyKey: String,
        title: String,
        description: String,
        instructions: String,
        category: String,
        requiredParticipants: Long = 1L,
        diamondCostPerParticipant: Long = 0L,
        externalUrl: String,
        isYoutubeTask: Boolean = false,
        requiresScreenshot: Boolean,
        requiresText: Boolean,
        requiresReference: Boolean,
        requiresUrl: Boolean
    ): Result<CreateTaskWithDiamondResponse> {
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Task creation server is not configured. Please try again later.")
            )
        return try {
            val resp = backendApi.createTaskWithDiamond(
                CreateTaskWithDiamondRequest(
                    idempotencyKey = idempotencyKey,
                    payload = CreateTaskWithDiamondPayload(
                        title = title.trim(),
                        description = description.trim(),
                        instructions = instructions.trim(),
                        category = category.trim().ifBlank { "Education" },
                        requiredParticipants = requiredParticipants.coerceIn(1L, 1000L),
                        diamondCostPerParticipant = diamondCostPerParticipant.coerceIn(0L, 10_000L),
                        externalUrl = externalUrl.trim(),
                        isYoutubeTask = isYoutubeTask,
                        requiresScreenshot = requiresScreenshot,
                        requiresText = requiresText,
                        requiresReference = requiresReference,
                        requiresUrl = requiresUrl
                    )
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body)
            } else {
                val fallback = body?.message?.takeIf { it.isNotBlank() } ?: "Could not create task with Diamonds."
                val msg = extractServerErrorMessage(resp.errorBody()?.string(), fallback)
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error while creating task. Please try again.", e))
        }
    }

    suspend fun convertBcpToDiamond(
        amountBcp: Long,
        idempotencyKey: String
    ): Result<ConvertBcpToDiamondResponse> {
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Conversion server is not configured."))
        return try {
            val resp = backendApi.convertBcpToDiamond(
                ConvertBcpToDiamondRequest(amountBcp = amountBcp, idempotencyKey = idempotencyKey)
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body)
            } else {
                val fallback = body?.message?.takeIf { it.isNotBlank() } ?: "Conversion failed."
                val msg = extractServerErrorMessage(resp.errorBody()?.string(), fallback)
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error during conversion.", e))
        }
    }

    suspend fun fetchChampionsProgress(): Result<ChampionsProgressResponse> {
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Champions service is not configured."))
        return try {
            val resp = backendApi.getChampionsProgress()
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body)
            } else {
                val msg = extractServerErrorMessage(resp.errorBody()?.string(), "Unable to load Champions.")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error loading Champions.", e))
        }
    }

    suspend fun claimChampionBonus(championId: String): Result<ChampionClaimResponse> {
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Champions service is not configured."))
        return try {
            val resp = backendApi.claimChampionBonus(ChampionClaimRequest(championId = championId))
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body)
            } else {
                val fallback = body?.message?.takeIf { it.isNotBlank() } ?: "Could not claim Champion bonus."
                val msg = extractServerErrorMessage(resp.errorBody()?.string(), fallback)
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error claiming Champion bonus.", e))
        }
    }

    fun observeTaskCategoriesConfig(): Flow<TaskCategoriesConfigPayload> =
        db.collection("app_settings").document("task_categories").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try {
                    json.decodeFromString<TaskCategoriesConfigPayload>(setting.payloadJson).normalized()
                } catch (_: Exception) {
                    TaskCategoriesConfigPayload().normalized()
                }
            } else TaskCategoriesConfigPayload().normalized()
        }

    suspend fun claimYouTubeViewsTaskReward(
        taskId: String,
        watchedSeconds: Int,
        adNetwork: AdNetworkType,
        verifiedAdClaimId: String,
        ssvTransactionId: String = ""
    ): Result<TaskClaimResponse> {
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Reward verification backend is not configured."))
        return try {
            val resp = backendApi.claimYouTubeViewsTaskReward(
                YouTubeViewTaskClaimRequest(
                    taskId = taskId,
                    watchedSeconds = watchedSeconds,
                    adNetwork = adNetwork.name,
                    verifiedAdClaimId = verifiedAdClaimId,
                    ssvTransactionId = ssvTransactionId
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                if (!body.alreadyClaimed && body.rewardBcp <= 0L) {
                    val msg = body.message.takeIf { it.isNotBlank() }
                        ?: "YouTube Views reward returned 0 BCP. Please retry or contact support."
                    return Result.failure(IllegalStateException(msg))
                }
                Result.success(body)
            } else if (body?.pending == true || body?.code == "SSV_PENDING_OR_MISSING" || resp.code() == 202) {
                Result.failure(
                    AdRewardVerificationPendingException(
                        adNetwork = adNetwork.name,
                        pendingId = body?.pendingId.orEmpty(),
                        message = body?.message?.takeIf { it.isNotBlank() }
                            ?: "Waiting for ${adNetwork.name} server verification."
                    )
                )
            } else {
                val msg = extractServerErrorMessage(resp.errorBody()?.string(), body?.message ?: "YouTube Views reward claim failed.")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error claiming YouTube Views reward.", e))
        }
    }

    suspend fun fetchLeaderboard(
        type: LeaderboardType,
        page: Int = 1,
        limit: Int = 20
    ): Result<LeaderboardResponse> {
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Leaderboard service is not configured."))
        return try {
            val resp = backendApi.getLeaderboards(
                type = type.apiKey,
                page = page.coerceAtLeast(1),
                limit = limit.coerceIn(1, 50)
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body)
            } else {
                val msg = extractServerErrorMessage(resp.errorBody()?.string(), body?.message ?: "Unable to load leaderboard.")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error loading leaderboard.", e))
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

    suspend fun startYouTubeWatchSession(taskId: String): Result<com.example.data.remote.YouTubeWatchStartResponse> {
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Reward verification server is not configured."))
        return try {
            val resp = backendApi.startYouTubeWatchSession(
                com.example.data.remote.YouTubeWatchStartRequest(taskId = taskId)
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body)
            } else {
                val msg = extractServerErrorMessage(
                    resp.errorBody()?.string(),
                    body?.message ?: "Could not start video watch session."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error starting video watch session.", e))
        }
    }

    suspend fun heartbeatYouTubeWatchSession(
        sessionId: String,
        isPlaying: Boolean,
        playerTimeSeconds: Double? = null
    ): Result<com.example.data.remote.YouTubeWatchHeartbeatResponse> {
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Reward verification server is not configured."))
        return try {
            val resp = backendApi.heartbeatYouTubeWatchSession(
                com.example.data.remote.YouTubeWatchHeartbeatRequest(
                    sessionId = sessionId,
                    isPlaying = isPlaying,
                    playerTimeSeconds = playerTimeSeconds
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body)
            } else {
                val msg = extractServerErrorMessage(
                    resp.errorBody()?.string(),
                    body?.message ?: "Watch session heartbeat rejected."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error updating watch progress.", e))
        }
    }

    suspend fun completeYouTubeWatchSession(sessionId: String): Result<TaskClaimResponse> {
        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Reward verification server is not configured."))
        return try {
            val resp = backendApi.completeYouTubeWatchSession(
                com.example.data.remote.YouTubeWatchSessionRequest(sessionId = sessionId)
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body)
            } else {
                val msg = extractServerErrorMessage(
                    resp.errorBody()?.string(),
                    body?.message ?: "Could not complete YouTube watch reward."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error completing watch reward.", e))
        }
    }

    suspend fun cancelYouTubeWatchSession(sessionId: String) {
        if (sessionId.isBlank()) return
        val backendApi = BackendClientProvider.createOrNull(auth) ?: return
        runCatching {
            backendApi.cancelYouTubeWatchSession(
                com.example.data.remote.YouTubeWatchSessionRequest(sessionId = sessionId)
            )
        }
    }

    companion object {
        fun defaultSpinSegments(): List<SpinSegment> = SpinWheelPolicy.defaultSegments()
    }
}
