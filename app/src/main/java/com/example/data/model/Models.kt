package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.serialization.Serializable

inline fun <reified T : Enum<T>> safeEnumValueOf(raw: String?, default: T): T {
    if (raw.isNullOrBlank()) return default
    return enumValues<T>().firstOrNull { it.name == raw } ?: default
}

enum class AccountStatus { ACTIVE, SUSPENDED, BANNED }
enum class AdminRoleType { SUPER_ADMIN, MODERATOR, FINANCE_ADMIN }
enum class AdNetworkType(val label: String) {
    ADMOB("Google AdMob"),
    UNITY("Unity Ads"),
    META("Meta Audience Network")
}

enum class AdFormatType(val label: String) {
    REWARDED("Rewarded Video"),
    REWARDED_INTERSTITIAL("Rewarded Interstitial"),
    INTERSTITIAL("Interstitial"),
    BANNER("Banner (320×50)"),
    MEDIUM_RECTANGLE("Medium Rectangle (300×250)"),
    NATIVE("Native Ad"),
    NATIVE_BANNER("Native Banner"),
    APP_OPEN("App Open")
}

object AdPlacementKeys {
    const val WATCH_AD = "watch_ad"
    const val SCRATCH_CARD = "scratch_card"
    const val SPIN_WHEEL = "spin_wheel"
    const val DAILY_REWARD = "daily_reward"
    const val TASKS = "tasks"
    const val APP_OPEN = "app_open"

    const val TIC_TAC_TOE = "tic_tac_toe"
    const val LUDO = "ludo"
    const val QUIZ = "quiz"
    const val MINI_GAMES = "mini_games"

    const val DAILY_CHECKIN = "daily_checkin"
    const val EARN = "earn"
    const val GAME = "game"
    const val HOME = "home"
    const val WALLET = "wallet"
}

@Serializable
data class AdPlacementConfig(
    val key: String = "",
    val displayName: String = "",
    val category: String = "PAGE", // "REWARD", "GAME", "PAGE"
    val enabled: Boolean = true,
    val network: String = AdNetworkType.ADMOB.name,
    val format: String = AdFormatType.BANNER.name,
    val adUnitId: String = "",
    val frequencySeconds: Long = 0L,
    // Empty = follow global network toggles (backward compatible). When non-empty, only listed networks may serve this placement.
    val enabledNetworks: List<String> = emptyList()
) {
    fun networkEnum(): AdNetworkType = safeEnumValueOf(network.trim().uppercase(), AdNetworkType.ADMOB)
    fun formatEnum(): AdFormatType = safeEnumValueOf(format.trim().uppercase(), AdFormatType.BANNER)
    fun isNetworkEnabledForPlacement(networkType: AdNetworkType): Boolean {
        if (enabledNetworks.isEmpty()) return true
        return enabledNetworks.any { it.trim().equals(networkType.name, ignoreCase = true) }
    }
}

enum class AdAnalyticsEventType {
    REQUEST, LOAD, IMPRESSION, COMPLETE, FAILURE
}

enum class GlobalAdMode(
    val label: String,
    val shortLabel: String,
    val network: AdNetworkType,
    val testMode: Boolean
) {
    UNITY_REAL("Unity Real Ad", "Unity Real", AdNetworkType.UNITY, false),
    UNITY_TEST("Unity Test Ad", "Unity Test", AdNetworkType.UNITY, true),
    ADMOB_REAL("AdMob Real Ad", "AdMob Real", AdNetworkType.ADMOB, false),
    ADMOB_TEST("AdMob Test Ad", "AdMob Test", AdNetworkType.ADMOB, true)
}

enum class TransactionType {
    CREDIT, DEBIT, REVERSAL, ADJUSTMENT,
    WITHDRAWAL_RESERVE, WITHDRAWAL_RELEASE, WITHDRAWAL_PAID,
    LUDO_ENTRY, LUDO_REWARD,
    GAME_POINTS_CREDIT, GAME_POINTS_DEBIT
}

enum class TransactionSource {
    DAILY_CHECKIN, SCRATCH_CARD, SPIN_WHEEL, TASK_REWARD,
    ADMOB_REWARD, UNITY_AD_REWARD, META_AD_REWARD, WINNER_AD_BONUS,
    WITHDRAWAL, LUDO_MATCH, ADMIN_ADJUSTMENT, CAMPAIGN,
    REFERRAL_BONUS, REMOVE_ADS, GAME_POINTS_BONUS,
    MINI_GAME_REWARD, QUIZ_REWARD,
    BCP_TO_DIAMOND_CONVERSION, CHAMPION_BONUS
}

enum class TransactionStatus { PENDING, COMPLETED, REVERSED, FAILED }
enum class SubmissionStatus { PENDING, APPROVED, CLAIMED, REJECTED }
enum class TaskVerificationMode { MANUAL, AUTOMATIC }
enum class TaskLifecycleStatus { AVAILABLE, PENDING, APPROVED, REJECTED, COMPLETED }
enum class WithdrawalMethod { UPI, IMPS, BINANCE, USDT, GIFT_CARD }
enum class WithdrawalSystemStatus(val label: String) {
    ACTIVE("Active"),
    HOLD("Hold"),
    DEACTIVATED("Deactivated")
}
enum class WithdrawalStatus {
    REQUESTED, PENDING, UNDER_REVIEW, APPROVED, PAID, REJECTED, CANCELLED, FAILED
}

enum class NotificationCategory {
    TASK_APPROVED, TASK_REJECTED, TASK_CLAIM_AVAILABLE, TASK_CLAIMED, REWARD_CREDITED,
    WITHDRAWAL_SUBMITTED, WITHDRAWAL_PENDING, WITHDRAWAL_APPROVED, WITHDRAWAL_REJECTED, WITHDRAWAL_PAID, WITHDRAWAL_CANCELLED,
    SUPPORT_REPLY, SUPPORT_UPDATE,
    REFERRAL_REGISTERED, REFERRAL_REWARD,
    DAILY_REMINDER, NEW_TASK, ANNOUNCEMENT, LUDO_INVITE, MATCH_UPDATE, ADMIN_ANNOUNCEMENT, MAINTENANCE
}

enum class LudoMode(val playerCount: Int, val label: String) {
    TWO_PLAYER(2, "2 Players"),
    THREE_PLAYER(3, "3 Players"),
    FOUR_PLAYER(4, "4 Players")
}

enum class LudoVisibility { PUBLIC, PRIVATE }
enum class LudoRoomStatus { WAITING, ACTIVE, FINISHED, CANCELLED }
enum class SupportStatus { PENDING, OPEN, REPLIED, IN_PROGRESS, RESOLVED, CLOSED }

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val phone: String = "",
    val photoUrl: String = "",
    val fcmToken: String = "",
    val referralCode: String = "",
    val referredBy: String = "",
    val referredByCode: String = "",
    val referralChain: List<String> = emptyList(),
    val referralCount: Long = 0L,
    val removeAdsUnlocked: Boolean = false,
    val accountStatus: String = AccountStatus.ACTIVE.name,
    val ludoWins: Long = 0L,
    val ludoMatchesPlayed: Long = 0L,
    val totalBcpEarned: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val lastActiveAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): AccountStatus = safeEnumValueOf(accountStatus, AccountStatus.ACTIVE)
}

