package com.example

import com.example.data.model.AccountStatus
import com.example.data.model.BcpWallet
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

        val lifetime = AdminStatsCalculator.compute(AdminDateFilter.LIFETIME, users, wallets, withdrawals, transactions, now, utc)
        assertEquals(4, lifetime.totalUsers)
        assertEquals(850L, lifetime.totalBcpAvailable)
        assertEquals(500L, lifetime.totalBcpWithdrawn)
        assertEquals(4, lifetime.totalWithdrawals)
        assertEquals(2, lifetime.paidWithdrawals)
        assertEquals(1, lifetime.pendingWithdrawals)
        assertEquals(3, lifetime.totalRewardAdsWatched)
        assertEquals(50L, lifetime.totalRewardAdsBcp)

        val today = AdminStatsCalculator.compute(AdminDateFilter.ONE_DAY, users, wallets, withdrawals, transactions, now, utc)
        assertEquals(1, today.totalUsers)
        assertEquals(850L, today.totalBcpAvailable)
        assertEquals(200L, today.totalBcpWithdrawn)
        assertEquals(1, today.totalWithdrawals)
        assertEquals(1, today.totalRewardAdsWatched)
        assertEquals(10L, today.totalRewardAdsBcp)

        val lastMonth = AdminStatsCalculator.compute(AdminDateFilter.LAST_MONTH, users, wallets, withdrawals, transactions, now, utc)
        assertEquals(1, lastMonth.totalUsers)
        assertEquals(300L, lastMonth.totalBcpWithdrawn)
        assertEquals(1, lastMonth.totalWithdrawals)
        assertEquals(1, lastMonth.totalRewardAdsWatched)
        assertEquals(25L, lastMonth.totalRewardAdsBcp)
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
}
