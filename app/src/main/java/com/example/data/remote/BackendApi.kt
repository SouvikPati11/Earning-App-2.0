package com.example.data.remote

import com.example.BuildConfig
import com.google.android.gms.tasks.Tasks
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.tasks.await
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class IdempotentActionRequest(
    val idempotencyKey: String,
    val payload: Map<String, String> = emptyMap()
)

@JsonClass(generateAdapter = true)
data class TrustedRewardResponse(
    val success: Boolean,
    val rewardBcp: Long = 0L,
    val label: String = "",
    val segmentIndex: Int = -1,
    val probabilityPercent: Double = 0.0,
    val newBalance: Long = 0L,
    val cooldownUntilMillis: Long = 0L,
    val serverTimeMillis: Long = 0L,
    val pending: Boolean = false,
    val status: String = "",
    val code: String = "",
    val pendingId: String = "",
    val adNetwork: String = "",
    val message: String = "",
    val diamondReward: Long = 0L,
    val newDiamondBalance: Long = 0L
)

@JsonClass(generateAdapter = true)
data class ServerTimeResponse(
    val serverTimeMillis: Long = 0L,
    val dateKey: String = ""
)

@JsonClass(generateAdapter = true)
data class AdVerificationStatusResponse(
    val success: Boolean = false,
    val admob: Boolean = true,
    val unity: Boolean = false,
    val meta: Boolean = false
)

@JsonClass(generateAdapter = true)
data class TaskClaimRequest(
    val submissionId: String,
    val adNetwork: String,
    val verifiedAdClaimId: String,
    val ssvTransactionId: String = ""
)

@JsonClass(generateAdapter = true)
data class TaskClaimResponse(
    val success: Boolean,
    val alreadyClaimed: Boolean = false,
    val rewardBcp: Long = 0L,
    val newBalance: Long = 0L,
    val claimTransactionId: String = "",
    val verifiedSsvTransactionId: String = "",
    val pending: Boolean = false,
    val status: String = "",
    val pendingId: String = "",
    val adNetwork: String = "",
    val code: String = "",
    val message: String = "",
    val diamondReward: Long = 0L,
    val newDiamondBalance: Long = 0L
)

@JsonClass(generateAdapter = true)
data class CreateTaskWithDiamondPayload(
    val title: String,
    val description: String,
    val instructions: String,
    val category: String = "Education",
    val requiredParticipants: Long = 1L,
    val diamondCostPerParticipant: Long = 0L,
    val externalUrl: String = "",
    val isYoutubeTask: Boolean = false,
    val requiresScreenshot: Boolean = false,
    val requiresText: Boolean = true,
    val requiresReference: Boolean = false,
    val requiresUrl: Boolean = false
)

@JsonClass(generateAdapter = true)
data class CreateTaskWithDiamondRequest(
    val idempotencyKey: String,
    val payload: CreateTaskWithDiamondPayload
)

