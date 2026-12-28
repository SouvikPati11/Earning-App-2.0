package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.serialization.Serializable

/**
 * Independent non-withdrawable Diamond utility currency wallet.
 * Exclusively earned via verified rewarded ads and used solely to create tasks.
 * Never converted into BCP Points, cash, or transfers.
 */
@Keep
@IgnoreExtraProperties
data class DiamondWallet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val balance: Long = 0L,
    val lockedBalance: Long = 0L,
    val totalEarned: Long = 0L,
    val totalSpent: Long = 0L,
    val totalRefunded: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun safeBalance(): Long = balance.coerceAtLeast(0L)
    fun safeLockedBalance(): Long = lockedBalance.coerceAtLeast(0L)
    fun canAfford(feeDiamonds: Long): Boolean = feeDiamonds > 0L && safeBalance() >= feeDiamonds
    fun remainingAfter(feeDiamonds: Long): Long = (safeBalance() - feeDiamonds.coerceAtLeast(0L)).coerceAtLeast(0L)
}

/**
 * Server-authoritative Diamond ledger entry (CREDIT / DEBIT / REFUND).
 */
@Keep
@IgnoreExtraProperties
data class DiamondLedgerEntry(
    @DocumentId val id: String = "",
    val transactionId: String = "",
    val userId: String = "",
    val type: String = "CREDIT",
    val amount: Long = 0L,
    val source: String = "",
    val referenceId: String = "",
    val description: String = "",
    val status: String = "COMPLETED",
    val balanceAfter: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class DiamondPlacementMeta(
    val key: String,
    val label: String,
    val defaultReward: Long
)

@Serializable
data class DiamondConfigPayload(
    val enabled: Boolean = true,
    val taskCreationFeeDiamonds: Long = 50L,
    val defaultTaskRewardBcp: Long = 20L,
    val rewardByPlacement: Map<String, Long> = defaultRewardMap(),
    val conversionEnabled: Boolean = true,
    val conversionRateDiamondsPerBcp: Double = 2.0,
    val minConversionBcp: Long = 10L,
    val maxConversionBcp: Long = 100_000L
) {
    fun rewardFor(placementKey: String): Long {
        val normalized = placementKey.trim().lowercase()
        val defaults = defaultRewardMap()
        val defaultAmt = defaults[normalized] ?: 0L
        if (defaultAmt <= 0L) return 0L
        val configured = rewardByPlacement[normalized] ?: 0L
        return (if (configured > 0L) configured else defaultAmt).coerceIn(0L, 10_000L)
    }

    fun previewConversionDiamonds(amountBcp: Long): Long {
        if (!conversionEnabled || amountBcp <= 0L || conversionRateDiamondsPerBcp <= 0.0) return 0L
        return (amountBcp * conversionRateDiamondsPerBcp).toLong().coerceAtLeast(0L)
    }

    fun normalized(): DiamondConfigPayload {
        val merged = LinkedHashMap<String, Long>()
        for (def in eligiblePlacements) {
            val raw = rewardByPlacement[def.key] ?: 0L
            merged[def.key] = (if (raw > 0L) raw else def.defaultReward).coerceIn(1L, 10_000L)
        }
        val minConv = minConversionBcp.coerceIn(1L, 100_000L)
        return copy(
            enabled = true,
            taskCreationFeeDiamonds = taskCreationFeeDiamonds.coerceIn(1L, 100_000L),
            defaultTaskRewardBcp = defaultTaskRewardBcp.coerceIn(1L, 500L),
            rewardByPlacement = merged,
            conversionRateDiamondsPerBcp = conversionRateDiamondsPerBcp.takeIf { it > 0.0 }?.coerceAtMost(1000.0) ?: 2.0,
            minConversionBcp = minConv,
            maxConversionBcp = maxConversionBcp.coerceIn(minConv, 1_000_000L)
        )
    }

    companion object {
        val eligiblePlacements: List<DiamondPlacementMeta> = listOf(
            DiamondPlacementMeta("watch_ad", "Watch Ad", 10L),
            DiamondPlacementMeta("scratch_card", "Scratch Card", 5L),
            DiamondPlacementMeta("spin_wheel", "Spin Wheel", 5L),
            DiamondPlacementMeta("daily_checkin", "Daily Check-in", 5L),
            DiamondPlacementMeta("mini_game", "Mini-Game Bonus", 5L),
            DiamondPlacementMeta("quiz", "Quiz Reward", 3L),
            DiamondPlacementMeta("winner_ad_bonus", "Ludo Winner Ad Bonus", 10L),
            DiamondPlacementMeta("task_claim", "Task Reward Claim", 5L)
        )

        fun defaultRewardMap(): Map<String, Long> =
            eligiblePlacements.associate { it.key to it.defaultReward }
    }
}
