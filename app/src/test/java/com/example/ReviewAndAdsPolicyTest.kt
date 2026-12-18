package com.example

import com.example.data.model.AdAnalyticsEvent
import com.example.data.model.AdAnalyticsEventType
import com.example.data.model.AdFormatType
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdRevenueReportEntry
import com.example.domain.AdAnalyticsCalculator
import com.example.domain.AdminDateFilter
import com.example.domain.AdsWaterfallPolicy
import com.example.domain.ReviewEligibilityPolicy
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class ReviewAndAdsPolicyTest {

    @Test
    fun `ReviewEligibilityPolicy enforces safe route, 2-day age or withdrawal priority, dialog guard, and 7-day cooldown`() {
        val now = 10_000_000_000L
        val twoDaysAgo = now - ReviewEligibilityPolicy.MIN_INSTALL_AGE_MILLIS
        val oneDayAgo = now - (ReviewEligibilityPolicy.MIN_INSTALL_AGE_MILLIS / 2L)

        // Eligible after 2 days on home route with no dialog/loading/cooldown
        assertTrue(
            ReviewEligibilityPolicy.isEligible(
                firstSeenAtMillis = twoDaysAgo,
                nowMillis = now,
                lastPromptAtMillis = 0L,
                withdrawalPendingPriority = false,
                currentRoute = "home",
                isAnyDialogOpen = false,
                isBusyLoading = false
            )
        )

        // Blocked if less than 2 days and no withdrawal priority
        assertFalse(
            ReviewEligibilityPolicy.isEligible(
                firstSeenAtMillis = oneDayAgo,
                nowMillis = now,
                lastPromptAtMillis = 0L,
                withdrawalPendingPriority = false,
                currentRoute = "home",
                isAnyDialogOpen = false,
                isBusyLoading = false
            )
        )

        // Allowed if withdrawal pending priority even before 2 days
        assertTrue(
            ReviewEligibilityPolicy.isEligible(
                firstSeenAtMillis = oneDayAgo,
                nowMillis = now,
                lastPromptAtMillis = 0L,
                withdrawalPendingPriority = true,
                currentRoute = "home",
                isAnyDialogOpen = false,
                isBusyLoading = false
            )
        )

        // Blocked on unsafe route, dialog open, busy loading, or within 7-day cooldown
        assertFalse(
            ReviewEligibilityPolicy.isEligible(
                firstSeenAtMillis = twoDaysAgo,
                nowMillis = now,
                lastPromptAtMillis = 0L,
                withdrawalPendingPriority = true,
                currentRoute = "ludo",
                isAnyDialogOpen = false,
                isBusyLoading = false
            )
        )
        assertFalse(
            ReviewEligibilityPolicy.isEligible(
                firstSeenAtMillis = twoDaysAgo,
                nowMillis = now,
                lastPromptAtMillis = 0L,
                withdrawalPendingPriority = true,
                currentRoute = "home",
                isAnyDialogOpen = true,
                isBusyLoading = false
            )
        )
        assertFalse(
            ReviewEligibilityPolicy.isEligible(
                firstSeenAtMillis = twoDaysAgo,
                nowMillis = now,
                lastPromptAtMillis = now - (ReviewEligibilityPolicy.COOLDOWN_MILLIS - 1000L),
                withdrawalPendingPriority = true,
                currentRoute = "home",
                isAnyDialogOpen = false,
                isBusyLoading = false
            )
        )
    }

    @Test
    fun `AdsWaterfallPolicy enforces AdMob, Meta and Unity cash-reward gates, Remove-Ads passive exclusion, and backoff`() {
        val unapprovedSettings = AdMobSettingsPayload(
            adsEnabled = true,
            unityEnabled = true,
            admobEnabled = true,
            metaEnabled = true,
            admobTestMode = true,
            metaPlacementRewarded = "meta_rew_1",
            metaPlacementBanner = "meta_ban_1",
            admobCashRewardPolicyApproved = false,
            unityCashRewardPolicyApproved = false,
            metaCashRewardPolicyApproved = false,
            priorityOrder = listOf("META", "UNITY", "ADMOB"),
            fallbackEnabled = true
        )

        // Default / unapproved: zero rewarded ad networks are activated for cash-convertible BCP rewards
        assertTrue(
            AdsWaterfallPolicy.eligibleNetworksFor(
                format = AdFormatType.REWARDED,
                screenKey = "scratch",
                settings = unapprovedSettings,
                isCashRewardPlacement = true,
                userRemoveAdsUnlocked = false
            ).isEmpty()
        )

        // Only AdMob approved -> only AdMob eligible
        assertEquals(
            listOf(AdNetworkType.ADMOB),
            AdsWaterfallPolicy.eligibleNetworksFor(
                format = AdFormatType.REWARDED,
                screenKey = "scratch",
                settings = unapprovedSettings.copy(admobCashRewardPolicyApproved = true),
                isCashRewardPlacement = true,
                userRemoveAdsUnlocked = false
            )
        )

        // Once AdMob, Unity & Meta cash-reward policy flags approved, full waterfall order applies
        val approvedOrder = AdsWaterfallPolicy.eligibleNetworksFor(
            format = AdFormatType.REWARDED,
            screenKey = "scratch",
            settings = unapprovedSettings.copy(
                admobCashRewardPolicyApproved = true,
                unityCashRewardPolicyApproved = true,
                metaCashRewardPolicyApproved = true
            ),
            isCashRewardPlacement = true,
            userRemoveAdsUnlocked = false
        )
        assertEquals(listOf(AdNetworkType.META, AdNetworkType.UNITY, AdNetworkType.ADMOB), approvedOrder)

        // Remove-Ads unlocked hides passive formats (banner/interstitial/app open) but keeps policy-approved rewarded
        assertTrue(
            AdsWaterfallPolicy.eligibleNetworksFor(
                format = AdFormatType.BANNER,
                screenKey = "home",
                settings = unapprovedSettings,
                userRemoveAdsUnlocked = true
            ).isEmpty()
        )
        assertTrue(
            AdsWaterfallPolicy.eligibleNetworksFor(
                format = AdFormatType.REWARDED,
                screenKey = "watch_ad",
                settings = unapprovedSettings.copy(admobCashRewardPolicyApproved = true),
                isCashRewardPlacement = true,
                userRemoveAdsUnlocked = true
            ).isNotEmpty()
        )

        // Exponential backoff bounded to 30_000 ms
        assertEquals(2000L, AdsWaterfallPolicy.computeBackoffDelayMs(attemptIndex = 0, baseDelaySeconds = 2L))
        assertEquals(4000L, AdsWaterfallPolicy.computeBackoffDelayMs(attemptIndex = 1, baseDelaySeconds = 2L))
        assertEquals(8000L, AdsWaterfallPolicy.computeBackoffDelayMs(attemptIndex = 2, baseDelaySeconds = 2L))
        assertEquals(30_000L, AdsWaterfallPolicy.computeBackoffDelayMs(attemptIndex = 4, baseDelaySeconds = 10L))
    }

    @Test
    fun `AdAnalyticsCalculator computes funnel rates and manual reported revenue summary`() {
        val nowTs = Timestamp(Date(System.currentTimeMillis() - 60_000L))
        val events = listOf(
            AdAnalyticsEvent(id = "e1", network = "UNITY", format = "REWARDED", placement = "scratch", eventType = AdAnalyticsEventType.REQUEST.name, countryCode = "IN", createdAt = nowTs),
            AdAnalyticsEvent(id = "e2", network = "UNITY", format = "REWARDED", placement = "scratch", eventType = AdAnalyticsEventType.LOAD.name, countryCode = "IN", createdAt = nowTs),
            AdAnalyticsEvent(id = "e3", network = "UNITY", format = "REWARDED", placement = "scratch", eventType = AdAnalyticsEventType.IMPRESSION.name, countryCode = "IN", createdAt = nowTs),
            AdAnalyticsEvent(id = "e4", network = "UNITY", format = "REWARDED", placement = "scratch", eventType = AdAnalyticsEventType.COMPLETE.name, countryCode = "IN", createdAt = nowTs),
            AdAnalyticsEvent(id = "e5", network = "ADMOB", format = "BANNER", placement = "home", eventType = AdAnalyticsEventType.REQUEST.name, countryCode = "US", createdAt = nowTs),
            AdAnalyticsEvent(id = "e6", network = "ADMOB", format = "BANNER", placement = "home", eventType = AdAnalyticsEventType.FAILURE.name, countryCode = "US", createdAt = nowTs)
        )

        val summary = AdAnalyticsCalculator.compute(AdminDateFilter.ONE_DAY, events)
        assertEquals(2, summary.totalRequests)
        assertEquals(1, summary.totalLoads)
        assertEquals(1, summary.totalImpressions)
        assertEquals(1, summary.totalCompletions)
        assertEquals(1, summary.totalFailures)
        assertEquals(50.0, summary.fillRatePercent, 0.01)
        assertEquals(100.0, summary.showRatePercent, 0.01)
        assertEquals(100.0, summary.completionRatePercent, 0.01)
        assertEquals(50.0, summary.failureRatePercent, 0.01)
        assertEquals(2, summary.byNetwork.size)
        assertEquals(2, summary.byCountry.size)

        val revSummary = AdAnalyticsCalculator.summarizeReportedRevenue(
            listOf(
                AdRevenueReportEntry(id = "r1", reportedImpressions = 1000L, reportedEcpmUsd = 2.5, reportedRevenueUsd = 2.50),
                AdRevenueReportEntry(id = "r2", reportedImpressions = 3000L, reportedEcpmUsd = 5.0, reportedRevenueUsd = 15.00)
            )
        )
        assertEquals(4000L, revSummary.totalReportedImpressions)
        assertEquals(17.50, revSummary.totalReportedRevenueUsd, 0.001)
        assertEquals(4.375, revSummary.weightedAverageEcpmUsd, 0.001)
        assertEquals(2, revSummary.entryCount)
    }
}
