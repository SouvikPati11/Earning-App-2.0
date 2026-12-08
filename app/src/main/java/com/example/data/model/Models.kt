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
enum class TransactionType {
    CREDIT, DEBIT, REVERSAL, ADJUSTMENT,
    WITHDRAWAL_RESERVE, WITHDRAWAL_RELEASE, WITHDRAWAL_PAID,
    LUDO_ENTRY, LUDO_REWARD,
    GAME_POINTS_CREDIT, GAME_POINTS_DEBIT
}
enum class TransactionSource {
    DAILY_CHECKIN, SCRATCH_CARD, SPIN_WHEEL, TASK_REWARD,
    ADMOB_REWARD, WITHDRAWAL, LUDO_MATCH, ADMIN_ADJUSTMENT, CAMPAIGN,
    REFERRAL_BONUS, REMOVE_ADS, GAME_POINTS_BONUS
}
enum class TransactionStatus { PENDING, COMPLETED, REVERSED, FAILED }
enum class SubmissionStatus { PENDING, APPROVED, REJECTED }
enum class TaskLifecycleStatus { AVAILABLE, PENDING, APPROVED, REJECTED, COMPLETED }
enum class WithdrawalMethod { UPI, IMPS, BINANCE, USDT, GIFT_CARD }
enum class WithdrawalStatus {
    REQUESTED, PENDING, UNDER_REVIEW, APPROVED, PAID, REJECTED, CANCELLED, FAILED
}
enum class NotificationCategory {
    TASK_APPROVED, TASK_REJECTED, REWARD_CREDITED,
    WITHDRAWAL_SUBMITTED, WITHDRAWAL_APPROVED, WITHDRAWAL_REJECTED, WITHDRAWAL_PAID,
    DAILY_REMINDER, NEW_TASK, ANNOUNCEMENT, LUDO_INVITE, MATCH_UPDATE, ADMIN_ANNOUNCEMENT
}
enum class LudoMode(val playerCount: Int, val label: String) {
    TWO_PLAYER(2, "2 Players"),
    THREE_PLAYER(3, "3 Players"),
    FOUR_PLAYER(4, "4 Players")
}
enum class LudoVisibility { PUBLIC, PRIVATE }
enum class LudoRoomStatus { WAITING, ACTIVE, FINISHED, CANCELLED }
enum class SupportStatus { OPEN, IN_PROGRESS, RESOLVED, CLOSED }

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val fcmToken: String = "",
    val referralCode: String = "",
    val referredBy: String = "",
    val referredByCode: String = "",
    val referralCount: Long = 0L,
    val removeAdsUnlocked: Boolean = false,
    val accountStatus: String = AccountStatus.ACTIVE.name,
    val ludoWins: Long = 0L,
    val ludoMatchesPlayed: Long = 0L,
    val totalBcpEarned: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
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
    val adminReason: String = "",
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
    val requiresReference: Boolean = false,
    val requiresUrl: Boolean = false,
    val externalUrl: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TaskSubmission(
    @DocumentId val id: String = "",
    val userId: String = "",
    val taskId: String = "",
    val taskTitle: String = "",
    val rewardBcp: Long = 0L,
    val withdrawableEligible: Boolean = true,
    val answerText: String = "",
    val referenceNumber: String = "",
    val proofUrl: String = "",
    val status: String = SubmissionStatus.PENDING.name,
    val reviewNote: String = "",
    val reviewedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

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
    val adUnitId: String = "",
    val rewardBcp: Long = 0L,
    val withdrawableEligible: Boolean = false,
    val idempotencyKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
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
    val exchangeRateAtRequest: Double = 0.1,
    val currencyCode: String = "INR",
    val estimatedPayoutAmount: Double = 0.0,
    val paymentDetails: String = "",
    val status: String = WithdrawalStatus.REQUESTED.name,
    val paymentReference: String = "",
    val adminNote: String = "",
    val idempotencyKey: String = "",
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
    val hostUserId: String = "",
    val mode: String = LudoMode.TWO_PLAYER.name,
    val visibility: String = LudoVisibility.PUBLIC.name,
    val entryFeeBcp: Long = 0L,
    val rewardBcp: Long = 0L,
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
    val playerUids: List<String> = emptyList(),
    val winnerUserId: String = "",
    val winnerName: String = "",
    val mode: String = LudoMode.TWO_PLAYER.name,
    val entryFeeBcp: Long = 0L,
    val rewardBcp: Long = 0L,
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
    val sponsorName: String = "",
    val budgetBcp: Long = 0L,
    val rewardPerUserBcp: Long = 0L,
    val withdrawableEligible: Boolean = true,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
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
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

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
    val label: String,
    val rewardBcp: Long,
    val probabilityPercent: Double,
    val colorHex: Long = 0xFF00C882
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
    val hint: String
)

@Serializable
data class WithdrawalSettingsPayload(
    val methods: List<PaymentMethodRule> = defaultMethods()
) {
    companion object {
        fun defaultMethods(): List<PaymentMethodRule> = listOf(
            PaymentMethodRule("UPI", "UPI Instant", true, "Verified INR UPI payout rail", "INR", 0.10, 2.0, 500, 50000, "Enter UPI ID (e.g., name@upi)"),
            PaymentMethodRule("IMPS", "IMPS / Bank Transfer", false, "Disabled pending banking KYC & tax compliance", "INR", 0.10, 3.0, 1000, 100000, "Account No + IFSC"),
            PaymentMethodRule("BINANCE", "Binance Pay", false, "Disabled pending regional crypto compliance check", "USDT", 0.0012, 1.5, 1000, 100000, "Binance Pay ID"),
            PaymentMethodRule("USDT", "USDT (TRC20/BEP20)", false, "Disabled pending regulatory compliance review", "USDT", 0.0012, 2.0, 2000, 100000, "USDT Wallet Address"),
            PaymentMethodRule("GIFT_CARD", "Digital Gift Voucher", true, "Verified digital voucher redemption", "INR", 0.10, 0.0, 500, 25000, "Delivery Email")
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

@Serializable
data class AdMobSettingsPayload(
    val adsEnabled: Boolean = true,
    val bannerEnabled: Boolean = true,
    val homeBannerEnabled: Boolean = true,
    val earnBannerEnabled: Boolean = true,
    val interstitialEnabled: Boolean = true,
    val ludoInterstitialEnabled: Boolean = true,
    val rewardedUnitId: String = "",
    val bannerUnitId: String = "",
    val interstitialUnitId: String = "",
    val rewardBcpPerAd: Long = 20L,
    val dailyAdLimit: Long = 5L,
    val perUserTotalAdLimit: Long = 0L
)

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
data class ReferralSettingsPayload(
    val enabled: Boolean = true,
    val referrerRewardBcp: Long = 30L,
    val refereeRewardBcp: Long = 20L,
    val rewardWithdrawableEligible: Boolean = false,
    val maxReferralsPerUser: Long = 25L
)

@Serializable
data class RemoveAdsSettingsPayload(
    val enabled: Boolean = true,
    val unlockCostBcp: Long = 500L,
    val allowSelfUnlockWithBcp: Boolean = true,
    val featureDescription: String = "Removes passive Banner & Interstitial ads across BCP Arena. Rewarded Video bonuses remain optional."
)

@Serializable
data class ScratchConfigPayload(
    val prizes: List<Long> = listOf(5L, 10L, 15L, 20L, 25L, 50L),
    val revealBeforeClaim: Boolean = true
)

@Serializable
data class AppConfigPayload(
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "BCP Arena is undergoing scheduled upgrades. Please check back shortly.",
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