@JsonClass(generateAdapter = true)
data class CreateTaskWithDiamondResponse(
    val success: Boolean = false,
    val alreadyProcessed: Boolean = false,
    val refunded: Boolean = false,
    val taskId: String = "",
    val diamondFeePaid: Long = 0L,
    val diamondBudgetLocked: Long = 0L,
    val moderationStatus: String = "",
    val newDiamondBalance: Long = 0L,
    val serverTimeMillis: Long = 0L,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class ConvertBcpToDiamondRequest(
    val amountBcp: Long,
    val idempotencyKey: String,
    val direction: String = "BCP_TO_DIAMOND"
)

@JsonClass(generateAdapter = true)
data class ConvertBcpToDiamondResponse(
    val success: Boolean = false,
    val alreadyProcessed: Boolean = false,
    val amountBcpDebited: Long = 0L,
    val diamondsCredited: Long = 0L,
    val rate: Double = 0.0,
    val newBcpBalance: Long = 0L,
    val newDiamondBalance: Long = 0L,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class ModerateTaskRequest(
    val taskId: String,
    val action: String, // APPROVE or REJECT
    val rejectionReason: String = ""
)

@JsonClass(generateAdapter = true)
data class CloseTaskRequest(
    val taskId: String,
    val reason: String = ""
)

@JsonClass(generateAdapter = true)
data class AdminTaskActionResponse(
    val success: Boolean = false,
    val taskId: String = "",
    val action: String = "",
    val refundedDiamonds: Long = 0L,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class AdminReviewSubmissionRequest(
    val submissionId: String,
    val approve: Boolean,
    val reviewNote: String = ""
)

@JsonClass(generateAdapter = true)
data class AdminReviewSubmissionResponse(
    val success: Boolean = false,
    val alreadyCredited: Boolean = false,
    val submissionId: String = "",
    val status: String = "",
    val rewardBcp: Long = 0L,
    val newBalance: Long = 0L,
    val claimTransactionId: String = "",
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class YouTubeViewTaskClaimRequest(
    val taskId: String,
    val watchedSeconds: Int,
    val adNetwork: String,
    val verifiedAdClaimId: String,
    val ssvTransactionId: String = ""
)

@JsonClass(generateAdapter = true)
data class LeaderboardEntryDto(
    val rank: Int = 0,
    val userId: String = "",
    val displayName: String = "BCP Player",
    val photoUrl: String = "",
    val score: Long = 0L,
    val metricLabel: String = ""
)

@JsonClass(generateAdapter = true)
data class LeaderboardResponse(
    val success: Boolean = false,
    val type: String = "HIGH_BCP",
    val utcDateKey: String = "",
    val serverTimeMillis: Long = 0L,
    val entries: List<LeaderboardEntryDto> = emptyList(),
    val currentUserEntry: LeaderboardEntryDto? = null,
    val totalCount: Int = 0,
    val page: Int = 1,
    val limit: Int = 20,
    val hasMore: Boolean = false,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class AdminUserEarningDto(
    val userId: String = "",
    val displayName: String = "Unnamed",
    val email: String = "",
    val accountStatus: String = "ACTIVE",
    val eligibleBcpEarned: Long = 0L,
    val txCount: Int = 0,
    val walletBalance: Long = 0L
)

@JsonClass(generateAdapter = true)
data class AdminUserEarningsResponse(
    val success: Boolean = false,
    val sort: String = "HIGHEST_ELIGIBLE_BCP",
    val serverTimeMillis: Long = 0L,
    val entries: List<AdminUserEarningDto> = emptyList(),
    val totalCount: Int = 0,
    val page: Int = 1,
    val limit: Int = 20,
    val hasMore: Boolean = false,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class YouTubeWatchStartRequest(
    val taskId: String
)

@JsonClass(generateAdapter = true)
data class YouTubeWatchStartResponse(
    val success: Boolean = false,
    val alreadyClaimed: Boolean = false,
    val sessionId: String = "",
    val taskId: String = "",
    val requiredSeconds: Int = 60,
    val accumulatedPlayedSeconds: Int = 0,
    val remainingSeconds: Int = 60,
    val rewardBcp: Long = 0L,
    val newBalance: Long = 0L,
    val expiresAtMs: Long = 0L,
    val serverTimeMillis: Long = 0L,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class YouTubeWatchHeartbeatRequest(
    val sessionId: String,
    val isPlaying: Boolean,
    val playerTimeSeconds: Double? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeWatchHeartbeatResponse(
    val success: Boolean = false,
    val sessionId: String = "",
    val status: String = "",
    val requiredSeconds: Int = 60,
    val accumulatedPlayedSeconds: Int = 0,
    val remainingSeconds: Int = 60,
    val readyToComplete: Boolean = false,
    val serverTimeMillis: Long = 0L,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class YouTubeWatchSessionRequest(
    val sessionId: String
)

@JsonClass(generateAdapter = true)
data class ChampionProgressDto(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val requiredTaskBcp: Long = 0L,
    val requiredDiamonds: Long = 0L,
    val bonusBcp: Long = 0L,
    val startAtMillis: Long = 0L,
    val endAtMillis: Long = 0L,
    val active: Boolean = false,
    val claimFrequency: String = "ONCE",
    val eligibilityRuleNote: String = "",
    val periodKey: String = "once",
    val alreadyClaimed: Boolean = false,
    val eligible: Boolean = false,
    val reasons: List<String> = emptyList(),
    val eligibleTaskBcpEarned: Long = 0L,
    val heldDiamonds: Long = 0L
)

@JsonClass(generateAdapter = true)
data class ChampionsProgressResponse(
    val success: Boolean = false,
    val serverTimeMillis: Long = 0L,
    val eligibleTaskBcpEarned: Long = 0L,
    val heldDiamonds: Long = 0L,
    val champions: List<ChampionProgressDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ChampionClaimRequest(
    val championId: String
)

@JsonClass(generateAdapter = true)
data class ChampionClaimResponse(
    val success: Boolean = false,
    val championId: String = "",
    val bonusBcp: Long = 0L,
    val diamondsSpent: Long = 0L,
    val newBcpBalance: Long = 0L,
    val newDiamondBalance: Long = 0L,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class SaveChampionRequest(
    val id: String = "",
    val name: String,
    val description: String = "",
    val imageUrl: String = "",
    val requiredTaskBcp: Long = 0L,
    val requiredDiamonds: Long = 0L,
    val bonusBcp: Long,
    val startAtMillis: Long = 0L,
    val endAtMillis: Long = 0L,
    val active: Boolean = true,
    val claimFrequency: String = "ONCE",
    val eligibilityRuleNote: String = ""
)

@JsonClass(generateAdapter = true)
data class ToggleChampionRequest(
    val id: String,
    val active: Boolean
)

@JsonClass(generateAdapter = true)
data class DeleteChampionRequest(
    val id: String
)

@JsonClass(generateAdapter = true)
data class FixedWithdrawalAmountDto(
    val id: String = "",
    val amountBcp: Long = 0L,
    val enabled: Boolean = true,
    val label: String = ""
)

@JsonClass(generateAdapter = true)
data class WithdrawalEligibilityRulesDto(
    val enabled: Boolean = false,
    val requiredTaskBcp: Long = 0L,
    val requiredDiamondsEarned: Long = 0L,
    val periodMode: String = "DAILY",
    val manualAdminApprovalRequired: Boolean = true,
    val allowLegacyBalanceOnly: Boolean = true
)

@JsonClass(generateAdapter = true)
data class WithdrawalEligibilityResponse(
    val success: Boolean = false,
    val utcDateKey: String = "",
    val serverTimeMillis: Long = 0L,
    val systemStatus: String = "ACTIVE",
    val requireFixedAmountSelection: Boolean = true,
    val fixedWithdrawalAmounts: List<FixedWithdrawalAmountDto> = emptyList(),
    val enabledFixedAmounts: List<FixedWithdrawalAmountDto> = emptyList(),
    val withdrawalsAvailable: Boolean = true,
    val withdrawableBcpBalance: Long = 0L,
    val eligibleBcpBalance: Long = 0L,
    val nonCashableBcpBalance: Long = 0L,
    val pendingReservedBcp: Long = 0L,
    val dailyTotalWithdrawalBudgetBcp: Long = 0L,
    val platformUsedBudgetBcp: Long = 0L,
    val platformRemainingBudgetBcp: Long = -1L,
    val userDailyLimitCount: Int = 1,
    val userDailyUsedCount: Int = 0,
    val userDailyRemainingCount: Int = -1,
    val eligibilityRules: WithdrawalEligibilityRulesDto? = null,
    val taskBcpEarnedInPeriod: Long = 0L,
    val diamondsEarnedInPeriod: Long = 0L,
    val remainingTaskBcpRequired: Long = 0L,
    val remainingDiamondsRequired: Long = 0L,
    val eligible: Boolean = true,
    val lockReasons: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AdminAuditLogRequest(
    val action: String,
    val targetType: String,
    val targetId: String = "",
    val reason: String = ""
)

@JsonClass(generateAdapter = true)
data class PendingRewardStatusRequest(
    val pendingId: String = "",
    val claimId: String = ""
)

@JsonClass(generateAdapter = true)
data class PendingRewardStatusResponse(
    val success: Boolean = false,
    val pendingId: String = "",
    val status: String = "",
    val adNetwork: String = "",
    val featureKey: String = "",
    val rewardBcp: Long = 0L,
    val creditedTransactionId: String = "",
    val expiresAt: String = "",
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class TrustedWithdrawalRequest(
    val method: String,
    val amountBcp: Long,
    val paymentDetails: String,
    val idempotencyKey: String
)

@JsonClass(generateAdapter = true)
data class CancelWithdrawalRequest(
    val withdrawalId: String
)

@JsonClass(generateAdapter = true)
data class TrustedWithdrawalResponse(
    val success: Boolean,
    val withdrawalId: String = "",
    val method: String = "",
    val amountBcp: Long = 0L,
    val feeBcp: Long = 0L,
    val netBcp: Long = 0L,
    val exchangeRateAtRequest: Double = 0.0,
    val currencyCode: String = "",
    val estimatedPayoutAmount: Double = 0.0,
    val amountFromEligible: Long = 0L,
    val amountFromNonCashable: Long = 0L,
    val eligibleBalanceBefore: Long = 0L,
    val nonCashableBalanceBefore: Long = 0L,
    val newBalance: Long = 0L,
    val status: String = "",
    val idempotencyKey: String = "",
    val utcDateKey: String = "",
    val quotaRestored: Boolean = false,
    val serverTimeMillis: Long = 0L,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class WithdrawalQuotaResponse(
    val success: Boolean,
    val utcDateKey: String = "",
    val serverTimeMillis: Long = 0L,
    val dailyEligibilityEnabled: Boolean = true,
    val globalLimitCount: Int = 1,
    val globalUsedCount: Int = 0,
    val globalRemainingCount: Int = -1,
    val globalLimitBcp: Long = 0L,
    val globalUsedBcp: Long = 0L,
    val methodCounts: Map<String, Int> = emptyMap(),
    val methodBcp: Map<String, Long> = emptyMap(),
    val countingPolicy: String = ""
)

@JsonClass(generateAdapter = true)
data class TrustedNotificationRequest(
    val targetUserId: String,
    val title: String,
    val body: String,
    val category: String,
    val deepLinkRoute: String = "",
    val eventId: String = ""
)

@JsonClass(generateAdapter = true)
data class CreateLudoRoomRequest(
    val displayName: String,
    val mode: String,
    val visibility: String,
    val freePlay: Boolean,
    val contestId: String = "",
    val idempotencyKey: String = ""
)

@JsonClass(generateAdapter = true)
data class JoinLudoRoomRequest(
    val roomId: String,
    val displayName: String
)

@JsonClass(generateAdapter = true)
data class CancelLudoRoomRequest(
    val roomId: String
)

@JsonClass(generateAdapter = true)
data class LudoRoomActionResponse(
    val success: Boolean,
    val roomId: String = "",
    val roomCode: String = "",
    val status: String = "",
    val newBalance: Long = 0L,
    val entryFeeBcp: Long = 0L,
    val rewardBcp: Long = 0L,
    val refundedCount: Int = 0,
    val serverTimeMillis: Long = 0L,
    val message: String = ""
)

interface CloudflareBackendApi {
    @GET("api/time")
    suspend fun getServerTime(): Response<ServerTimeResponse>

    @GET("api/ads/verification-status")
    suspend fun getAdVerificationStatus(): Response<AdVerificationStatusResponse>

    @POST("api/rewards/checkin")
    suspend fun claimDailyCheckin(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/rewards/scratch")
    suspend fun playScratchCard(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/rewards/spin")
    suspend fun playSpinWheel(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/rewards/admob")
    suspend fun verifyAdMobReward(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/rewards/winner-ad-bonus")
    suspend fun claimWinnerAdBonus(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/rewards/minigame")
    suspend fun claimMiniGameReward(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/rewards/quiz")
    suspend fun claimQuizQuestionReward(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/tasks/submit-auto")
    suspend fun submitAutoTask(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/tasks/claim")
    suspend fun claimApprovedTaskReward(@Body body: TaskClaimRequest): Response<TaskClaimResponse>

    @POST("api/tasks/youtube-view-claim")
    suspend fun claimYouTubeViewsTaskReward(@Body body: YouTubeViewTaskClaimRequest): Response<TaskClaimResponse>

    @POST("api/tasks/youtube-watch/start")
    suspend fun startYouTubeWatchSession(@Body body: YouTubeWatchStartRequest): Response<YouTubeWatchStartResponse>

    @POST("api/tasks/youtube-watch/heartbeat")
    suspend fun heartbeatYouTubeWatchSession(@Body body: YouTubeWatchHeartbeatRequest): Response<YouTubeWatchHeartbeatResponse>

    @POST("api/tasks/youtube-watch/complete")
    suspend fun completeYouTubeWatchSession(@Body body: YouTubeWatchSessionRequest): Response<TaskClaimResponse>

    @POST("api/tasks/youtube-watch/cancel")
    suspend fun cancelYouTubeWatchSession(@Body body: YouTubeWatchSessionRequest): Response<AdminTaskActionResponse>

    @POST("api/tasks/create-with-diamond")
    suspend fun createTaskWithDiamond(@Body body: CreateTaskWithDiamondRequest): Response<CreateTaskWithDiamondResponse>

    @GET("api/leaderboards")
    suspend fun getLeaderboards(
        @Query("type") type: String,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 20
    ): Response<LeaderboardResponse>

    @POST("api/currency/convert-bcp-to-diamond")
    suspend fun convertBcpToDiamond(@Body body: ConvertBcpToDiamondRequest): Response<ConvertBcpToDiamondResponse>

    @GET("api/champions/progress")
    suspend fun getChampionsProgress(): Response<ChampionsProgressResponse>

    @POST("api/champions/claim")
    suspend fun claimChampionBonus(@Body body: ChampionClaimRequest): Response<ChampionClaimResponse>

    @POST("api/admin/tasks/moderate")
    suspend fun moderateTask(@Body body: ModerateTaskRequest): Response<AdminTaskActionResponse>

    @POST("api/admin/tasks/review-submission")
    suspend fun reviewTaskSubmission(@Body body: AdminReviewSubmissionRequest): Response<AdminReviewSubmissionResponse>

    @POST("api/admin/tasks/close")
    suspend fun closeTask(@Body body: CloseTaskRequest): Response<AdminTaskActionResponse>

    @POST("api/admin/champions/save")
    suspend fun saveChampion(@Body body: SaveChampionRequest): Response<AdminTaskActionResponse>

    @POST("api/admin/champions/toggle")
    suspend fun toggleChampion(@Body body: ToggleChampionRequest): Response<AdminTaskActionResponse>

    @POST("api/admin/champions/delete")
    suspend fun deleteChampion(@Body body: DeleteChampionRequest): Response<AdminTaskActionResponse>

    @GET("api/withdrawals/eligibility")
    suspend fun getWithdrawalEligibility(): Response<WithdrawalEligibilityResponse>

    @GET("api/admin/users/earnings")
    suspend fun getAdminUserEarnings(
        @Query("sort") sort: String = "HIGHEST_ELIGIBLE_BCP",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 20,
        @Query("search") search: String = ""
    ): Response<AdminUserEarningsResponse>

    @POST("api/admin/audit-log")
    suspend fun writeAdminAuditLog(@Body body: AdminAuditLogRequest): Response<AdminTaskActionResponse>

    @POST("api/ludo/local-win")
    suspend fun claimLocalBotWin(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/ludo/contest-entry")
    suspend fun settleContestEntryFee(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/ludo/create-room")
    suspend fun createLudoRoom(@Body body: CreateLudoRoomRequest): Response<LudoRoomActionResponse>

    @POST("api/ludo/join-room")
    suspend fun joinLudoRoom(@Body body: JoinLudoRoomRequest): Response<LudoRoomActionResponse>

    @POST("api/ludo/cancel-room")
    suspend fun cancelLudoRoom(@Body body: CancelLudoRoomRequest): Response<LudoRoomActionResponse>

    @POST("api/ludo/online-win")
    suspend fun claimOnlineLudoWin(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/referrals/apply")
    suspend fun applyReferralCode(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/referrals/claim")
    suspend fun claimMultiLevelReferral(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/withdrawals/request")
    suspend fun requestWithdrawal(@Body body: TrustedWithdrawalRequest): Response<TrustedWithdrawalResponse>

    @POST("api/withdrawals/cancel")
    suspend fun cancelWithdrawal(@Body body: CancelWithdrawalRequest): Response<TrustedWithdrawalResponse>

    @GET("api/withdrawals/quota")
    suspend fun getWithdrawalQuota(): Response<WithdrawalQuotaResponse>

    @POST("api/rewards/pending/status")
    suspend fun getPendingRewardStatus(@Body body: PendingRewardStatusRequest): Response<PendingRewardStatusResponse>

    @POST("api/admin/notify")
    suspend fun sendAdminPush(@Body body: TrustedNotificationRequest): Response<TrustedRewardResponse>
}

object BackendClientProvider {
    fun isConfigured(): Boolean = BuildConfig.BACKEND_BASE_URL.isNotBlank()

    fun parseErrorMessage(response: Response<*>, fallback: String): String {
        return try {
            val raw = response.errorBody()?.string().orEmpty()
            if (raw.isNotBlank()) {
                val parsed = JSONObject(raw).optString("message").trim()
                if (parsed.isNotEmpty()) parsed else fallback
            } else {
                fallback
            }
        } catch (_: Exception) {
            fallback
        }
    }

    fun createOrNull(auth: FirebaseAuth): CloudflareBackendApi? {
        val baseUrl = BuildConfig.BACKEND_BASE_URL.trim()
        if (baseUrl.isBlank()) return null
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"

        val authInterceptor = Interceptor { chain ->
            val original = chain.request()
            val token = try {
                val user = auth.currentUser
                if (user != null) {
                    Tasks.await(user.getIdToken(false)).token
                } else null
            } catch (_: Exception) {
                null
            }
            val appCheckToken = try {
                Tasks.await(FirebaseAppCheck.getInstance().getAppCheckToken(false)).token
            } catch (_: Exception) {
                null
            }
            val builder = original.newBuilder()
            if (!token.isNullOrBlank()) {
                builder.header("Authorization", "Bearer $token")
            }
            if (!appCheckToken.isNullOrBlank()) {
                builder.header("X-Firebase-AppCheck", appCheckToken)
            }
            chain.proceed(builder.build())
        }

        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(CloudflareBackendApi::class.java)
    }

    suspend fun getFreshToken(auth: FirebaseAuth): String? {
        return try {
            auth.currentUser?.getIdToken(false)?.await()?.token
        } catch (_: Exception) {
            null
        }
    }
}
