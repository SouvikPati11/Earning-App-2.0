package com.example

import com.example.core.AnalyticsManager
import com.example.data.model.AdFormatType
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdPlacementConfig
import com.example.data.model.AdPlacementKeys
import com.example.data.model.SubmissionStatus
import com.example.data.model.SupportRequest
import com.example.data.model.SupportStatus
import com.example.data.model.TaskLifecycleStatus
import com.example.data.model.TaskSubmission
import com.example.domain.AdminDateFilter
import com.example.domain.AdminStatsCalculator
import com.example.domain.AdsWaterfallPolicy
import com.example.domain.DateRangeMillis
import com.example.domain.TaskFilterLogic
import com.example.domain.WithdrawalPolicy
import com.example.notifications.NotificationPolicy
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

class FeatureUpdateV110Test {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun ts(year: Int, month1Based: Int, day: Int, hour: Int = 12, minute: Int = 0): Timestamp {
        val cal = Calendar.getInstance(utc).apply {
            set(year, month1Based - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return Timestamp(Date(cal.timeInMillis))
    }

    @Test
    fun `task lifecycle distinguishes PENDING, APPROVED awaiting claim, and CLAIMED`() {
        val taskId = "t_101"
        assertEquals(
            TaskLifecycleStatus.PENDING,
            TaskFilterLogic.classifyTaskStatus(taskId, listOf(TaskSubmission(id = "s1", taskId = taskId, status = SubmissionStatus.PENDING.name)))
        )
        assertEquals(
            TaskLifecycleStatus.APPROVED,
            TaskFilterLogic.classifyTaskStatus(taskId, listOf(TaskSubmission(id = "s2", taskId = taskId, status = SubmissionStatus.APPROVED.name)))
        )
        assertEquals(
            TaskLifecycleStatus.COMPLETED,
            TaskFilterLogic.classifyTaskStatus(taskId, listOf(TaskSubmission(id = "s3", taskId = taskId, status = SubmissionStatus.CLAIMED.name)))
        )
    }

    @Test
    fun `withdrawal breakdown applies flat fees accurately for UPI and Binance`() {
        val upi = WithdrawalPolicy.calculateBreakdown(
            amountBcp = 100L,
            exchangeRatePerBcp = 0.10,
            feePercent = 0.0,
            currencyCode = "INR",
            fixedFeeBcp = 1L
        )
        assertEquals(1L, upi.feeBcp)
        assertEquals(99L, upi.netBcp)
        assertEquals(9.9, upi.finalPayable, 0.001)

        val binance = WithdrawalPolicy.calculateBreakdown(
            amountBcp = 10_000L,
            exchangeRatePerBcp = 0.0001,
            feePercent = 0.0,
            currencyCode = "USD",
            fixedFeeBcp = 500L
        )
        assertEquals(500L, binance.feeBcp)
        assertEquals(9_500L, binance.netBcp)
        assertEquals(0.95, binance.finalPayable, 0.0001)
    }

    @Test
    fun `daily withdrawal limit enforces pause toggle, global caps, and per-method caps`() {
        assertTrue(
            WithdrawalPolicy.checkDailyWithdrawalLimit(
                amountBcp = 500L,
                usedCountToday = 0,
                usedBcpToday = 0L,
                dailyEligibilityEnabled = false,
                globalDailyLimitCount = 5,
                globalDailyLimitBcp = 5000L
            ).isFailure
        )
        assertTrue(
            WithdrawalPolicy.checkDailyWithdrawalLimit(
                amountBcp = 200L,
                usedCountToday = 2,
                usedBcpToday = 400L,
                dailyEligibilityEnabled = true,
                globalDailyLimitCount = 5,
                globalDailyLimitBcp = 5000L,
                methodDailyLimitCount = 2,
                methodDailyLimitBcp = 1000L
            ).isFailure
        )
        assertTrue(
            WithdrawalPolicy.checkDailyWithdrawalLimit(
                amountBcp = 700L,
                usedCountToday = 1,
                usedBcpToday = 500L,
                dailyEligibilityEnabled = true,
                globalDailyLimitCount = 5,
                globalDailyLimitBcp = 1000L
            ).isFailure
        )
        assertTrue(
            WithdrawalPolicy.checkDailyWithdrawalLimit(
                amountBcp = 300L,
                usedCountToday = 1,
                usedBcpToday = 500L,
                dailyEligibilityEnabled = true,
                globalDailyLimitCount = 5,
                globalDailyLimitBcp = 1000L
            ).isSuccess
        )
    }

    @Test
    fun `admin date filters compute Yesterday, Custom range boundaries, and Lifetime accurately`() {
        val now = ts(2026, 6, 15, 14, 0).toDate().time

        val yesterday = AdminStatsCalculator.dateRangeFor(AdminDateFilter.YESTERDAY, now, utc)
        assertEquals(ts(2026, 6, 14, 0, 0).toDate().time, yesterday.startInclusive)
        val expectedYEnd = Calendar.getInstance(utc).apply {
            set(2026, Calendar.JUNE, 14, 23, 59, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
        assertEquals(expectedYEnd, yesterday.endInclusive)

        val customInput = DateRangeMillis(
            startInclusive = ts(2026, 6, 5, 18, 0).toDate().time,
            endInclusive = ts(2026, 6, 2, 7, 0).toDate().time
        )
        val custom = AdminStatsCalculator.dateRangeFor(AdminDateFilter.CUSTOM, now, utc, customInput)
        assertEquals(ts(2026, 6, 2, 0, 0).toDate().time, custom.startInclusive)
        val expectedCEnd = Calendar.getInstance(utc).apply {
            set(2026, Calendar.JUNE, 5, 23, 59, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
        assertEquals(expectedCEnd, custom.endInclusive)

        val lifetime = AdminStatsCalculator.dateRangeFor(AdminDateFilter.LIFETIME, now, utc)
        assertNull(lifetime.startInclusive)
        assertNull(lifetime.endInclusive)
    }

    @Test
    fun `analytics sanitizer strips PII, balances, payment details, tokens, and ad identifiers`() {
        val dirty = mapOf(
            "screen_name" to "wallet",
            "method" to "UPI",
            "balance_bcp" to 5000L,
            "upi_id" to "alice@okaxis",
            "bank_account" to "123456789012",
            "binance_address" to "0x1234567890abcdef1234567890",
            "user_email" to "alice@example.com",
            "fcm_token" to "secret_token",
            "ad_unit_id" to "ca-app-pub-123/456",
            "safe_note_value" to "contact me at bob@example.com",
            "result" to "success",
            "retry_count" to 2
        )
        val clean = AnalyticsManager.sanitizeParams(dirty)
        assertEquals("wallet", clean["screen_name"])
        assertEquals("UPI", clean["method"])
        assertEquals("success", clean["result"])
        assertEquals(2L, clean["retry_count"])
        assertFalse(clean.containsKey("balance_bcp"))
        assertFalse(clean.containsKey("upi_id"))
        assertFalse(clean.containsKey("bank_account"))
        assertFalse(clean.containsKey("binance_address"))
        assertFalse(clean.containsKey("user_email"))
        assertFalse(clean.containsKey("fcm_token"))
        assertFalse(clean.containsKey("ad_unit_id"))
        assertFalse(clean.containsKey("safe_note_value"))
    }

    @Test
    fun `ads waterfall forces test mode in debug while preserving cash-reward policy gating`() {
        val realSettings = AdMobSettingsPayload(
            adsEnabled = true,
            rewardedEnabled = true,
            admobEnabled = true,
            admobTestMode = false,
            unityEnabled = true,
            unityTestMode = false,
            unityGameId = "1234567",
            unityRewardedPlacement = "Rewarded_Android",
            metaEnabled = true,
            metaTestMode = false,
            metaPlacementRewarded = "meta_rew_1",
            admobCashRewardPolicyApproved = true,
            unityCashRewardPolicyApproved = true,
            metaCashRewardPolicyApproved = false,
            placementConfigs = mapOf(
                AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                    key = AdPlacementKeys.WATCH_AD,
                    format = AdFormatType.REWARDED.name,
                    network = AdNetworkType.META.name,
                    enabled = true
                )
            )
        )
        val candidates = AdsWaterfallPolicy.resolvePlacementCandidates(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = realSettings,
            isCashRewardPlacement = true,
            forceTestMode = true
        )
        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.all { it.useTestMode })
        assertFalse(candidates.any { it.network == AdNetworkType.META })
        assertTrue(candidates.any { it.network == AdNetworkType.ADMOB })
    }

    @Test
    fun `notification policy routes 6 channels, allowlists deep links, deduplicates, and masks PII`() {
        assertEquals(NotificationPolicy.CHANNEL_WITHDRAWALS, NotificationPolicy.resolveChannelId("WITHDRAWAL_UPDATE", ""))
        assertEquals(NotificationPolicy.CHANNEL_TASKS, NotificationPolicy.resolveChannelId("TASK_APPROVED", ""))
        assertEquals(NotificationPolicy.CHANNEL_SUPPORT, NotificationPolicy.resolveChannelId("SUPPORT_REPLY", ""))
        assertEquals(NotificationPolicy.CHANNEL_REFERRALS, NotificationPolicy.resolveChannelId("REFERRAL_BONUS", ""))
        assertEquals(NotificationPolicy.CHANNEL_WALLET, NotificationPolicy.resolveChannelId("REWARD_CREDITED", ""))
        assertEquals(NotificationPolicy.CHANNEL_ANNOUNCEMENTS, NotificationPolicy.resolveChannelId("ANNOUNCEMENT", ""))

        assertEquals("tasks", NotificationPolicy.resolveDeepLinkRoute("tasks", "SYSTEM"))
        assertEquals("withdraw", NotificationPolicy.resolveDeepLinkRoute("https://evil.example", "WITHDRAWAL_UPDATE"))

        val history = NotificationPolicy.appendRecentEvent(emptyList(), "evt_1")
        assertFalse(NotificationPolicy.shouldDeliverEvent(history, "evt_1"))
        assertTrue(NotificationPolicy.shouldDeliverEvent(history, "evt_2"))

        val safeFallback = "Open BCP Reward to view this update."
        assertEquals(safeFallback, NotificationPolicy.sanitizeBodyText("Paid to alice@example.com"))
        assertEquals(safeFallback, NotificationPolicy.sanitizeBodyText("Acct 987654321012 updated"))
        assertEquals("Your task was approved.", NotificationPolicy.sanitizeBodyText("Your task was approved."))
    }

    @Test
    fun `support status groups separate pending, replied, and resolved or closed tickets`() {
        val tickets = listOf(
            SupportRequest(id = "t1", status = SupportStatus.PENDING.name),
            SupportRequest(id = "t2", status = SupportStatus.OPEN.name),
            SupportRequest(id = "t3", status = SupportStatus.REPLIED.name),
            SupportRequest(id = "t4", status = SupportStatus.IN_PROGRESS.name),
            SupportRequest(id = "t5", status = SupportStatus.RESOLVED.name),
            SupportRequest(id = "t6", status = SupportStatus.CLOSED.name)
        )
        val pending = tickets.filter { it.status == SupportStatus.PENDING.name || it.status == SupportStatus.OPEN.name }
        val replied = tickets.filter { it.status == SupportStatus.REPLIED.name || it.status == SupportStatus.IN_PROGRESS.name }
        val closed = tickets.filter { it.status == SupportStatus.RESOLVED.name || it.status == SupportStatus.CLOSED.name }

        assertEquals(listOf("t1", "t2"), pending.map { it.id })
        assertEquals(listOf("t3", "t4"), replied.map { it.id })
        assertEquals(listOf("t5", "t6"), closed.map { it.id })
    }
}