@Keep
@IgnoreExtraProperties
data class AdminRole(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val role: String = AdminRoleType.MODERATOR.name,
    val permissions: List<String> = emptyList(),
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BcpWallet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val totalBalance: Long = 0L,
    val eligibleBalance: Long = 0L,
    val nonCashableBalance: Long = 0L,
    val gamePointsBalance: Long = 0L,
    val pendingReserved: Long = 0L,
    val lifetimeEarned: Long = 0L,
    val lifetimeWithdrawn: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WalletTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val type: String = TransactionType.CREDIT.name,
    val source: String = TransactionSource.DAILY_CHECKIN.name,
    val amount: Long = 0L,
    val withdrawableEligible: Boolean = false,
    val currencyBucket: String = "BCP",
    val status: String = TransactionStatus.COMPLETED.name,
    val description: String = "",
    val referenceId: String = "",
    val idempotencyKey: String = "",
    val balanceAfter: Long = 0L,
    val amountFromEligible: Long = 0L,
    val amountFromNonCashable: Long = 0L,
    val adminReason: String = "",
    val ssvVerified: Boolean = false,
    val verificationMode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EarningTask(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val instructions: String = "",
    val category: String = "SPONSORED",
    val rewardBcp: Long = 0L,
    val withdrawableEligible: Boolean = true,
    val verificationMode: String = TaskVerificationMode.MANUAL.name,
    val requiresScreenshot: Boolean = false,
    val requiresText: Boolean = false,
    val requiresReference: Boolean = false,
    val requiresUrl: Boolean = false,
    val externalUrl: String = "",
    val active: Boolean = true,
    val paidWithDiamonds: Boolean = false,
    val createdByUserId: String = "",
    val moderationStatus: String = "APPROVED",
    val rejectionReason: String = "",
    val requiredParticipants: Long = 1L,
    val completedParticipants: Long = 0L,
    val diamondBudgetLocked: Long = 0L,
    val diamondBudgetSettled: Long = 0L,
    val diamondBudgetRefunded: Long = 0L,
    val diamondCostPerParticipant: Long = 0L,
    val isYoutubeTask: Boolean = false,
    val youtubeVideoId: String = "",
    val categoryKey: String = "",
    val proofMode: String = "",
    val autoViewSeconds: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun verificationModeEnum(): TaskVerificationMode =
        safeEnumValueOf(verificationMode, TaskVerificationMode.MANUAL)

    fun unusedDiamondBudget(): Long =
        (diamondBudgetLocked - diamondBudgetSettled - diamondBudgetRefunded).coerceAtLeast(0L)

    fun resolvedYouTubeVideoId(): String =
        youtubeVideoId.trim().ifBlank { TaskComplianceHelper.extractYouTubeVideoId(externalUrl) }

    fun isYouTubeViewsTask(): Boolean =
        proofMode.equals(TaskCategoryProofMode.AUTO_VIEW_60S.name, ignoreCase = true) ||
            categoryKey.equals("youtube_views", ignoreCase = true) ||
            category.trim().equals("YouTube Views", ignoreCase = true)

    fun resolvedAutoViewSeconds(): Int =
        if (autoViewSeconds in 15L..600L) autoViewSeconds.toInt() else 60
}

@Keep
@IgnoreExtraProperties
data class TaskSubmission(
    @DocumentId val id: String = "",
    val userId: String = "",
    val taskId: String = "",
    val taskTitle: String = "",
    val rewardBcp: Long = 0L,
    val withdrawableEligible: Boolean = true,
    val verificationMode: String = TaskVerificationMode.MANUAL.name,
    val answerText: String = "",
    val referenceNumber: String = "",
    val proofUrl: String = "",
    val status: String = SubmissionStatus.PENDING.name,
    val reviewNote: String = "",
    val reviewedBy: String = "",
    val claimTransactionId: String = "",
    val claimAdNetwork: String = "",
    val verifiedAdClaimId: String = "",
    val claimedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun displayStatusLabel(): String = when (status.trim().uppercase()) {
        SubmissionStatus.APPROVED.name -> "APPROVED_AWAITING_CLAIM"
        SubmissionStatus.CLAIMED.name -> "CLAIMED"
        SubmissionStatus.REJECTED.name -> "REJECTED"
        else -> "PENDING"
    }
}

@Keep
@IgnoreExtraProperties
data class RewardConfig(
    @DocumentId val id: String = "",
    val featureKey: String = "",
    val enabled: Boolean = true,
    val dailyLimit: Long = 1L,
    val dailyBudgetBcp: Long = 100L,
    val withdrawableEligible: Boolean = false,
    val baseRewardBcp: Long = 20L,
    val streakBonusBcp: Long = 5L,
    val requireRewardedAd: Boolean = false,
    val cooldownMinutes: Long = 0L,
    val perUserTotalLimit: Long = 0L,
    val optionsJson: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DailyCheckinRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val streakDay: Long = 1L,
    val rewardBcp: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScratchSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val rewardBcp: Long = 0L,
    val verifiedByBackend: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SpinSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val segmentLabel: String = "",
    val segmentIndex: Long = 0L,
    val rewardBcp: Long = 0L,
    val probabilityPercent: Double = 0.0,
    val verifiedByBackend: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdRewardRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val adNetwork: String = AdNetworkType.ADMOB.name,
    val adUnitId: String = "",
    val featureKey: String = "watch_ad",
    val rewardBcp: Long = 0L,
    val withdrawableEligible: Boolean = false,
    val idempotencyKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdCooldownRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val featureKey: String = "watch_ad",
    val dateKey: String = "",
    val dailyCount: Long = 0L,
    val totalCount: Long = 0L,
    val lastAdNumber: Long = 0L,
    val cooldownSecondsApplied: Long = 0L,
    @ServerTimestamp val lastAdWatchedAt: Timestamp? = null,
    val cooldownUntilMillis: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WithdrawalRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val method: String = WithdrawalMethod.UPI.name,
    val amountBcp: Long = 0L,
    val feeBcp: Long = 0L,
    val netBcp: Long = 0L,
    val amountFromEligible: Long = 0L,
    val amountFromNonCashable: Long = 0L,
    val eligibleBalanceBefore: Long = 0L,
    val nonCashableBalanceBefore: Long = 0L,
    val exchangeRateAtRequest: Double = 0.1,
    val currencyCode: String = "INR",
    val estimatedPayoutAmount: Double = 0.0,
    val paymentDetails: String = "",
    val status: String = WithdrawalStatus.REQUESTED.name,
    val paymentReference: String = "",
    val adminNote: String = "",
    val idempotencyKey: String = "",
    @ServerTimestamp val approvedAt: Timestamp? = null,
    @ServerTimestamp val paidAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val body: String = "",
    val category: String = NotificationCategory.ANNOUNCEMENT.name,
    val deepLinkRoute: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Announcement(
    @DocumentId val id: String = "",
    val title: String = "",
    val body: String = "",
    val priority: String = "INFO",
    val active: Boolean = true,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LudoRoom(
    @DocumentId val id: String = "",
    val roomCode: String = "",
    val contestId: String = "",
    val contestTitle: String = "",
    val hostUserId: String = "",
    val mode: String = LudoMode.TWO_PLAYER.name,
    val visibility: String = LudoVisibility.PUBLIC.name,
    val entryFeeBcp: Long = 0L,
    val rewardBcp: Long = 0L,
    val winnerAdBonusBcp: Long = 10L,
    val winnerAdBonusClaimed: Boolean = false,
    val freePlay: Boolean = true,
    val status: String = LudoRoomStatus.WAITING.name,
    val playerUids: List<String> = emptyList(),
    val playerNames: Map<String, String> = emptyMap(),
    val currentTurnIndex: Long = 0L,
    val lastDiceValue: Long = 0L,
    val awaitingMove: Boolean = false,
    val consecutiveSixes: Long = 0L,
    val tokensJson: String = "{}",
    val winnerUserId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LudoMatchRecord(
    @DocumentId val id: String = "",
    val roomId: String = "",
    val contestId: String = "",
    val playerUids: List<String> = emptyList(),
    val winnerUserId: String = "",
    val winnerName: String = "",
    val mode: String = LudoMode.TWO_PLAYER.name,
    val entryFeeBcp: Long = 0L,
    val rewardBcp: Long = 0L,
    val winnerAdBonusBcp: Long = 0L,
    val winnerAdBonusClaimed: Boolean = false,
    val freePlay: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LeaderboardEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val ludoWins: Long = 0L,
    val ludoMatchesPlayed: Long = 0L,
    val ludoScore: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppSetting(
    @DocumentId val id: String = "",
    val settingKey: String = "",
    val payloadJson: String = "{}",
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Campaign(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val externalUrl: String = "",
    val imageUrl: String = "",
    val rewardInfo: String = "",
    val startAtMillis: Long = 0L,
    val endAtMillis: Long = 0L,
    val sponsorName: String = "",
    val budgetBcp: Long = 0L,
    val rewardPerUserBcp: Long = 0L,
    val withdrawableEligible: Boolean = false,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SupportMessage(
    val id: String = "",
    val senderRole: String = "USER",
    val senderId: String = "",
    val senderName: String = "",
    val text: String = "",
    val createdAtMillis: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class SupportRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subject: String = "",
    val category: String = "GENERAL",
    val message: String = "",
    val status: String = SupportStatus.OPEN.name,
    val adminReply: String = "",
    val messages: List<SupportMessage> = emptyList(),
    val lastRepliedBy: String = "",
    val lastRepliedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedMessages(): List<SupportMessage> {
        val result = mutableListOf<SupportMessage>()
        val cleanInitial = message.trim()
        val hasInitial = messages.any {
            it.id == "initial" || (it.senderRole == "USER" && it.text.trim() == cleanInitial)
        }
        if (cleanInitial.isNotEmpty() && !hasInitial) {
            result += SupportMessage(
                id = "initial",
                senderRole = "USER",
                senderId = userId,
                senderName = "User",
                text = cleanInitial,
                createdAtMillis = createdAt?.toDate()?.time ?: 0L
            )
        }
        result += messages.filter { it.text.isNotBlank() }
        val cleanLegacyAdmin = adminReply.trim()
        val hasLegacyAdmin = messages.any {
            it.senderRole == "ADMIN" && it.text.trim() == cleanLegacyAdmin
        }
        if (cleanLegacyAdmin.isNotEmpty() && !hasLegacyAdmin) {
            result += SupportMessage(
                id = "legacy_admin",
                senderRole = "ADMIN",
                senderId = lastRepliedBy,
                senderName = "Support Admin",
                text = cleanLegacyAdmin,
                createdAtMillis = lastRepliedAtMillis.takeIf { it > 0L }
                    ?: updatedAt?.toDate()?.time
                    ?: (createdAt?.toDate()?.time ?: 0L) + 1L
            )
        }
        return result.sortedBy { it.createdAtMillis }
    }
}

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val actorUserId: String = "",
    val actorEmail: String = "",
    val action: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val reason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

// --- PARSED CONFIGURATION PAYLOADS ---
@Serializable
data class SpinSegment(
    val id: String = "",
    val label: String,
    val rewardBcp: Long,
    val probabilityPercent: Double,
    val enabled: Boolean = true,
    val colorHex: Long = 0xFF00C882
)

@Serializable
data class CheckinConfigPayload(
    val dailyRewards: List<Long> = listOf(10L, 15L, 20L, 25L, 30L, 40L, 50L)
)

@Serializable
data class ScratchPrizeOption(
    val id: String = "",
    val rewardBcp: Long,
    val probabilityPercent: Double = 20.0,
    val enabled: Boolean = true
)

@Serializable
data class ScratchConfigPayload(
    val prizes: List<Long> = listOf(5L, 10L, 15L, 20L, 25L, 50L),
    val weightedPrizes: List<ScratchPrizeOption> = emptyList(),
    val revealBeforeClaim: Boolean = true
)

@Serializable
data class PaymentMethodRule(
    val method: String,
    val displayName: String,
    val enabled: Boolean,
    val complianceNote: String,
    val currencyCode: String,
    val exchangeRatePerBcp: Double,
    val feePercent: Double,
    val minBcp: Long,
    val maxBcp: Long,
    val hint: String,
    val fixedFeeBcp: Long = 0L,
    val dailyLimitCount: Int = 0,
    val dailyLimitBcp: Long = 0L
)

@Serializable
data class GiftVoucherOption(
    val id: String = "",
    val bcpAmount: Long = 100L,
    val inrAmount: Long = 10L
)

@Serializable
data class FixedWithdrawalAmountOption(
    val id: String = "",
    val amountBcp: Long = 0L,
    val enabled: Boolean = true,
    val label: String = ""
)

@Serializable
data class WithdrawalEligibilityRules(
    val enabled: Boolean = false,
    val requiredTaskBcp: Long = 0L,
    val requiredDiamondsEarned: Long = 0L,
    val periodMode: String = "DAILY", // DAILY, LAST_7_DAYS, LAST_30_DAYS, LIFETIME
    val manualAdminApprovalRequired: Boolean = true,
    val allowLegacyBalanceOnly: Boolean = true
)

@Serializable
data class WithdrawalSettingsPayload(
    val withdrawalStatus: String = WithdrawalSystemStatus.ACTIVE.name,
    val processingTime: String = "24–48 hours",
    val bcpToInrRate: Double = 0.10,
    val bcpToUsdRate: Double = 0.0001,
    val dailyWithdrawalLimitCount: Int = 1,
    val dailyWithdrawalLimitBcp: Long = 0L,
    val dailyTotalWithdrawalBudgetBcp: Long = 0L,
    val dailyWithdrawalEligibilityEnabled: Boolean = true,
    val requireFixedAmountSelection: Boolean = true,
    val fixedWithdrawalAmounts: List<FixedWithdrawalAmountOption> = emptyList(),
    val eligibilityRules: WithdrawalEligibilityRules = WithdrawalEligibilityRules(),
    val giftVouchers: List<GiftVoucherOption> = defaultGiftVouchers(),
    val giftCardDenominations: List<Long> = listOf(10L, 20L, 50L, 100L, 1000L),
    val methods: List<PaymentMethodRule> = defaultMethods()
) {
    fun systemStatusEnum(): WithdrawalSystemStatus =
        safeEnumValueOf(withdrawalStatus, WithdrawalSystemStatus.ACTIVE)

    fun resolvedGiftVouchers(): List<GiftVoucherOption> {
        if (giftVouchers.isNotEmpty()) {
            return giftVouchers.sortedBy { it.bcpAmount }
        }
        val safeRate = bcpToInrRate.takeIf { it > 0.0 } ?: 0.10
        return giftCardDenominations.filter { it > 0L }.distinct().sorted().mapIndexed { idx, inr ->
            GiftVoucherOption(
                id = "gv_$idx",
                bcpAmount = kotlin.math.ceil(inr.toDouble() / safeRate).toLong().coerceAtLeast(10L),
                inrAmount = inr
            )
        }
    }

    companion object {
        fun defaultGiftVouchers(): List<GiftVoucherOption> = listOf(
            GiftVoucherOption("gv_100", 100L, 10L),
            GiftVoucherOption("gv_200", 200L, 20L),
            GiftVoucherOption("gv_500", 500L, 50L),
            GiftVoucherOption("gv_1000", 1000L, 100L)
        )

        fun defaultMethods(): List<PaymentMethodRule> = listOf(
            PaymentMethodRule(
                method = "UPI",
                displayName = "UPI Instant",
                enabled = true,
                complianceNote = "Verified INR UPI payout rail",
                currencyCode = "INR",
                exchangeRatePerBcp = 0.10,
                feePercent = 0.0,
                minBcp = 10L,
                maxBcp = 1000L,
                hint = "Enter UPI ID (e.g., name@upi)",
                fixedFeeBcp = 1L
            ),
            PaymentMethodRule(
                method = "IMPS",
                displayName = "IMPS / Bank Transfer",
                enabled = true,
                complianceNote = "Verified INR IMPS bank transfer",
                currencyCode = "INR",
                exchangeRatePerBcp = 0.10,
                feePercent = 3.0,
                minBcp = 1000L,
                maxBcp = 100000L,
                hint = "Account No + IFSC"
            ),
            PaymentMethodRule(
                method = "BINANCE",
                displayName = "Binance Pay",
                enabled = true,
                complianceNote = "10,000 Points = $1 USD",
                currencyCode = "USD",
                exchangeRatePerBcp = 0.0001,
                feePercent = 0.0,
                minBcp = 10000L,
                maxBcp = 500000L,
                hint = "Binance Pay ID / Email",
                fixedFeeBcp = 500L
            ),
            PaymentMethodRule(
                method = "USDT",
                displayName = "USDT (TRC20/BEP20)",
                enabled = false,
                complianceNote = "Disabled pending regulatory compliance review",
                currencyCode = "USD",
                exchangeRatePerBcp = 0.0001,
                feePercent = 2.0,
                minBcp = 10000L,
                maxBcp = 500000L,
                hint = "USDT Wallet Address"
            ),
            PaymentMethodRule(
                method = "GIFT_CARD",
                displayName = "Digital Gift Voucher",
                enabled = true,
                complianceNote = "Verified digital voucher redemption",
                currencyCode = "INR",
                exchangeRatePerBcp = 0.10,
                feePercent = 0.0,
                minBcp = 100L,
                maxBcp = 50000L,
                hint = "Delivery Email"
            )
        )
    }
}

@Keep
@IgnoreExtraProperties
data class ReferralRecord(
    @DocumentId val id: String = "",
    val referrerUserId: String = "",
    val referredUserId: String = "",
    val referredUserName: String = "",
    val referralCode: String = "",
    val level: Long = 1L,
    val referrerRewardBcp: Long = 0L,
    val refereeRewardBcp: Long = 0L,
    val withdrawableEligible: Boolean = false,
    val status: String = "CREDITED",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReferralCodeIndex(
    @DocumentId val id: String = "",
    val referralCode: String = "",
    val userId: String = "",
    val displayName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdClaimRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val claimId: String = "",
    val featureKey: String = "",
    val rewardBcp: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

/**
 * Exact production ad configuration supplied for Google AdMob, Meta Audience Network, and Unity Ads.
 * Debug builds still enforce Google test ad units via [com.example.core.AdIdSafetyPolicy] to prevent invalid traffic.
 */
object ProductionAdDefaults {
    const val ADMOB_APP_ID = "ca-app-pub-9135467957897987~1907996467"
    const val ADMOB_BANNER_UNIT_ID = "ca-app-pub-9135467957897987/8205452055"
    const val ADMOB_INTERSTITIAL_UNIT_ID = "ca-app-pub-9135467957897987/2998879916"
    const val ADMOB_REWARDED_UNIT_ID = "ca-app-pub-9135467957897987/8171315545"
    const val ADMOB_NATIVE_UNIT_ID = "ca-app-pub-9135467957897987/4074635358"
    const val ADMOB_APP_OPEN_UNIT_ID = "ca-app-pub-9135467957897987/3883063663"

    const val META_APP_ID = "2128358804481716"
    const val META_BANNER_PLACEMENT_ID = "2128358804481716_2128362911147972"
    const val META_MEDIUM_RECTANGLE_PLACEMENT_ID = "2128358804481716_2130208210963442"
    const val META_INTERSTITIAL_PLACEMENT_ID = "2128358804481716_2128363187814611"
    /** Meta Rewarded Interstitial placement — MUST use RewardedInterstitialAd, NEVER RewardedVideoAd. */
    const val META_REWARDED_INTERSTITIAL_PLACEMENT_ID = "2128358804481716_2130207727630157"
    const val META_NATIVE_PLACEMENT_ID = "2128358804481716_2130208467630083"
    const val META_NATIVE_BANNER_PLACEMENT_ID = "2128358804481716_2130208820963381"

    const val UNITY_GAME_ID = "800500675"
    const val UNITY_BANNER_PLACEMENT = "BP_Banner_Android"
    const val UNITY_INTERSTITIAL_PLACEMENT = "BP_Interstitial_Android"
    const val UNITY_REWARDED_PLACEMENT = "BP_Rewarded_Android"
}

@Serializable
data class AdMobSettingsPayload(
    val adsEnabled: Boolean = true,
    val activeAdMode: String = "",
    val admobEnabled: Boolean = true,
    val unityEnabled: Boolean = true,
    val metaEnabled: Boolean = false,
    val admobTestMode: Boolean = false,
    val unityTestMode: Boolean = false,
    val metaTestMode: Boolean = false,
    val rewardedEnabled: Boolean = true,
    val bannerEnabled: Boolean = true,
    val homeBannerEnabled: Boolean = true,
    val earnBannerEnabled: Boolean = true,
    val interstitialEnabled: Boolean = true,
    val ludoInterstitialEnabled: Boolean = true,
    val appOpenEnabled: Boolean = false,
    val screenPlacements: Map<String, Boolean> = defaultScreenPlacements(),
    val priorityOrder: List<String> = listOf("ADMOB", "UNITY", "META"),
    val fallbackEnabled: Boolean = true,
    val maxRetryAttempts: Int = 2,
    val retryBaseDelaySeconds: Long = 2L,
    val interstitialCooldownSeconds: Long = 45L,
    val appOpenCooldownSeconds: Long = 300L,
    val appOpenDailyLimit: Long = 3L,
    val bannerNetwork: String = AdNetworkType.ADMOB.name,
    val interstitialNetwork: String = AdNetworkType.ADMOB.name,
    val rewardedNetwork: String = AdNetworkType.ADMOB.name,
    val unityGameId: String = ProductionAdDefaults.UNITY_GAME_ID,
    val unityBannerPlacement: String = ProductionAdDefaults.UNITY_BANNER_PLACEMENT,
    val unityInterstitialPlacement: String = ProductionAdDefaults.UNITY_INTERSTITIAL_PLACEMENT,
    val unityRewardedPlacement: String = ProductionAdDefaults.UNITY_REWARDED_PLACEMENT,
    val rewardedUnitId: String = ProductionAdDefaults.ADMOB_REWARDED_UNIT_ID,
    val bannerUnitId: String = ProductionAdDefaults.ADMOB_BANNER_UNIT_ID,
    val interstitialUnitId: String = ProductionAdDefaults.ADMOB_INTERSTITIAL_UNIT_ID,
    val admobAppOpenUnitId: String = ProductionAdDefaults.ADMOB_APP_OPEN_UNIT_ID,
    val metaAppId: String = ProductionAdDefaults.META_APP_ID,
    val metaPlacementBanner: String = ProductionAdDefaults.META_BANNER_PLACEMENT_ID,
    val metaPlacementMediumRectangle: String = ProductionAdDefaults.META_MEDIUM_RECTANGLE_PLACEMENT_ID,
    val metaPlacementInterstitial: String = ProductionAdDefaults.META_INTERSTITIAL_PLACEMENT_ID,
    /** Reserved strictly for standard Meta RewardedVideoAd placements (none supplied). */
    val metaPlacementRewarded: String = "",
    /** Meta Rewarded Interstitial placement (requires RewardedInterstitialAd API). */
    val metaPlacementRewardedInterstitial: String = ProductionAdDefaults.META_REWARDED_INTERSTITIAL_PLACEMENT_ID,
    val rewardBcpPerAd: Long = 20L,
    val dailyAdLimit: Long = 5L,
    val perUserTotalAdLimit: Long = 0L,
    val ssvEnabled: Boolean = false,
    val ssvNote: String = "",
    val placementConfigs: Map<String, AdPlacementConfig> = emptyMap(),
    val metaPlacementNative: String = ProductionAdDefaults.META_NATIVE_PLACEMENT_ID,
    val metaPlacementNativeBanner: String = ProductionAdDefaults.META_NATIVE_BANNER_PLACEMENT_ID,
    val admobNativeUnitId: String = ProductionAdDefaults.ADMOB_NATIVE_UNIT_ID,
    val backInterstitialEnabled: Boolean = false,
    val backInterstitialMinSessionSeconds: Long = 60L,
    val backInterstitialCooldownSeconds: Long = 120L,
    val backInterstitialMaxPerSession: Int = 3,
    val backInterstitialShowOnExit: Boolean = false
) {
    /**
     * Fills blank legacy Firestore unit/placement fields from [ProductionAdDefaults] and prevents the
     * Meta Rewarded Interstitial placement ID from ever leaking into standard RewardedVideoAd.
     */
    fun withProductionAdDefaults(): AdMobSettingsPayload {
        val rawMetaRew = metaPlacementRewarded.trim()
        val rawMetaRewInt = metaPlacementRewardedInterstitial.trim()
        val misplacedRewardedInterstitial = rawMetaRew == ProductionAdDefaults.META_REWARDED_INTERSTITIAL_PLACEMENT_ID
        val safeMetaRewarded = if (misplacedRewardedInterstitial) "" else rawMetaRew
        val safeMetaRewardedInterstitial = when {
            rawMetaRewInt.isNotBlank() -> rawMetaRewInt
            misplacedRewardedInterstitial -> rawMetaRew
            else -> ProductionAdDefaults.META_REWARDED_INTERSTITIAL_PLACEMENT_ID
        }
        return copy(
            unityGameId = unityGameId.trim().ifBlank { ProductionAdDefaults.UNITY_GAME_ID },
            unityBannerPlacement = unityBannerPlacement.trim().ifBlank { ProductionAdDefaults.UNITY_BANNER_PLACEMENT },
            unityInterstitialPlacement = unityInterstitialPlacement.trim().ifBlank { ProductionAdDefaults.UNITY_INTERSTITIAL_PLACEMENT },
            unityRewardedPlacement = unityRewardedPlacement.trim().ifBlank { ProductionAdDefaults.UNITY_REWARDED_PLACEMENT },
            rewardedUnitId = rewardedUnitId.trim().ifBlank { ProductionAdDefaults.ADMOB_REWARDED_UNIT_ID },
            bannerUnitId = bannerUnitId.trim().ifBlank { ProductionAdDefaults.ADMOB_BANNER_UNIT_ID },
            interstitialUnitId = interstitialUnitId.trim().ifBlank { ProductionAdDefaults.ADMOB_INTERSTITIAL_UNIT_ID },
            admobNativeUnitId = admobNativeUnitId.trim().ifBlank { ProductionAdDefaults.ADMOB_NATIVE_UNIT_ID },
            admobAppOpenUnitId = admobAppOpenUnitId.trim().ifBlank { ProductionAdDefaults.ADMOB_APP_OPEN_UNIT_ID },
            metaAppId = metaAppId.trim().ifBlank { ProductionAdDefaults.META_APP_ID },
            metaPlacementBanner = metaPlacementBanner.trim().ifBlank { ProductionAdDefaults.META_BANNER_PLACEMENT_ID },
            metaPlacementMediumRectangle = metaPlacementMediumRectangle.trim().ifBlank { ProductionAdDefaults.META_MEDIUM_RECTANGLE_PLACEMENT_ID },
            metaPlacementInterstitial = metaPlacementInterstitial.trim().ifBlank { ProductionAdDefaults.META_INTERSTITIAL_PLACEMENT_ID },
            metaPlacementRewarded = safeMetaRewarded,
            metaPlacementRewardedInterstitial = safeMetaRewardedInterstitial,
            metaPlacementNative = metaPlacementNative.trim().ifBlank { ProductionAdDefaults.META_NATIVE_PLACEMENT_ID },
            metaPlacementNativeBanner = metaPlacementNativeBanner.trim().ifBlank { ProductionAdDefaults.META_NATIVE_BANNER_PLACEMENT_ID }
        )
    }

    fun effectiveAdMode(): GlobalAdMode {
        if (activeAdMode.isNotBlank()) {
            GlobalAdMode.entries.firstOrNull { it.name == activeAdMode }?.let { return it }
        }
        val legacyNetwork = safeEnumValueOf(
            rewardedNetwork.ifBlank { bannerNetwork },
            AdNetworkType.ADMOB
        )
        return when (legacyNetwork) {
            AdNetworkType.UNITY -> if (unityTestMode) GlobalAdMode.UNITY_TEST else GlobalAdMode.UNITY_REAL
            AdNetworkType.ADMOB -> if (admobTestMode) GlobalAdMode.ADMOB_TEST else GlobalAdMode.ADMOB_REAL
            AdNetworkType.META -> if (admobTestMode) GlobalAdMode.ADMOB_TEST else GlobalAdMode.ADMOB_REAL
        }
    }

    fun effectiveNetwork(): AdNetworkType = effectiveAdMode().network
    fun isTestModeActive(): Boolean = effectiveAdMode().testMode

    fun isNetworkEnabled(network: AdNetworkType): Boolean = when (network) {
        AdNetworkType.ADMOB -> admobEnabled
        AdNetworkType.UNITY -> unityEnabled
        AdNetworkType.META -> metaEnabled
    }

    fun isNetworkTestMode(network: AdNetworkType): Boolean = when (network) {
        AdNetworkType.ADMOB -> admobTestMode
        AdNetworkType.UNITY -> unityTestMode
        AdNetworkType.META -> metaTestMode
    }

    fun isScreenPlacementEnabled(screenKey: String): Boolean {
        val raw = screenKey.trim().lowercase()
        val normalized = when {
            raw.startsWith("home") -> "home"
            raw.startsWith("earn") -> "earn"
            raw.startsWith("ludo") -> "ludo"
            raw.startsWith("quiz") -> "quiz"
            raw.startsWith("spin") -> "spin"
            raw.startsWith("scratch") -> "scratch"
            raw.startsWith("task") -> "tasks"
            raw.startsWith("wallet") -> "wallet"
            raw.startsWith("game") || raw in setOf("tic_tac_toe", "archery_world_tour", "tower_crash_3d", "element_blocks", "html_game") -> "games"
            else -> raw
        }
        val fromMap = screenPlacements[normalized] ?: true
        return when (normalized) {
            "home" -> fromMap && homeBannerEnabled
            "earn" -> fromMap && earnBannerEnabled
            else -> fromMap
        }
    }

    fun resolvedPriorityOrder(): List<AdNetworkType> {
        val parsed = priorityOrder.mapNotNull { raw ->
            AdNetworkType.entries.firstOrNull { it.name == raw.trim().uppercase() }
        }.distinct().toMutableList()
        // Prioritize legacy selected network first if priorityOrder wasn't customized away from default
        val preferred = effectiveNetwork()
        if (parsed.isEmpty()) {
            parsed += preferred
        }
        AdNetworkType.entries.forEach { if (it !in parsed) parsed += it }
        return parsed
    }

    fun withGlobalAdMode(mode: GlobalAdMode): AdMobSettingsPayload {
        val reorderedPriority = (listOf(mode.network.name) + priorityOrder.map { it.trim().uppercase() })
            .filter { it.isNotBlank() }
            .distinct()
        return copy(
            activeAdMode = mode.name,
            bannerNetwork = mode.network.name,
            interstitialNetwork = mode.network.name,
            rewardedNetwork = mode.network.name,
            priorityOrder = reorderedPriority,
            admobTestMode = if (mode.network == AdNetworkType.ADMOB) mode.testMode else admobTestMode,
            unityTestMode = if (mode.network == AdNetworkType.UNITY) mode.testMode else unityTestMode
        )
    }

    fun placementConfigFor(placementKey: String): AdPlacementConfig {
        val cleanKey = normalizePlacementKey(placementKey)
        val defaults = defaultPlacementConfigs(this)
        val base = defaults[cleanKey] ?: AdPlacementConfig(
            key = cleanKey,
            displayName = cleanKey.replace('_', ' ').replaceFirstChar { it.uppercase() },
            category = "PAGE",
            enabled = isScreenPlacementEnabled(cleanKey),
            network = effectiveNetwork().name,
            format = AdFormatType.BANNER.name
        )
        val saved = placementConfigs[cleanKey] ?: return base
        return base.copy(
            enabled = saved.enabled,
            network = saved.network.ifBlank { base.network },
            format = saved.format.ifBlank { base.format },
            adUnitId = saved.adUnitId.trim(),
            frequencySeconds = saved.frequencySeconds.coerceAtLeast(0L),
            enabledNetworks = saved.enabledNetworks.map { it.trim().uppercase() }.filter { it.isNotBlank() }.distinct()
        )
    }

    fun resolvedPlacementConfigs(): List<AdPlacementConfig> =
        ORDERED_PLACEMENT_KEYS.map { placementConfigFor(it) }

    fun bannerNetworkEnum(): AdNetworkType = effectiveNetwork()
    fun interstitialNetworkEnum(): AdNetworkType = effectiveNetwork()
    fun rewardedNetworkEnum(): AdNetworkType = effectiveNetwork()

    companion object {
        val ORDERED_PLACEMENT_KEYS: List<String> = listOf(
            AdPlacementKeys.WATCH_AD,
            AdPlacementKeys.SCRATCH_CARD,
            AdPlacementKeys.SPIN_WHEEL,
            AdPlacementKeys.DAILY_REWARD,
            AdPlacementKeys.TASKS,
            AdPlacementKeys.APP_OPEN,
            AdPlacementKeys.TIC_TAC_TOE,
            AdPlacementKeys.LUDO,
            AdPlacementKeys.QUIZ,
            AdPlacementKeys.MINI_GAMES,
            AdPlacementKeys.DAILY_CHECKIN,
            AdPlacementKeys.EARN,
            AdPlacementKeys.GAME,
            AdPlacementKeys.HOME,
            AdPlacementKeys.WALLET
        )

        fun normalizePlacementKey(rawKey: String): String {
            val raw = rawKey.trim().lowercase()
            return when (raw) {
                "watch_ad", "reward_video", "rewarded" -> AdPlacementKeys.WATCH_AD
                "scratch", "scratch_card" -> AdPlacementKeys.SCRATCH_CARD
                "spin", "spin_wheel" -> AdPlacementKeys.SPIN_WHEEL
                "daily_reward", "checkin_reward", "daily_checkin_reward" -> AdPlacementKeys.DAILY_REWARD
                "task", "tasks", "task_claim" -> AdPlacementKeys.TASKS
                "app_open", "appopen" -> AdPlacementKeys.APP_OPEN
                "tic_tac_toe", "tictactoe" -> AdPlacementKeys.TIC_TAC_TOE
                "ludo", "ludo_match" -> AdPlacementKeys.LUDO
                "quiz", "quiz_game" -> AdPlacementKeys.QUIZ
                "mini_games", "games", "html_game", "archery_world_tour", "tower_crash_3d", "element_blocks" -> AdPlacementKeys.MINI_GAMES
                "daily_checkin", "checkin" -> AdPlacementKeys.DAILY_CHECKIN
                "earn" -> AdPlacementKeys.EARN
                "game", "game_page" -> AdPlacementKeys.GAME
                "home" -> AdPlacementKeys.HOME
                "wallet" -> AdPlacementKeys.WALLET
                else -> raw
            }
        }

        fun defaultPlacementConfigs(settings: AdMobSettingsPayload): Map<String, AdPlacementConfig> {
            val preferred = settings.effectiveNetwork()
            val primaryEnabled = if (settings.isNetworkEnabled(preferred)) {
                preferred.name
            } else {
                settings.resolvedPriorityOrder().firstOrNull { settings.isNetworkEnabled(it) }?.name
            }
            val primaryRewarded = primaryEnabled ?: settings.rewardedNetwork.ifBlank { AdNetworkType.ADMOB.name }
            val primaryInterstitial = primaryEnabled ?: settings.interstitialNetwork.ifBlank { AdNetworkType.ADMOB.name }
            val primaryBanner = primaryEnabled ?: settings.bannerNetwork.ifBlank { AdNetworkType.ADMOB.name }
            return linkedMapOf(
                AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                    key = AdPlacementKeys.WATCH_AD,
                    displayName = "Reward Video Ads",
                    category = "REWARD",
                    enabled = settings.rewardedEnabled,
                    network = primaryRewarded,
                    format = AdFormatType.REWARDED.name
                ),
                AdPlacementKeys.SCRATCH_CARD to AdPlacementConfig(
                    key = AdPlacementKeys.SCRATCH_CARD,
                    displayName = "Scratch Card Ads",
                    category = "REWARD",
                    enabled = settings.rewardedEnabled && (settings.screenPlacements["scratch"] ?: true),
                    network = primaryRewarded,
                    format = AdFormatType.REWARDED.name
                ),
                AdPlacementKeys.SPIN_WHEEL to AdPlacementConfig(
                    key = AdPlacementKeys.SPIN_WHEEL,
                    displayName = "Spin Wheel Ads",
                    category = "REWARD",
                    enabled = settings.rewardedEnabled && (settings.screenPlacements["spin"] ?: true),
                    network = primaryRewarded,
                    format = AdFormatType.REWARDED.name
                ),
                AdPlacementKeys.DAILY_REWARD to AdPlacementConfig(
                    key = AdPlacementKeys.DAILY_REWARD,
                    displayName = "Daily Reward Ads",
                    category = "REWARD",
                    enabled = settings.rewardedEnabled && (settings.screenPlacements["daily_reward"] ?: true),
                    network = primaryRewarded,
                    format = AdFormatType.REWARDED.name
                ),
                AdPlacementKeys.TASKS to AdPlacementConfig(
                    key = AdPlacementKeys.TASKS,
                    displayName = "Tasks Reward Ads",
                    category = "REWARD",
                    enabled = settings.rewardedEnabled && (settings.screenPlacements["tasks"] ?: true),
                    network = primaryRewarded,
                    format = AdFormatType.REWARDED.name
                ),
                AdPlacementKeys.APP_OPEN to AdPlacementConfig(
                    key = AdPlacementKeys.APP_OPEN,
                    displayName = "App Open Ads",
                    category = "REWARD",
                    enabled = settings.appOpenEnabled,
                    network = AdNetworkType.ADMOB.name,
                    format = AdFormatType.APP_OPEN.name,
                    adUnitId = settings.admobAppOpenUnitId,
                    frequencySeconds = settings.appOpenCooldownSeconds
                ),
                AdPlacementKeys.TIC_TAC_TOE to AdPlacementConfig(
                    key = AdPlacementKeys.TIC_TAC_TOE,
                    displayName = "Tic Tac Toe Ads",
                    category = "GAME",
                    enabled = settings.interstitialEnabled && (settings.screenPlacements["games"] ?: true),
                    network = primaryInterstitial,
                    format = AdFormatType.INTERSTITIAL.name,
                    frequencySeconds = settings.interstitialCooldownSeconds.coerceAtMost(30L)
                ),
                AdPlacementKeys.LUDO to AdPlacementConfig(
                    key = AdPlacementKeys.LUDO,
                    displayName = "Ludo Ads",
                    category = "GAME",
                    enabled = settings.interstitialEnabled && settings.ludoInterstitialEnabled && (settings.screenPlacements["ludo"] ?: true),
                    network = primaryInterstitial,
                    format = AdFormatType.INTERSTITIAL.name,
                    frequencySeconds = settings.interstitialCooldownSeconds
                ),
                AdPlacementKeys.QUIZ to AdPlacementConfig(
                    key = AdPlacementKeys.QUIZ,
                    displayName = "Quiz Ads",
                    category = "GAME",
                    enabled = settings.interstitialEnabled && (settings.screenPlacements["quiz"] ?: true),
                    network = primaryInterstitial,
                    format = AdFormatType.INTERSTITIAL.name,
                    frequencySeconds = settings.interstitialCooldownSeconds
                ),
                AdPlacementKeys.MINI_GAMES to AdPlacementConfig(
                    key = AdPlacementKeys.MINI_GAMES,
                    displayName = "Other Games Ads",
                    category = "GAME",
                    enabled = settings.interstitialEnabled && (settings.screenPlacements["games"] ?: true),
                    network = primaryInterstitial,
                    format = AdFormatType.INTERSTITIAL.name,
                    frequencySeconds = settings.interstitialCooldownSeconds
                ),
                AdPlacementKeys.DAILY_CHECKIN to AdPlacementConfig(
                    key = AdPlacementKeys.DAILY_CHECKIN,
                    displayName = "Daily Check-in Page",
                    category = "PAGE",
                    enabled = settings.bannerEnabled && settings.earnBannerEnabled,
                    network = primaryBanner,
                    format = AdFormatType.MEDIUM_RECTANGLE.name
                ),
                AdPlacementKeys.EARN to AdPlacementConfig(
                    key = AdPlacementKeys.EARN,
                    displayName = "Earn Page",
                    category = "PAGE",
                    enabled = settings.bannerEnabled && settings.earnBannerEnabled,
                    network = primaryBanner,
                    format = AdFormatType.BANNER.name
                ),
                AdPlacementKeys.GAME to AdPlacementConfig(
                    key = AdPlacementKeys.GAME,
                    displayName = "Game Page",
                    category = "PAGE",
                    enabled = settings.bannerEnabled && (settings.screenPlacements["games"] ?: true),
                    network = primaryBanner,
                    format = AdFormatType.BANNER.name
                ),
                AdPlacementKeys.HOME to AdPlacementConfig(
                    key = AdPlacementKeys.HOME,
                    displayName = "Home Page",
                    category = "PAGE",
                    enabled = settings.bannerEnabled && settings.homeBannerEnabled,
                    network = primaryBanner,
                    format = AdFormatType.BANNER.name
                ),
                AdPlacementKeys.WALLET to AdPlacementConfig(
                    key = AdPlacementKeys.WALLET,
                    displayName = "Wallet Page",
                    category = "PAGE",
                    enabled = false,
                    network = primaryBanner,
                    format = AdFormatType.BANNER.name
                )
            )
        }

        fun defaultScreenPlacements(): Map<String, Boolean> = mapOf(
            "home" to true,
            "earn" to true,
            "games" to true,
            "ludo" to true,
            "quiz" to true,
            "spin" to true,
            "scratch" to true,
            "tasks" to true,
            "wallet" to true
        )
    }
}

@Keep
@IgnoreExtraProperties
data class AdAnalyticsEvent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val network: String = AdNetworkType.ADMOB.name,
    val format: String = AdFormatType.REWARDED.name,
    val placement: String = "watch_ad",
    val eventType: String = AdAnalyticsEventType.REQUEST.name,
    val adUnitId: String = "",
    val errorCode: String = "",
    val errorMessage: String = "",
    val countryCode: String = "",
    val dateKey: String = "",
    val monthKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdRevenueReportEntry(
    @DocumentId val id: String = "",
    val dateKey: String = "",
    val monthKey: String = "",
    val network: String = AdNetworkType.ADMOB.name,
    val placement: String = "all",
    val format: String = AdFormatType.REWARDED.name,
    val countryCode: String = "ALL",
    val reportedImpressions: Long = 0L,
    val reportedEcpmUsd: Double = 0.0,
    val reportedRevenueUsd: Double = 0.0,
    val sourceLabel: String = "MANUAL_OR_NETWORK_REPORT",
    val note: String = "",
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Serializable
data class AdMobAppIdConfigPayload(
    val admobAppId: String = "",
    val updatedAtMillis: Long = 0L
)

object AdMobAppIdValidator {
    const val GOOGLE_TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    private val APP_ID_REGEX = Regex("^ca-app-pub-\\d{16}~\\d{10}$")

    fun normalize(raw: String): String = raw.trim()

    fun isValid(raw: String): Boolean = APP_ID_REGEX.matches(normalize(raw))

    fun isTestAppId(raw: String): Boolean = normalize(raw) == GOOGLE_TEST_APP_ID

    fun validateMessage(raw: String): String? {
        val clean = normalize(raw)
        if (clean.isBlank()) return "Enter your AdMob App ID (format: ca-app-pub-1234567890123456~1234567890)."
        if (clean.contains('/')) {
            return "That looks like an Ad Unit ID ('/'). Enter your App ID using '~' instead."
        }
        if (!APP_ID_REGEX.matches(clean)) {
            return "Invalid format. Expected ca-app-pub- followed by 16 digits, '~', and 10 digits."
        }
        return null
    }
}

@Serializable
data class AdCooldownTier(
    val id: String = "",
    val startAdNumber: Long = 1L,
    val endAdNumber: Long = 3L, // 0 or >= startAdNumber; 0 means open-ended (e.g. 7+)
    val rewardBcp: Long = 0L,   // 0 = fall back to base/segment reward
    val cooldownSeconds: Long = 30L,
    val enabled: Boolean = true
)

@Serializable
data class AdCooldownConfigPayload(
    val scratchCooldownEnabled: Boolean = true,
    val scratchTiers: List<AdCooldownTier> = defaultScratchTiers(),
    val spinCooldownEnabled: Boolean = true,
    val spinTiers: List<AdCooldownTier> = defaultSpinTiers(),
    val watchAdCooldownEnabled: Boolean = true,
    val watchAdTiers: List<AdCooldownTier> = defaultWatchAdTiers()
) {
    companion object {
        fun defaultScratchTiers(): List<AdCooldownTier> = listOf(
            AdCooldownTier("scr_t1", 1L, 3L, 15L, 15L, true),
            AdCooldownTier("scr_t2", 4L, 6L, 10L, 45L, true),
            AdCooldownTier("scr_t3", 7L, 0L, 5L, 90L, true)
        )

        fun defaultSpinTiers(): List<AdCooldownTier> = listOf(
            AdCooldownTier("spin_t1", 1L, 3L, 0L, 15L, true),
            AdCooldownTier("spin_t2", 4L, 6L, 0L, 45L, true),
            AdCooldownTier("spin_t3", 7L, 0L, 0L, 90L, true)
        )

        fun defaultWatchAdTiers(): List<AdCooldownTier> = listOf(
            AdCooldownTier("ad_t1", 1L, 3L, 20L, 20L, true),
            AdCooldownTier("ad_t2", 4L, 6L, 15L, 60L, true),
            AdCooldownTier("ad_t3", 7L, 0L, 10L, 120L, true)
        )
    }
}

@Serializable
data class LudoSettingsPayload(
    val contestModeEnabled: Boolean = true,
    val freePlayEnabled: Boolean = true,
    val entryFeesEnabled: Boolean = true,
    val twoPlayerEnabled: Boolean = true,
    val threePlayerEnabled: Boolean = true,
    val fourPlayerEnabled: Boolean = true,
    val defaultEntryFeeBcp: Long = 10L,
    val defaultWinRewardBcp: Long = 20L,
    val threePlayerWinRewardGp: Long = 30L,
    val fourPlayerWinRewardGp: Long = 40L,
    val dailyStarterGamePoints: Long = 25L,
    val extraTurnOnCapture: Boolean = true,
    val extraTurnOnSix: Boolean = true
)

@Serializable
data class GameContestConfig(
    val id: String = "",
    val title: String = "",
    val mode: String = LudoMode.TWO_PLAYER.name,
    val entryFeeBcp: Long = 0L,
    val winningPrizeBcp: Long = 20L,
    val winningChanceLabel: String = "Balanced",
    val winnerAdBonusBcp: Long = 10L,
    val rules: String = "Standard Ludo rules. Capture opponents on non-safe squares and finish all 4 tokens.",
    val enabled: Boolean = true,
    val displayOrder: Int = 0
)

@Serializable
data class GameContestsPayload(
    val contests: List<GameContestConfig> = defaultContests()
) {
    companion object {
        fun defaultContests(): List<GameContestConfig> = listOf(
            GameContestConfig(
                id = "contest_practice_2p",
                title = "Starter 2P Sprint",
                mode = LudoMode.TWO_PLAYER.name,
                entryFeeBcp = 0L,
                winningPrizeBcp = 15L,
                winningChanceLabel = "50% • Easy",
                winnerAdBonusBcp = 10L,
                rules = "Free 2-player match. Win 15 BCP Points and watch an optional ad for +10 bonus BCP.",
                enabled = true,
                displayOrder = 0
            ),
            GameContestConfig(
                id = "contest_clash_2p",
                title = "Campus Clash 2P",
                mode = LudoMode.TWO_PLAYER.name,
                entryFeeBcp = 10L,
                winningPrizeBcp = 20L,
                winningChanceLabel = "50% • Standard",
                winnerAdBonusBcp = 15L,
                rules = "Entry 10 BCP Points. Winner takes 20 BCP Points plus optional +15 Winner Ad Bonus.",
                enabled = true,
                displayOrder = 1
            ),
            GameContestConfig(
                id = "contest_triple_3p",
                title = "Triple Cup 3P",
                mode = LudoMode.THREE_PLAYER.name,
                entryFeeBcp = 15L,
                winningPrizeBcp = 40L,
                winningChanceLabel = "33% • Competitive",
                winnerAdBonusBcp = 20L,
                rules = "3 players battle on full board. First to bring all 4 tokens home wins 40 BCP Points.",
                enabled = true,
                displayOrder = 2
            ),
            GameContestConfig(
                id = "contest_royal_4p",
                title = "Grand Quad 4P",
                mode = LudoMode.FOUR_PLAYER.name,
                entryFeeBcp = 20L,
                winningPrizeBcp = 70L,
                winningChanceLabel = "25% • Pro",
                winnerAdBonusBcp = 25L,
                rules = "4-player championship table. Winner claims 70 BCP Points + optional Winner Ad Bonus.",
                enabled = true,
                displayOrder = 3
            )
        )
    }
}

@Serializable
data class ReferralLevelRule(
    val level: Int = 1,
    val rewardBcp: Long = 100L,
    val enabled: Boolean = true,
    val commissionPercent: Double = 0.0
)

@Serializable
data class ReferralSettingsPayload(
    val enabled: Boolean = true,
    val referrerRewardBcp: Long = 100L,
    val refereeRewardBcp: Long = 20L,
    val rewardWithdrawableEligible: Boolean = false,
    val maxReferralsPerUser: Long = 25L,
    val multiLevelEnabled: Boolean = true,
    val levels: List<ReferralLevelRule> = defaultLevels(),
    val eligibilityRuleNote: String = "New users only. Self-referrals and duplicate claims are blocked."
) {
    companion object {
        fun defaultLevels(): List<ReferralLevelRule> = listOf(
            ReferralLevelRule(1, 100L, true, 5.0),
            ReferralLevelRule(2, 50L, true, 2.0),
            ReferralLevelRule(3, 10L, true, 1.0)
        )
    }
}

@Serializable
data class RemoveAdsSettingsPayload(
    val enabled: Boolean = false,
    val unlockCostBcp: Long = 500L,
    val allowSelfUnlockWithBcp: Boolean = false,
    val featureDescription: String = ""
)

@Serializable
data class CmsPageConfig(
    val pageKey: String = "",
    val title: String = "",
    val heading: String = "",
    val description: String = "",
    val buttonLabel: String = "",
    val buttonVisible: Boolean = true,
    val bannerTitle: String = "",
    val bannerSubtitle: String = "",
    val enabled: Boolean = true
)

@Serializable
data class CustomCmsPage(
    val id: String = "",
    val title: String = "",
    val heading: String = "",
    val body: String = "",
    val buttonLabel: String = "Explore",
    val targetRoute: String = "earn",
    val showInNav: Boolean = true,
    val enabled: Boolean = true,
    val displayOrder: Int = 0
)

@Serializable
data class CmsFaqItem(
    val id: String = "",
    val question: String = "",
    val answer: String = ""
)

@Serializable
data class CmsConfigPayload(
    val pages: Map<String, CmsPageConfig> = defaultPages(),
    val customPages: List<CustomCmsPage> = emptyList(),
    val navOrder: List<String> = listOf("home", "earn", "ludo", "wallet", "profile"),
    val supportEmail: String = "support@bcparena.app",
    val supportSubtitle: String = "Need help with rewards, matches, or payouts? Send us a message.",
    val faqItems: List<CmsFaqItem> = defaultFaqs(),
    val termsText: String = "BCP Reward is a student rewards and skill-gaming platform. All earned points are tracked in your unified BCP Wallet and subject to fair-play verification.",
    val privacyText: String = "We store your Google account essentials, BCP Wallet history, task submissions, and match stats securely in Firebase."
) {
    companion object {
        fun defaultPages(): Map<String, CmsPageConfig> = linkedMapOf(
            "home" to CmsPageConfig(
                pageKey = "home",
                title = "Home",
                heading = "Student Rewards Hub",
                description = "Daily activities, Ludo contests, and unified BCP rewards.",
                buttonLabel = "Earn Now",
                buttonVisible = true,
                bannerTitle = "Daily Highlights",
                bannerSubtitle = "Check in daily and climb the leaderboard",
                enabled = true
            ),
            "earn" to CmsPageConfig(
                pageKey = "earn",
                title = "Earn",
                heading = "Earn BCP Points",
                description = "Check-in, Scratch, Spin, Watch Ads, and Tasks.",
                buttonLabel = "Start",
                buttonVisible = true,
                bannerTitle = "Daily Boosts",
                bannerSubtitle = "Complete activities to grow your BCP Wallet",
                enabled = true
            ),
            "ludo" to CmsPageConfig(
                pageKey = "ludo",
                title = "Game",
                heading = "Ludo Contests",
                description = "Play contests or practice matches to win BCP Points.",
                buttonLabel = "Play Now",
                buttonVisible = true,
                bannerTitle = "3D Ludo Tabletop",
                bannerSubtitle = "Win matches and claim bonus rewards",
                enabled = true
            ),
            "wallet" to CmsPageConfig(
                pageKey = "wallet",
                title = "Wallet",
                heading = "BCP Wallet",
                description = "One unified balance for all rewards, contests, and withdrawals.",
                buttonLabel = "Withdraw",
                buttonVisible = true,
                bannerTitle = "Wallet Ledger",
                bannerSubtitle = "All credits and payouts in one place",
                enabled = true
            ),
            "referral" to CmsPageConfig(
                pageKey = "referral",
                title = "Referral",
                heading = "Invite Friends",
                description = "Share your code and earn multi-level BCP bonuses.",
                buttonLabel = "Share Code",
                buttonVisible = true,
                bannerTitle = "Referral Rewards",
                bannerSubtitle = "Earn Level 1, 2, and 3 invite bonuses",
                enabled = true
            ),
            "tasks" to CmsPageConfig(
                pageKey = "tasks",
                title = "Tasks",
                heading = "Tasks & Missions",
                description = "Complete tasks for verified BCP rewards.",
                buttonLabel = "Submit Proof",
                buttonVisible = true,
                bannerTitle = "Open Tasks",
                bannerSubtitle = "Finish missions and submit proof for review",
                enabled = true
            ),
            "profile" to CmsPageConfig(
                pageKey = "profile",
                title = "Profile",
                heading = "Account",
                description = "Theme, alerts, support, and policies.",
                buttonLabel = "Support",
                buttonVisible = true,
                enabled = true
            )
        )

        fun defaultFaqs(): List<CmsFaqItem> = listOf(
            CmsFaqItem("faq1", "How does the BCP Wallet work?", "All rewards, tasks, referrals, and Ludo prizes go straight into your single unified BCP Wallet."),
            CmsFaqItem("faq2", "How do withdrawals work?", "Once you meet the minimum BCP requirement for an enabled payout method, submit a request from the Wallet tab."),
            CmsFaqItem("faq3", "How does Winner Ad Bonus work?", "After winning a Ludo match, watch one completed rewarded ad to claim extra BCP once per match.")
        )
    }
}

@Serializable
data class AppConfigPayload(
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "BCP Reward is undergoing scheduled upgrades. Please check back shortly.",
    val accentThemePreset: String = "OCEAN_BLUE",
    val checkinEnabled: Boolean = true,
    val scratchEnabled: Boolean = true,
    val spinEnabled: Boolean = true,
    val tasksEnabled: Boolean = true,
    val adsEnabled: Boolean = true,
    val withdrawalsEnabled: Boolean = true,
    val ludoEnabled: Boolean = true,
    val referralsEnabled: Boolean = true
)

object MiniGameKeys {
    const val TIC_TAC_TOE = "tic_tac_toe"
    const val ARCHERY_WORLD_TOUR = "archery_world_tour"
    const val TOWER_CRASH_3D = "tower_crash_3d"
    const val ELEMENT_BLOCKS = "element_blocks"
    const val QUIZ = "quiz"
}

@Serializable
data class MiniGameRule(
    val gameKey: String = "",
    val title: String = "",
    val subtitle: String = "",
    val enabled: Boolean = true,
    val rewardBcp: Long = 15L,
    val timeLimitSeconds: Long = 60L,
    val interstitialEnabled: Boolean = true,
    val rewardedAdEnabled: Boolean = true,
    val dailyRewardLimit: Long = 0L
)

@Serializable
data class MiniGamesConfigPayload(
    val games: List<MiniGameRule> = defaultGames()
) {
    fun ruleFor(gameKey: String): MiniGameRule {
        return games.firstOrNull { it.gameKey == gameKey }
            ?: defaultGames().firstOrNull { it.gameKey == gameKey }
            ?: MiniGameRule(gameKey = gameKey, title = gameKey)
    }

    companion object {
        fun defaultGames(): List<MiniGameRule> = listOf(
            MiniGameRule(
                gameKey = MiniGameKeys.TIC_TAC_TOE,
                title = "Tic Tac Toe",
                subtitle = "Classic 3x3 strategy vs AI • No time limit",
                enabled = true,
                rewardBcp = 15L,
                timeLimitSeconds = 0L,
                interstitialEnabled = true,
                rewardedAdEnabled = true,
                dailyRewardLimit = 0L
            ),
            MiniGameRule(
                gameKey = MiniGameKeys.ARCHERY_WORLD_TOUR,
                title = "Archery World Tour",
                subtitle = "Hit moving bullseye targets • 60s challenge",
                enabled = true,
                rewardBcp = 20L,
                timeLimitSeconds = 60L,
                interstitialEnabled = true,
                rewardedAdEnabled = true,
                dailyRewardLimit = 0L
            ),
            MiniGameRule(
                gameKey = MiniGameKeys.TOWER_CRASH_3D,
                title = "Tower Crash 3D",
                subtitle = "Precision 3D block stack & crash • 60s challenge",
                enabled = true,
                rewardBcp = 20L,
                timeLimitSeconds = 60L,
                interstitialEnabled = true,
                rewardedAdEnabled = true,
                dailyRewardLimit = 0L
            ),
            MiniGameRule(
                gameKey = MiniGameKeys.ELEMENT_BLOCKS,
                title = "Element Blocks",
                subtitle = "Fit puzzle pieces & clear lines • 60s challenge",
                enabled = true,
                rewardBcp = 20L,
                timeLimitSeconds = 60L,
                interstitialEnabled = true,
                rewardedAdEnabled = true,
                dailyRewardLimit = 0L
            ),
            MiniGameRule(
                gameKey = MiniGameKeys.QUIZ,
                title = "Quiz",
                subtitle = "Answer MCQs by category & earn BCP per question",
                enabled = true,
                rewardBcp = 10L,
                timeLimitSeconds = 0L,
                interstitialEnabled = true,
                rewardedAdEnabled = true,
                dailyRewardLimit = 0L
            )
        )
    }
}

@Serializable
data class QuizCategory(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val enabled: Boolean = true,
    val displayOrder: Int = 0
)

@Serializable
data class QuizQuestion(
    val id: String = "",
    val categoryId: String = "",
    val question: String = "",
    val options: List<String> = listOf("", "", "", ""),
    val correctIndex: Int = 0,
    val enabled: Boolean = true
)

@Serializable
data class QuizConfigPayload(
    val bannerEnabled: Boolean = true,
    val categories: List<QuizCategory> = defaultCategories(),
    val questions: List<QuizQuestion> = defaultQuestions()
) {
    companion object {
        fun defaultCategories(): List<QuizCategory> = listOf(
            QuizCategory("cat_gk", "GK", "General knowledge & world facts", true, 0),
            QuizCategory("cat_math", "Math", "Quick mental arithmetic & logic", true, 1),
            QuizCategory("cat_match", "Match", "Games, tournaments & sports trivia", true, 2)
        )

        fun defaultQuestions(): List<QuizQuestion> = listOf(
            QuizQuestion(
                id = "q_gk_1",
                categoryId = "cat_gk",
                question = "Which planet is known as the Red Planet?",
                options = listOf("Venus", "Mars", "Jupiter", "Saturn"),
                correctIndex = 1,
                enabled = true
            ),
            QuizQuestion(
                id = "q_gk_2",
                categoryId = "cat_gk",
                question = "What is the largest ocean on Earth?",
                options = listOf("Atlantic Ocean", "Indian Ocean", "Pacific Ocean", "Arctic Ocean"),
                correctIndex = 2,
                enabled = true
            ),
            QuizQuestion(
                id = "q_gk_3",
                categoryId = "cat_gk",
                question = "Which gas do plants absorb during photosynthesis?",
                options = listOf("Oxygen", "Carbon Dioxide", "Nitrogen", "Helium"),
                correctIndex = 1,
                enabled = true
            ),
            QuizQuestion(
                id = "q_math_1",
                categoryId = "cat_math",
                question = "What is 15 x 8?",
                options = listOf("110", "115", "120", "125"),
                correctIndex = 2,
                enabled = true
            ),
            QuizQuestion(
                id = "q_math_2",
                categoryId = "cat_math",
                question = "What is the square root of 144?",
                options = listOf("10", "11", "12", "14"),
                correctIndex = 2,
                enabled = true
            ),
            QuizQuestion(
                id = "q_math_3",
                categoryId = "cat_math",
                question = "If a triangle has angles 60° and 70°, what is the third angle?",
                options = listOf("40°", "50°", "60°", "80°"),
                correctIndex = 1,
                enabled = true
            ),
            QuizQuestion(
                id = "q_match_1",
                categoryId = "cat_match",
                question = "How many squares are on a standard chessboard?",
                options = listOf("48", "56", "64", "72"),
                correctIndex = 2,
                enabled = true
            ),
            QuizQuestion(
                id = "q_match_2",
                categoryId = "cat_match",
                question = "In standard Ludo, how many tokens does each player control?",
                options = listOf("2", "3", "4", "6"),
                correctIndex = 2,
                enabled = true
            )
        )
    }
}

data class HtmlGameConfig(
    @DocumentId val id: String = "",
    val title: String = "",
    val subtitle: String = "",
    val gameUrl: String = "",
    val imageUrl: String = "",
    val rewardBcp: Long = 15L,
    val timeLimitSeconds: Long = 60L,
    val enabled: Boolean = true,
    val interstitialEnabled: Boolean = true,
    val rewardedAdEnabled: Boolean = true,
    val displayOrder: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun miniGameKey(): String = "html_${id.trim()}"

    fun toMiniGameRule(): MiniGameRule = MiniGameRule(
        gameKey = miniGameKey(),
        title = title.ifBlank { "HTML Game" },
        subtitle = subtitle.ifBlank {
            if (timeLimitSeconds > 0L) "Play for ${timeLimitSeconds}s & watch ad to claim"
            else "Complete game & watch ad to claim"
        },
        enabled = enabled,
        rewardBcp = rewardBcp.coerceAtLeast(0L),
        timeLimitSeconds = timeLimitSeconds.coerceAtLeast(0L),
        interstitialEnabled = interstitialEnabled,
        rewardedAdEnabled = rewardedAdEnabled,
        dailyRewardLimit = 0L
    )
}

// --- BCP Arena Redesign: Champions, Task Compliance & Admin RBAC ---

@Keep
@IgnoreExtraProperties
data class ChampionMilestone(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val requiredTaskBcp: Long = 0L,
    val requiredDiamonds: Long = 0L,
    val bonusBcp: Long = 0L,
    val startAtMillis: Long = 0L,
    val endAtMillis: Long = 0L,
    val active: Boolean = true,
    val claimFrequency: String = "ONCE", // ONCE, DAILY, MONTHLY
    val eligibilityRuleNote: String = ""
)

data class ChampionProgressItem(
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

object TaskComplianceHelper {
    val COMPLIANT_CATEGORIES = listOf(
        "Education",
        "Research",
        "Feedback",
        "Content Review",
        "App Testing",
        "Community",
        "YouTube Video"
    )

    private val PROHIBITED_PATTERNS = listOf(
        Regex("\\b(fake|buy|paid|boost|artificial|bot)\\s+(followers?|subscribers?|subs|likes?|views?|comments?|watch\\s*time|watchtime)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(sub\\s*4\\s*sub|sub4sub|follow\\s*4\\s*follow|f4f|like\\s*4\\s*like|l4l|watch\\s*4\\s*watch|w4w)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(subscribe\\s+and\\s+(like|comment|screenshot)|must\\s+subscribe|like\\s+this\\s+video\\s+for\\s+(reward|points|bcp)|watch\\s+to\\s+earn\\s+view)\\b", RegexOption.IGNORE_CASE)
    )

    fun validateTaskText(title: String, description: String, instructions: String): String? {
        val combined = "$title\n$description\n$instructions"
        for (pattern in PROHIBITED_PATTERNS) {
            if (pattern.containsMatchIn(combined)) {
                return "Tasks cannot ask for fake followers, likes, subscribers, or artificial views. Please submit an educational, research, feedback, or content-review task."
            }
        }
        return null
    }

    fun extractYouTubeVideoId(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        val candidate = if (
            !trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true) &&
            Regex("^(www\\.|m\\.)?(youtube\\.com|youtube-nocookie\\.com|youtu\\.be)/", RegexOption.IGNORE_CASE)
                .containsMatchIn(trimmed)
        ) {
            "https://$trimmed"
        } else {
            trimmed
        }
        return try {
            val uri = java.net.URI(candidate)
            val scheme = (uri.scheme ?: "").lowercase()
            if (scheme != "http" && scheme != "https") return ""
            val host = (uri.host ?: "").lowercase().removePrefix("www.").removePrefix("m.")
            val path = uri.path ?: ""
            val query = uri.rawQuery ?: ""
            val id = when {
                host == "youtu.be" -> path.trimStart('/').substringBefore('/')
                host == "youtube.com" || host == "youtube-nocookie.com" -> when {
                    path == "/watch" -> query.split('&')
                        .firstOrNull { it.startsWith("v=") }
                        ?.removePrefix("v=")
                        .orEmpty()
                    path.startsWith("/embed/") -> path.removePrefix("/embed/").substringBefore('/')
                    path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
                    path.startsWith("/live/") -> path.removePrefix("/live/").substringBefore('/')
                    else -> ""
                }
                else -> ""
            }
            if (Regex("^[a-zA-Z0-9_-]{11}$").matches(id)) id else ""
        } catch (_: Exception) {
            ""
        }
    }

    fun privacyEnhancedEmbedUrl(videoId: String): String {
        val safe = videoId.trim()
        if (!Regex("^[a-zA-Z0-9_-]{11}$").matches(safe)) return ""
        return "https://www.youtube-nocookie.com/embed/$safe?rel=0&modestbranding=1&playsinline=1"
    }

    fun watchUrl(videoId: String): String {
        val safe = videoId.trim()
        if (!Regex("^[a-zA-Z0-9_-]{11}$").matches(safe)) return ""
        return "https://www.youtube.com/watch?v=$safe"
    }
}

data class TaskProofPolicy(
    val title: String,
    val guidance: String,
    val supportsScreenshot: Boolean,
    val supportsText: Boolean,
    val supportsReference: Boolean,
    val supportsUrl: Boolean,
    val defaultScreenshot: Boolean,
    val defaultText: Boolean,
    val defaultReference: Boolean,
    val defaultUrl: Boolean
)

object TaskProofPolicies {
    fun forCategory(category: String, isYoutubeTask: Boolean = false): TaskProofPolicy {
        val normalized = category.trim().lowercase()
        return when {
            isYoutubeTask || normalized.contains("youtube") -> TaskProofPolicy(
                title = "YouTube Video Verification Policy",
                guidance = "Only genuine, policy-compliant review or reflection proofs are accepted. Timers are never proof of a real view, and fake views, likes, or subscriptions are prohibited.",
                supportsScreenshot = false,
                supportsText = true,
                supportsReference = false,
                supportsUrl = false,
                defaultScreenshot = false,
                defaultText = true,
                defaultReference = false,
                defaultUrl = false
            )
            normalized.contains("social") || normalized.contains("community") -> TaskProofPolicy(
                title = "Social / Community Manual Proof",
                guidance = "Admin manually reviews submitted proof (screenshot, handle/reference, or link) and records approval or rejection reason.",
                supportsScreenshot = true,
                supportsText = true,
                supportsReference = true,
                supportsUrl = true,
                defaultScreenshot = true,
                defaultText = true,
                defaultReference = false,
                defaultUrl = false
            )
            normalized.contains("app") || normalized.contains("testing") -> TaskProofPolicy(
                title = "App Testing Proof",
                guidance = "Ask participants for constructive feedback notes and an optional screenshot or reference ID for Admin review.",
                supportsScreenshot = true,
                supportsText = true,
                supportsReference = true,
                supportsUrl = false,
                defaultScreenshot = true,
                defaultText = true,
                defaultReference = false,
                defaultUrl = false
            )
            normalized.contains("research") || normalized.contains("content") || normalized.contains("review") -> TaskProofPolicy(
                title = "Review / Research Proof",
                guidance = "Collect written summary notes or a supporting URL/reference for Admin verification.",
                supportsScreenshot = true,
                supportsText = true,
                supportsReference = true,
                supportsUrl = true,
                defaultScreenshot = false,
                defaultText = true,
                defaultReference = false,
                defaultUrl = true
            )
            else -> TaskProofPolicy(
                title = "Manual Proof Requirements",
                guidance = "Select the proof items participants must provide. All submissions are reviewed before reward claiming.",
                supportsScreenshot = true,
                supportsText = true,
                supportsReference = true,
                supportsUrl = true,
                defaultScreenshot = false,
                defaultText = true,
                defaultReference = false,
                defaultUrl = false
            )
        }
    }
}

enum class AdminPermissionArea {
    DASHBOARD, USERS, ADS, REWARDS, CONVERSION, TASKS, YOUTUBE, CHAMPIONS, WITHDRAW_RULES, WITHDRAW_PAYOUTS, AUDIT_LOGS, GAMES, RBAC
}

object AdminRbacHelper {
    fun canPerform(role: AdminRoleType, area: AdminPermissionArea): Boolean = when (role) {
        AdminRoleType.SUPER_ADMIN -> true
        AdminRoleType.MODERATOR -> area in setOf(
            AdminPermissionArea.DASHBOARD,
            AdminPermissionArea.USERS,
            AdminPermissionArea.TASKS,
            AdminPermissionArea.YOUTUBE,
            AdminPermissionArea.AUDIT_LOGS
        )
        AdminRoleType.FINANCE_ADMIN -> area in setOf(
            AdminPermissionArea.DASHBOARD,
            AdminPermissionArea.USERS,
            AdminPermissionArea.CONVERSION,
            AdminPermissionArea.CHAMPIONS,
            AdminPermissionArea.WITHDRAW_RULES,
            AdminPermissionArea.WITHDRAW_PAYOUTS,
            AdminPermissionArea.AUDIT_LOGS
        )
    }
}

@Serializable
enum class TaskCategoryProofMode(val defaultLabel: String) {
    SCREENSHOT("Screenshot"),
    AUTO_VIEW_60S("Automatic 60-second viewing requirement")
}

@Serializable
data class TaskCategoryConfig(
    val key: String = "",
    val name: String = "",
    val diamondRewardPerParticipant: Long = 20L,
    val rewardBcp: Long = 20L,
    val proofMode: String = TaskCategoryProofMode.SCREENSHOT.name,
    val proofRequirementLabel: String = "Screenshot",
    val iconKey: String = "task",
    val enabled: Boolean = true,
    val autoViewSeconds: Int = 0
) {
    fun isAutoView(): Boolean =
        key.equals("youtube_views", ignoreCase = true) ||
            proofMode.equals(TaskCategoryProofMode.AUTO_VIEW_60S.name, ignoreCase = true)

    fun displayProofLabel(): String =
        if (isAutoView()) {
            val sec = autoViewSeconds.coerceIn(15, 600).let { if (it <= 0) 60 else it }
            "Automatic $sec-second viewing requirement"
        } else {
            "Screenshot"
        }
}

@Serializable
data class TaskCategoriesConfigPayload(
    val categories: List<TaskCategoryConfig> = defaultCategories()
) {
    fun normalized(): TaskCategoriesConfigPayload {
        val defaults = defaultCategories()
        val byKey = mutableMapOf<String, TaskCategoryConfig>()
        categories.forEach { cat ->
            val k = cat.key.trim().lowercase()
            val n = cat.name.trim().lowercase()
            if (k.isNotEmpty()) byKey[k] = cat
            if (n.isNotEmpty()) byKey[n] = cat
        }
        val merged = defaults.map { def ->
            val ov = byKey[def.key] ?: byKey[def.name.lowercase()] ?: return@map def
            val isAuto = def.key == "youtube_views" ||
                ov.proofMode.equals(TaskCategoryProofMode.AUTO_VIEW_60S.name, ignoreCase = true)
            val sec = if (isAuto) ov.autoViewSeconds.takeIf { it in 15..600 } ?: 60 else 0
            def.copy(
                diamondRewardPerParticipant = ov.diamondRewardPerParticipant.coerceIn(1L, 10_000L),
                rewardBcp = ov.rewardBcp.coerceIn(1L, 500L),
                proofMode = if (isAuto) TaskCategoryProofMode.AUTO_VIEW_60S.name else TaskCategoryProofMode.SCREENSHOT.name,
                proofRequirementLabel = if (isAuto) "Automatic $sec-second viewing requirement" else "Screenshot",
                enabled = ov.enabled,
                autoViewSeconds = sec
            )
        }
        return TaskCategoriesConfigPayload(categories = merged)
    }

    fun resolve(categoryOrKey: String): TaskCategoryConfig? {
        val needle = categoryOrKey.trim().lowercase()
        if (needle.isEmpty()) return null
        return normalized().categories.firstOrNull {
            it.key.lowercase() == needle || it.name.lowercase() == needle
        }
    }

    companion object {
        fun defaultCategories(): List<TaskCategoryConfig> = listOf(
            TaskCategoryConfig(
                key = "telegram_channel_join",
                name = "Telegram Channel Join",
                diamondRewardPerParticipant = 20L,
                rewardBcp = 20L,
                proofMode = TaskCategoryProofMode.SCREENSHOT.name,
                proofRequirementLabel = "Screenshot",
                iconKey = "telegram",
                enabled = true,
                autoViewSeconds = 0
            ),
            TaskCategoryConfig(
                key = "telegram_post_reaction",
                name = "Telegram Post Reaction",
                diamondRewardPerParticipant = 10L,
                rewardBcp = 10L,
                proofMode = TaskCategoryProofMode.SCREENSHOT.name,
                proofRequirementLabel = "Screenshot",
                iconKey = "reaction",
                enabled = true,
                autoViewSeconds = 0
            ),
            TaskCategoryConfig(
                key = "youtube_subscribe",
                name = "YouTube Subscribe",
                diamondRewardPerParticipant = 30L,
                rewardBcp = 30L,
                proofMode = TaskCategoryProofMode.SCREENSHOT.name,
                proofRequirementLabel = "Screenshot",
                iconKey = "youtube_subscribe",
                enabled = true,
                autoViewSeconds = 0
            ),
            TaskCategoryConfig(
                key = "youtube_like",
                name = "YouTube Like",
                diamondRewardPerParticipant = 20L,
                rewardBcp = 20L,
                proofMode = TaskCategoryProofMode.SCREENSHOT.name,
                proofRequirementLabel = "Screenshot",
                iconKey = "youtube_like",
                enabled = true,
                autoViewSeconds = 0
            ),
            TaskCategoryConfig(
                key = "youtube_views",
                name = "YouTube Views",
                diamondRewardPerParticipant = 20L,
                rewardBcp = 20L,
                proofMode = TaskCategoryProofMode.AUTO_VIEW_60S.name,
                proofRequirementLabel = "Automatic 60-second viewing requirement",
                iconKey = "youtube_views",
                enabled = true,
                autoViewSeconds = 60
            ),
            TaskCategoryConfig(
                key = "instagram_followers",
                name = "Instagram Followers",
                diamondRewardPerParticipant = 30L,
                rewardBcp = 30L,
                proofMode = TaskCategoryProofMode.SCREENSHOT.name,
                proofRequirementLabel = "Screenshot",
                iconKey = "instagram_follow",
                enabled = true,
                autoViewSeconds = 0
            ),
            TaskCategoryConfig(
                key = "instagram_likes",
                name = "Instagram Likes",
                diamondRewardPerParticipant = 20L,
                rewardBcp = 20L,
                proofMode = TaskCategoryProofMode.SCREENSHOT.name,
                proofRequirementLabel = "Screenshot",
                iconKey = "instagram_like",
                enabled = true,
                autoViewSeconds = 0
            ),
            TaskCategoryConfig(
                key = "instagram_comment",
                name = "Instagram Comment",
                diamondRewardPerParticipant = 20L,
                rewardBcp = 20L,
                proofMode = TaskCategoryProofMode.SCREENSHOT.name,
                proofRequirementLabel = "Screenshot",
                iconKey = "instagram_comment",
                enabled = true,
                autoViewSeconds = 0
            )
        )
    }
}

enum class LeaderboardType(val apiKey: String, val label: String) {
    HIGH_BCP("HIGH_BCP", "Highest BCP"),
    MOST_REFER("MOST_REFER", "Most Refer"),
    TODAY_EARNING("TODAY_EARNING", "Today Most Earning")
}

data class LeaderboardItem(
    val rank: Int = 0,
    val userId: String = "",
    val displayName: String = "BCP Player",
    val photoUrl: String = "",
    val score: Long = 0L,
    val metricLabel: String = ""
)

