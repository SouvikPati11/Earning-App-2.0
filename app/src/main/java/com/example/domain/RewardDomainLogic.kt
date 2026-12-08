package com.example.domain

import com.example.data.model.EarningTask
import com.example.data.model.LudoMode
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.RemoveAdsSettingsPayload
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskLifecycleStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TransactionSource
import kotlinx.serialization.json.Json
import java.util.Locale

object AdminAccessPolicy {
    const val BOOTSTRAP_ADMIN_EMAIL = "souvikpati22@gmail.com"

    fun isBootstrapAdminEmail(email: String?, isEmailVerified: Boolean): Boolean {
        if (!isEmailVerified || email.isNullOrBlank()) return false
        return email.trim().equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true)
    }

    fun isAuthorizedAdmin(
        email: String?,
        isEmailVerified: Boolean,
        roleActive: Boolean?
    ): Boolean {
        return isBootstrapAdminEmail(email, isEmailVerified) || (roleActive == true)
    }
}

object WalletLedgerPolicy {
    fun sanitizeKey(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)

    fun txDocId(idempotencyKey: String): String =
        "tx_${sanitizeKey(idempotencyKey)}"

    fun isWithdrawableAllowedForSource(
        source: TransactionSource,
        requestedWithdrawable: Boolean
    ): Boolean {
        return when (source) {
            TransactionSource.ADMOB_REWARD,
            TransactionSource.LUDO_MATCH,
            TransactionSource.GAME_POINTS_BONUS -> false
            else -> requestedWithdrawable
        }
    }

    fun validateAdminWalletAdjustment(
        amountBcp: Long,
        isCredit: Boolean,
        withdrawableEligible: Boolean,
        reason: String
    ): Result<Unit> {
        if (amountBcp <= 0L) {
            return Result.failure(IllegalArgumentException("Adjustment amount must be positive."))
        }
        val normalizedReason = reason.trim()
        if (normalizedReason.length < 3) {
            return Result.failure(IllegalArgumentException("Mandatory audit reason required (min 3 chars)."))
        }
        if (isCredit && withdrawableEligible) {
            val lower = normalizedReason.lowercase()
            val forbiddenTerms = listOf(
                "admob", "watch ad", "ad reward", "non-cashable", "noncashable",
                "convert ad", "game point", "ludo win", "ludo prize", "convert game"
            )
            if (forbiddenTerms.any { lower.contains(it) }) {
                return Result.failure(
                    IllegalStateException(
                        "Policy Violation: AdMob / Game Points / non-cashable rewards can never be converted or credited as withdrawable balance."
                    )
                )
            }
        }
        return Result.success(Unit)
    }
}

/**
 * Strict Separation Guarantee for Ludo Competitive Contests:
 * Game Points live in their own non-cashable pool and NEVER convert into withdrawable BCP.
 */
object GamePointsPolicy {
    fun isConversionToWithdrawableAllowed(): Boolean = false

    fun computeContestPrize(
        mode: LudoMode,
        entryGamePoints: Long,
        settings: LudoSettingsPayload
    ): Long {
        if (entryGamePoints <= 0L) {
            return when (mode) {
                LudoMode.TWO_PLAYER -> settings.defaultWinRewardBcp.coerceAtLeast(0L)
                LudoMode.THREE_PLAYER -> settings.threePlayerWinRewardGp.coerceAtLeast(0L)
                LudoMode.FOUR_PLAYER -> settings.fourPlayerWinRewardGp.coerceAtLeast(0L)
            }
        }
        val configuredForDefault = when (mode) {
            LudoMode.TWO_PLAYER -> settings.defaultWinRewardBcp
            LudoMode.THREE_PLAYER -> settings.threePlayerWinRewardGp
            LudoMode.FOUR_PLAYER -> settings.fourPlayerWinRewardGp
        }
        return if (entryGamePoints == settings.defaultEntryFeeBcp && configuredForDefault >= entryGamePoints) {
            configuredForDefault
        } else {
            entryGamePoints * mode.playerCount
        }
    }

