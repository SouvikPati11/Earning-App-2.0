package com.example.domain

import com.example.data.model.Campaign

/**
 * Pure helper to determine whether a Firestore campaign should be shown on the Home page.
 * Hides inactive, not-yet-started, and expired campaigns.
 */
object CampaignVisibilityHelper {
    fun isCurrentlyActive(campaign: Campaign, nowMs: Long): Boolean {
        if (!campaign.active) return false
        if (campaign.title.isBlank()) return false
        if (campaign.startAtMillis > 0L && nowMs < campaign.startAtMillis) return false
        if (campaign.endAtMillis > 0L && nowMs > campaign.endAtMillis) return false
        return true
    }

    fun filterActive(campaigns: List<Campaign>, nowMs: Long): List<Campaign> =
        campaigns
            .filter { isCurrentlyActive(it, nowMs) }
            .sortedWith(
                compareBy<Campaign> { if (it.endAtMillis > 0L) 0 else 1 }
                    .thenBy { it.endAtMillis }
                    .thenByDescending { it.updatedAt?.toDate()?.time ?: 0L }
            )
}
