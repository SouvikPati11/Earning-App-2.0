package com.example

import com.example.data.model.AccountStatus
import com.example.data.model.AdClaimRecord
import com.example.data.model.AdMobAppIdValidator
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.BcpWallet
import com.example.data.model.GlobalAdMode
import com.example.data.model.SubmissionStatus
import com.example.data.model.SupportRequest
import com.example.data.model.SupportStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionType
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalStatus
import com.example.domain.AdminDateFilter
import com.example.domain.AdminStatsCalculator
import com.example.domain.HtmlGamePolicy
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

class AdminStatsLogicTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun ts(year: Int, month1Based: Int, day: Int, hour: Int = 12, minute: Int = 0): Timestamp {
        val cal = Calendar.getInstance(utc).apply {
            set(year, month1Based - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return Timestamp(Date(cal.timeInMillis))
    }

    @Test
    fun dateRanges_areAccurateAcrossAllSixFilters() {
        // Fixed reference time: 2026-06-15 15:30:00 UTC
        val now = ts(2026, 6, 15, 15, 30).toDate().time

        val oneDay = AdminStatsCalculator.dateRangeFor(AdminDateFilter.ONE_DAY, now, utc)
        assertEquals(ts(2026, 6, 15, 0, 0).toDate().time, oneDay.startInclusive)
        assertEquals(now, oneDay.endInclusive)

        val sevenDays = AdminStatsCalculator.dateRangeFor(AdminDateFilter.SEVEN_DAYS, now, utc)
        assertEquals(ts(2026, 6, 9, 0, 0).toDate().time, sevenDays.startInclusive)
        assertEquals(now, sevenDays.endInclusive)

        val currentMonth = AdminStatsCalculator.dateRangeFor(AdminDateFilter.CURRENT_MONTH, now, utc)
        assertEquals(ts(2026, 6, 1, 0, 0).toDate().time, currentMonth.startInclusive)
        assertEquals(now, currentMonth.endInclusive)

        val oneMonth = AdminStatsCalculator.dateRangeFor(AdminDateFilter.ONE_MONTH, now, utc)
        assertEquals(ts(2026, 5, 17, 0, 0).toDate().time, oneMonth.startInclusive)
        assertEquals(now, oneMonth.endInclusive)

        val lastMonth = AdminStatsCalculator.dateRangeFor(AdminDateFilter.LAST_MONTH, now, utc)
        assertEquals(ts(2026, 5, 1, 0, 0).toDate().time, lastMonth.startInclusive)
        val expectedEnd = Calendar.getInstance(utc).apply {
            set(2026, Calendar.MAY, 31, 23, 59, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
        assertEquals(expectedEnd, lastMonth.endInclusive)

        val lifetime = AdminStatsCalculator.dateRangeFor(AdminDateFilter.LIFETIME, now, utc)
        assertNull(lifetime.startInclusive)
        assertNull(lifetime.endInclusive)
    }

    @Test
    fun computeStats_aggregatesUsersWalletsWithdrawalsAndRewardAdsCorrectly() {
        val now = ts(2026, 6, 15, 15, 30).toDate().time

        val users = listOf(
            UserProfile(id = "u1", accountStatus = AccountStatus.ACTIVE.name, createdAt = ts(2026, 6, 15, 9)),
            UserProfile(id = "u2", accountStatus = AccountStatus.ACTIVE.name, createdAt = ts(2026, 6, 10, 10)),
            UserProfile(id = "u3", accountStatus = AccountStatus.SUSPENDED.name, createdAt = ts(2026, 5, 20, 8)),
            UserProfile(id = "u4", accountStatus = AccountStatus.ACTIVE.name, createdAt = ts(2026, 4, 2, 12))
        )

        val wallets = mapOf(
            "u1" to BcpWallet(userId = "u1", totalBalance = 250L),
            "u2" to BcpWallet(userId = "u2", totalBalance = 500L),
            "u3" to BcpWallet(userId = "u3", totalBalance = 100L)
        )

        val withdrawals = listOf(
            WithdrawalRequest(id = "w1", amountBcp = 200L, status = WithdrawalStatus.PAID.name, createdAt = ts(2026, 6, 14), paidAt = ts(2026, 6, 15, 10)),
            WithdrawalRequest(id = "w2", amountBcp = 150L, status = WithdrawalStatus.PENDING.name, createdAt = ts(2026, 6, 15, 11)),
            WithdrawalRequest(id = "w3", amountBcp = 300L, status = WithdrawalStatus.PAID.name, createdAt = ts(2026, 5, 5), paidAt = ts(2026, 5, 6)),
            WithdrawalRequest(id = "w4", amountBcp = 50L, status = WithdrawalStatus.REJECTED.name, createdAt = ts(2026, 6, 12))
        )

        val transactions = listOf(
            WalletTransaction(id = "t1", source = TransactionSource.ADMOB_REWARD.name, type = TransactionType.CREDIT.name, amount = 10L, createdAt = ts(2026, 6, 15, 8)),
            WalletTransaction(id = "t2", source = TransactionSource.UNITY_AD_REWARD.name, type = TransactionType.CREDIT.name, amount = 15L, createdAt = ts(2026, 6, 11, 14)),
            WalletTransaction(id = "t3", source = TransactionSource.WINNER_AD_BONUS.name, type = TransactionType.CREDIT.name, amount = 25L, createdAt = ts(2026, 5, 25, 18)),
            WalletTransaction(id = "t4", source = TransactionSource.ADMOB_REWARD.name, type = TransactionType.REVERSAL.name, amount = 10L, createdAt = ts(2026, 6, 15, 9)),
            WalletTransaction(id = "t5", source = TransactionSource.DAILY_CHECKIN.name, type = TransactionType.CREDIT.name, amount = 20L, createdAt = ts(2026, 6, 15, 9))
        )

        val lifetime = AdminStatsCalculator.compute(
            filter = AdminDateFilter.LIFETIME,
            users = users,
            wallets = wallets,
            withdrawals = withdrawals,
            transactions = transactions,
            nowMillis = now,
            timeZone = utc
        )
        assertEquals(4, lifetime.totalUsers)
        assertEquals(3, lifetime.activeUsers)
        assertEquals(850L, lifetime.totalBcpAvailable)
        assertEquals(500L, lifetime.totalBcpWithdrawn)
        assertEquals(4, lifetime.totalWithdrawals)
        assertEquals(2, lifetime.paidWithdrawals)
        assertEquals(1, lifetime.pendingWithdrawals)
        assertEquals(3, lifetime.totalRewardAdsWatched)
        assertEquals(50L, lifetime.totalRewardAdsBcp)

        val today = AdminStatsCalculator.compute(
            filter = AdminDateFilter.ONE_DAY,
            users = users,
            wallets = wallets,
            withdrawals = withdrawals,
            transactions = transactions,
            nowMillis = now,
            timeZone = utc
        )
        assertEquals(1, today.totalUsers)
        assertEquals(1, today.activeUsers)
        assertEquals(850L, today.totalBcpAvailable)
        assertEquals(200L, today.totalBcpWithdrawn)
        assertEquals(1, today.totalWithdrawals)
        assertEquals(1, today.totalRewardAdsWatched)
        assertEquals(10L, today.totalRewardAdsBcp)

        val lastMonth = AdminStatsCalculator.compute(
            filter = AdminDateFilter.LAST_MONTH,
            users = users,
            wallets = wallets,
            withdrawals = withdrawals,
            transactions = transactions,
            nowMillis = now,
            timeZone = utc
        )
        assertEquals(1, lastMonth.totalUsers)
        assertEquals(300L, lastMonth.totalBcpWithdrawn)
        assertEquals(1, lastMonth.totalWithdrawals)
        assertEquals(1, lastMonth.totalRewardAdsWatched)
        assertEquals(25L, lastMonth.totalRewardAdsBcp)
    }

    @Test
    fun computeStats_countsAllUniqueRewardedAdPlacementsAndPendingQueues() {
        val now = ts(2026, 6, 15, 15, 30).toDate().time

        val users = listOf(
            UserProfile(id = "u1", accountStatus = AccountStatus.ACTIVE.name, createdAt = ts(2026, 6, 15, 9)),
            UserProfile(id = "u2", accountStatus = AccountStatus.SUSPENDED.name, createdAt = ts(2026, 6, 15, 10))
        )
        val support = listOf(
            SupportRequest(id = "s1", status = SupportStatus.OPEN.name, createdAt = ts(2026, 6, 15, 10)),
            SupportRequest(id = "s2", status = SupportStatus.IN_PROGRESS.name, createdAt = ts(2026, 6, 14, 10)),
            SupportRequest(id = "s3", status = SupportStatus.RESOLVED.name, createdAt = ts(2026, 6, 15, 10)),
            SupportRequest(id = "s4", status = SupportStatus.CLOSED.name, createdAt = ts(2026, 6, 15, 10))
        )
        val submissions = listOf(
            TaskSubmission(id = "sub1", status = SubmissionStatus.PENDING.name, createdAt = ts(2026, 6, 15, 10)),
            TaskSubmission(id = "sub2", status = SubmissionStatus.PENDING.name, createdAt = ts(2026, 6, 13, 10)),
            TaskSubmission(id = "sub3", status = SubmissionStatus.APPROVED.name, createdAt = ts(2026, 6, 15, 10))
        )
        val adClaims = listOf(
            AdClaimRecord(id = "p1", userId = "u1", claimId = "c_checkin", featureKey = "daily_checkin", rewardBcp = 5L, createdAt = ts(2026, 6, 15, 8)),
            AdClaimRecord(id = "p2", userId = "u1", claimId = "c_scratch", featureKey = "scratch_card", rewardBcp = 10L, createdAt = ts(2026, 6, 15, 9)),
            AdClaimRecord(id = "p3", userId = "u1", claimId = "c_spin", featureKey = "spin_wheel", rewardBcp = 15L, createdAt = ts(2026, 6, 15, 10)),
            AdClaimRecord(id = "p4", userId = "u1", claimId = "c_watch", featureKey = "watch_ad", rewardBcp = 20L, createdAt = ts(2026, 6, 15, 11)),
            AdClaimRecord(id = "p5", userId = "u1", claimId = "c_game", featureKey = "mini_game", rewardBcp = 25L, createdAt = ts(2026, 6, 15, 12)),
            AdClaimRecord(id = "p6", userId = "u1", claimId = "c_quiz", featureKey = "quiz", rewardBcp = 12L, createdAt = ts(2026, 6, 15, 13)),
            AdClaimRecord(id = "p7", userId = "u1", claimId = "c_win", featureKey = "winner_ad_bonus", rewardBcp = 18L, createdAt = ts(2026, 6, 15, 14)),
            // Duplicate event must NOT be double counted
            AdClaimRecord(id = "p8", userId = "u1", claimId = "c_scratch", featureKey = "scratch_card", rewardBcp = 10L, createdAt = ts(2026, 6, 15, 9)),
            // Non-rewarded entries must NOT be counted
            AdClaimRecord(id = "p9", userId = "u1", claimId = "c_banner", featureKey = "banner", rewardBcp = 0L, createdAt = ts(2026, 6, 15, 10)),
            AdClaimRecord(id = "p10", userId = "u1", claimId = "c_inter", featureKey = "interstitial", rewardBcp = 0L, createdAt = ts(2026, 6, 15, 10))
        )

        val stats = AdminStatsCalculator.compute(
            filter = AdminDateFilter.LIFETIME,
            users = users,
            wallets = emptyMap(),
            withdrawals = emptyList(),
            transactions = emptyList(),
            adClaims = adClaims,
            supportRequests = support,
            submissions = submissions,
            nowMillis = now,
            timeZone = utc
        )
        assertEquals(1, stats.activeUsers)
        assertEquals(2, stats.pendingSupportTickets)
        assertEquals(2, stats.pendingTasks)
        assertEquals(7, stats.totalRewardAdsWatched)
        assertEquals(105L, stats.totalRewardAdsBcp)
    }

    @Test
    fun globalAdMode_enforcesSingleStrictNetworkAndTestFlagAcrossAllFormats() {
        val base = AdMobSettingsPayload(
            bannerNetwork = AdNetworkType.ADMOB.name,
            interstitialNetwork = AdNetworkType.UNITY.name,
            rewardedNetwork = AdNetworkType.ADMOB.name,
            admobTestMode = false,
            unityTestMode = true
        )

        val unityTest = base.withGlobalAdMode(GlobalAdMode.UNITY_TEST)
        assertEquals(GlobalAdMode.UNITY_TEST, unityTest.effectiveAdMode())
        assertEquals(AdNetworkType.UNITY, unityTest.bannerNetworkEnum())
        assertEquals(AdNetworkType.UNITY, unityTest.interstitialNetworkEnum())
        assertEquals(AdNetworkType.UNITY, unityTest.rewardedNetworkEnum())
        assertTrue(unityTest.isTestModeActive())

        val admobReal = unityTest.withGlobalAdMode(GlobalAdMode.ADMOB_REAL)
        assertEquals(GlobalAdMode.ADMOB_REAL, admobReal.effectiveAdMode())
        assertEquals(AdNetworkType.ADMOB, admobReal.bannerNetworkEnum())
        assertEquals(AdNetworkType.ADMOB, admobReal.interstitialNetworkEnum())
        assertEquals(AdNetworkType.ADMOB, admobReal.rewardedNetworkEnum())
        assertFalse(admobReal.isTestModeActive())

        val legacyUnityReal = AdMobSettingsPayload(
            activeAdMode = "",
            rewardedNetwork = AdNetworkType.UNITY.name,
            unityTestMode = false
        )
        assertEquals(GlobalAdMode.UNITY_REAL, legacyUnityReal.effectiveAdMode())

        val legacyAdmobTest = AdMobSettingsPayload(
            activeAdMode = "",
            rewardedNetwork = AdNetworkType.ADMOB.name,
            admobTestMode = true
        )
        assertEquals(GlobalAdMode.ADMOB_TEST, legacyAdmobTest.effectiveAdMode())
    }

    @Test
    fun htmlGameUrlNormalization_handlesMissingSchemeAndBlocksUnsafeSchemes() {
        assertEquals("https://play.example.com/game", HtmlGamePolicy.normalizeGameUrl("  play.example.com/game  "))
        assertTrue(HtmlGamePolicy.isValidHttpUrl(HtmlGamePolicy.normalizeGameUrl("play.example.com/game")))
        assertEquals("http://example.com/g", HtmlGamePolicy.normalizeGameUrl("http://example.com/g"))
        assertEquals("javascript:alert(1)", HtmlGamePolicy.normalizeGameUrl("javascript:alert(1)"))
        assertFalse(HtmlGamePolicy.isValidHttpUrl(HtmlGamePolicy.normalizeGameUrl("javascript:alert(1)")))
        assertFalse(HtmlGamePolicy.isValidHttpUrl(HtmlGamePolicy.normalizeGameUrl("file:///etc/passwd")))
    }

    @Test
    fun adMobAppIdValidator_validatesProductionFormatAndFlagsTestOrUnitIds() {
        val prodId = "ca-app-pub-1234567890123456~9876543210"
        assertTrue(AdMobAppIdValidator.isValid(prodId))
        assertFalse(AdMobAppIdValidator.isTestAppId(prodId))
        assertNull(AdMobAppIdValidator.validateMessage(prodId))

        val testId = AdMobAppIdValidator.GOOGLE_TEST_APP_ID
        assertTrue(AdMobAppIdValidator.isValid(testId))
        assertTrue(AdMobAppIdValidator.isTestAppId(testId))

        // Reject ad unit ID pasted instead of App ID
        assertFalse(AdMobAppIdValidator.isValid("ca-app-pub-1234567890123456/9876543210"))
        assertTrue(AdMobAppIdValidator.validateMessage("ca-app-pub-1234567890123456/9876543210")?.contains("Unit ID") == true)

        // Reject blank & malformed IDs
        assertFalse(AdMobAppIdValidator.isValid(""))
        assertFalse(AdMobAppIdValidator.isValid("ca-app-pub-123~456"))
        assertFalse(AdMobAppIdValidator.isValid("invalid"))
    }

    @Test
    fun defaultPlacementConfigs_prefersAdMobOverStaleUnityPriorityOrder() {
        val defaults = AdMobSettingsPayload()
        assertEquals(listOf("ADMOB", "UNITY", "META"), defaults.priorityOrder)
        assertEquals(
            AdNetworkType.ADMOB.name,
            defaults.placementConfigFor(com.example.data.model.AdPlacementKeys.WATCH_AD).network
        )

        val staleUnityFirst = AdMobSettingsPayload(
            activeAdMode = GlobalAdMode.ADMOB_TEST.name,
            priorityOrder = listOf("UNITY", "ADMOB", "META"),
            admobEnabled = true,
            unityEnabled = true,
            admobTestMode = true
        )
        assertEquals(
            AdNetworkType.ADMOB.name,
            staleUnityFirst.placementConfigFor(com.example.data.model.AdPlacementKeys.WATCH_AD).network
        )

        val switchedToAdmobReal = staleUnityFirst.withGlobalAdMode(GlobalAdMode.ADMOB_REAL)
        assertEquals(AdNetworkType.ADMOB.name, switchedToAdmobReal.priorityOrder.first())
        assertEquals(
            AdNetworkType.ADMOB.name,
            switchedToAdmobReal.placementConfigFor(com.example.data.model.AdPlacementKeys.WATCH_AD).network
        )
    }
}