    fun validateContestEntry(
        gamePointsBalance: Long,
        entryGamePoints: Long
    ): Result<Unit> {
        if (entryGamePoints < 0L) {
            return Result.failure(IllegalArgumentException("Contest entry cost cannot be negative."))
        }
        if (entryGamePoints > 0L && gamePointsBalance < entryGamePoints) {
            return Result.failure(
                IllegalStateException(
                    "Insufficient Game Points. Need $entryGamePoints GP, available $gamePointsBalance GP. Claim daily starter Game Points!"
                )
            )
        }
        return Result.success(Unit)
    }
}

object ReferralPolicy {
    fun normalizeCode(raw: String): String =
        raw.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9]"), "").take(20)

    fun validateReferralClaim(
        requesterUid: String,
        codeOwnerUid: String?,
        alreadyReferredBy: String?,
        referrerCount: Long,
        settings: ReferralSettingsPayload
    ): Result<Unit> {
        if (!settings.enabled) {
            return Result.failure(IllegalStateException("Referral program is currently paused by Admin."))
        }
        if (codeOwnerUid.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Referral code not found. Check the code and try again."))
        }
        if (codeOwnerUid == requesterUid) {
            return Result.failure(IllegalStateException("Self-referral is blocked. Share your code with a classmate!"))
        }
        if (!alreadyReferredBy.isNullOrBlank()) {
            return Result.failure(IllegalStateException("A referral code has already been applied to your account."))
        }
        if (settings.maxReferralsPerUser > 0L && referrerCount >= settings.maxReferralsPerUser) {
            return Result.failure(IllegalStateException("This referrer has reached the maximum invite cap."))
        }
        return Result.success(Unit)
    }
}

object AdGatePolicy {
    fun canCreditRewardedAction(
        requireRewardedAd: Boolean,
        verifiedClaimId: String?
    ): Result<Unit> {
        if (requireRewardedAd && verifiedClaimId.isNullOrBlank()) {
            return Result.failure(
                IllegalStateException("Complete the Rewarded Video Ad to unlock and claim this reward.")
            )
        }
        return Result.success(Unit)
    }

    fun canWatchRewardedAd(
        adsEnabled: Boolean,
        dailyLimit: Long,
        todayCount: Int,
        perUserTotalLimit: Long,
        totalCount: Int
    ): Result<Unit> {
        if (!adsEnabled) {
            return Result.failure(IllegalStateException("Watch Ad rewards are currently disabled by Admin."))
        }
        if (todayCount >= dailyLimit) {
            return Result.failure(IllegalStateException("Daily Watch Ad limit ($dailyLimit) reached."))
        }
        if (perUserTotalLimit > 0L && totalCount >= perUserTotalLimit) {
            return Result.failure(IllegalStateException("Lifetime Watch Ad cap ($perUserTotalLimit) reached."))
        }
        return Result.success(Unit)
    }
}

object RemoveAdsPolicy {
    fun shouldShowPassiveAds(
        placementEnabled: Boolean,
        userRemoveAdsUnlocked: Boolean
    ): Boolean = placementEnabled && !userRemoveAdsUnlocked

    fun validateUnlockPurchase(
        settings: RemoveAdsSettingsPayload,
        userUnlocked: Boolean,
        walletTotalBcp: Long
    ): Result<Unit> {
        if (userUnlocked) {
            return Result.failure(IllegalStateException("Ad-Free Experience is already active on your account."))
        }
        if (!settings.enabled || !settings.allowSelfUnlockWithBcp) {
            return Result.failure(IllegalStateException("Self-unlock with BCP is currently disabled by Admin."))
        }
        val cost = settings.unlockCostBcp.coerceAtLeast(1L)
        if (walletTotalBcp < cost) {
            return Result.failure(
                IllegalStateException("Insufficient BCP balance. Need $cost BCP (available: $walletTotalBcp BCP).")
            )
        }
        return Result.success(Unit)
    }
}

object RewardEngineLogic {
    fun computeCheckinStreakDay(lastStreakDay: Long?): Long =
        ((lastStreakDay ?: 0L).coerceAtLeast(0L) % 7L) + 1L

