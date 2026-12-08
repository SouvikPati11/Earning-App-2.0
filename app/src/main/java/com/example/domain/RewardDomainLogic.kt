package com.example.domain

import com.example.data.model.EarningTask
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskLifecycleStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TransactionSource
import kotlinx.serialization.json.Json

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
            TransactionSource.ADMOB_REWARD -> false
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
            val forbiddenTerms = listOf("admob", "watch ad", "ad reward", "non-cashable", "noncashable", "convert ad")
            if (forbiddenTerms.any { lower.contains(it) }) {
                return Result.failure(
                    IllegalStateException(
                        "Policy Violation: AdMob / non-cashable rewards can never be converted or credited as withdrawable balance."
                    )
                )
            }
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
        todayCount: Int
    ): Result<Unit> {
        if (!enabled) {
            return Result.failure(IllegalStateException("$featureLabel is currently disabled by Admin."))
        }
        if (todayCount >= dailyLimit) {
            return Result.failure(
                IllegalStateException("Daily $featureLabel limit ($dailyLimit) reached. Come back tomorrow!")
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
