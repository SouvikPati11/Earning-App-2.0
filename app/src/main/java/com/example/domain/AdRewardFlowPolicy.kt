package com.example.domain

/**
 * Shared pure-Kotlin policy helpers for automatic server-verified dual rewards
 * (existing BCP Points + independent Diamond bonus) across all rewarded ad placements.
 */
object AdRewardFlowPolicy {

    const val BACKEND_NOT_CONFIGURED_MESSAGE =
        "Reward verification backend is not configured. Please try again later."

    /**
     * Fail-closed pre-check before starting a rewarded ad whose payout requires
     * trusted server-side verification. Prevents users from watching an entire
     * ad only to discover afterward that verification cannot run.
     */
    fun precheckRewardedAdStart(
        backendConfigured: Boolean,
        adsEnabled: Boolean,
        cooldownSecondsRemaining: Long = 0L
    ): Result<Unit> {
        if (!backendConfigured) {
            return Result.failure(IllegalStateException(BACKEND_NOT_CONFIGURED_MESSAGE))
        }
        if (!adsEnabled) {
            return Result.failure(IllegalStateException("Rewarded ads are paused — 0 BCP awarded."))
        }
        if (cooldownSecondsRemaining > 0L) {
            return Result.failure(
                IllegalStateException("Wait ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}")
            )
        }
        return Result.success(Unit)
    }

    /**
     * Formats a user-facing success message that always celebrates the verified
     * BCP credit and appends the Diamond bonus only when the server actually credited it.
     */
    fun formatDualCreditMessage(
        prefix: String = "Reward Successful!",
        rewardBcp: Long,
        diamondReward: Long = 0L
    ): String {
        val cleanBcp = rewardBcp.coerceAtLeast(0L)
        val cleanDiamonds = diamondReward.coerceAtLeast(0L)
        return if (cleanDiamonds > 0L) {
            val diamondLabel = if (cleanDiamonds == 1L) "Diamond" else "Diamonds"
            "$prefix +$cleanBcp BCP Points and +$cleanDiamonds $diamondLabel added to your wallet."
        } else {
            "$prefix +$cleanBcp BCP Points added to your wallet."
        }
    }

    /**
     * Pre-credit displays the configured Diamond bonus preview.
     * Post-credit displays ONLY the server-credited Diamond amount so a transient
     * Diamond failure or disabled config never falsely claims Diamonds were added
     * and never suppresses the verified BCP reward.
     */
    fun resolveDialogDiamondAmount(
        configuredDiamonds: Long,
        creditedDiamonds: Long?,
        isCredited: Boolean
    ): Long {
        return if (isCredited) {
            (creditedDiamonds ?: 0L).coerceAtLeast(0L)
        } else {
            configuredDiamonds.coerceAtLeast(0L)
        }
    }

    fun isDuplicateClaimId(processedIds: Set<String>, claimId: String): Boolean {
        val normalized = claimId.trim()
        return normalized.isNotEmpty() && normalized in processedIds
    }

    fun shouldAutoRetryPending(attempt: Int, maxAttempts: Int = 3): Boolean =
        attempt in 0 until maxAttempts
}