    fun computeCheckinReward(
        baseRewardBcp: Long,
        streakBonusBcp: Long,
        streakDay: Long,
        dailyBudgetBcp: Long
    ): Long {
        val base = baseRewardBcp.coerceIn(1L, 500L)
        val bonus = streakBonusBcp.coerceIn(0L, 100L)
        val day = streakDay.coerceIn(1L, 7L)
        val cap = dailyBudgetBcp.coerceAtLeast(base)
        return (base + (day - 1L) * bonus).coerceAtMost(cap)
    }

    fun canClaimCheckinToday(
        configEnabled: Boolean,
        dateKey: String,
        existingDateKeys: Collection<String>
    ): Result<Unit> {
        if (!configEnabled) {
            return Result.failure(IllegalStateException("Daily check-in is currently paused by Admin."))
        }
        if (existingDateKeys.any { it == dateKey }) {
            return Result.failure(IllegalStateException("Today's check-in has already been claimed."))
        }
        return Result.success(Unit)
    }

    fun canAttemptDailyFeature(
        featureLabel: String,
        enabled: Boolean,
        dailyLimit: Long,
        todayCount: Int,
        perUserTotalLimit: Long = 0L,
        totalCount: Int = 0
    ): Result<Unit> {
        if (!enabled) {
            return Result.failure(IllegalStateException("$featureLabel is currently disabled by Admin."))
        }
        if (todayCount >= dailyLimit) {
            return Result.failure(
                IllegalStateException("Daily $featureLabel limit ($dailyLimit) reached. Come back tomorrow!")
            )
        }
        if (perUserTotalLimit > 0L && totalCount >= perUserTotalLimit) {
            return Result.failure(
                IllegalStateException("Maximum per-user $featureLabel limit ($perUserTotalLimit) reached.")
            )
        }
        return Result.success(Unit)
    }

    fun parseScratchConfig(
        optionsJson: String?,
        json: Json = Json { ignoreUnknownKeys = true }
    ): ScratchConfigPayload {
        if (!optionsJson.isNullOrBlank()) {
            val trimmed = optionsJson.trim()
            if (trimmed.startsWith("{")) {
                try {
                    val cfg = json.decodeFromString<ScratchConfigPayload>(trimmed)
                    if (cfg.prizes.isNotEmpty()) return cfg
                } catch (_: Exception) {
                }
            }
            if (trimmed.startsWith("[")) {
                try {
                    val list = json.decodeFromString<List<Long>>(trimmed)
                    if (list.isNotEmpty()) return ScratchConfigPayload(prizes = list, revealBeforeClaim = true)
                } catch (_: Exception) {
                }
            }
        }
        return ScratchConfigPayload()
    }
}

object TaskFilterLogic {
    fun classifyTaskStatus(
        taskId: String,
        submissions: List<TaskSubmission>
    ): TaskLifecycleStatus {
        val matching = submissions.filter { it.taskId == taskId }
        if (matching.isEmpty()) return TaskLifecycleStatus.AVAILABLE
        if (matching.any { it.status == SubmissionStatus.APPROVED.name }) {
            return TaskLifecycleStatus.COMPLETED
        }
        if (matching.any { it.status == SubmissionStatus.PENDING.name }) {
            return TaskLifecycleStatus.PENDING
        }
        if (matching.any { it.status == SubmissionStatus.REJECTED.name }) {
            return TaskLifecycleStatus.REJECTED
        }
        return TaskLifecycleStatus.AVAILABLE
    }

    fun canSubmitTask(
        task: EarningTask,
        existingSubmissions: List<TaskSubmission>
    ): Result<Unit> {
        if (!task.active) {
            return Result.failure(IllegalStateException("This task is no longer active."))
        }
        return when (classifyTaskStatus(task.id, existingSubmissions)) {
            TaskLifecycleStatus.COMPLETED, TaskLifecycleStatus.APPROVED ->
                Result.failure(IllegalStateException("You have already completed and earned rewards for this task."))
            TaskLifecycleStatus.PENDING ->
                Result.failure(IllegalStateException("A submission for this task is already under review."))
            TaskLifecycleStatus.AVAILABLE, TaskLifecycleStatus.REJECTED ->
                Result.success(Unit)
        }
    }
}
