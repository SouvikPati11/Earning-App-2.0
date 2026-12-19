package com.example

import com.example.domain.WithdrawalPolicy
import com.example.notifications.NotificationPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityRemediationV110Test {

    @Test
    fun withdrawalBreakdownMatchesServerUpiAndBinanceRules() {
        val upi = WithdrawalPolicy.calculateBreakdown(
            amountBcp = 100L,
            exchangeRatePerBcp = 0.1,
            feePercent = 0.0,
            currencyCode = "INR",
            fixedFeeBcp = 1L
        )
        assertEquals(1L, upi.feeBcp)
        assertEquals(99L, upi.netBcp)
        assertEquals("INR", upi.currencyCode)
        assertEquals(9.9, upi.finalPayable, 0.00001)

        val binance = WithdrawalPolicy.calculateBreakdown(
            amountBcp = 10_000L,
            exchangeRatePerBcp = 0.0001,
            feePercent = 0.0,
            currencyCode = "USD",
            fixedFeeBcp = 500L
        )
        assertEquals(500L, binance.feeBcp)
        assertEquals(9_500L, binance.netBcp)
        assertEquals("USD", binance.currencyCode)
        assertEquals(0.95, binance.finalPayable, 0.00001)

        // Truncation parity: floor(55 * 3.5 / 100) = 1; + 2 fixed = 3
        val truncated = WithdrawalPolicy.calculateBreakdown(
            amountBcp = 55L,
            exchangeRatePerBcp = 0.1,
            feePercent = 3.5,
            currencyCode = "INR",
            fixedFeeBcp = 2L
        )
        assertEquals(3L, truncated.feeBcp)
        assertEquals(52L, truncated.netBcp)
    }

    @Test
    fun dailyWithdrawalLimitIsolatesMethodCountersFromGlobalCounters() {
        // UPI already used 1/1 (500 BCP), global cap is 5/20,000 BCP
        val upiBlocked = WithdrawalPolicy.checkDailyWithdrawalLimit(
            amountBcp = 100L,
            usedCountToday = 1,
            usedBcpToday = 500L,
            dailyEligibilityEnabled = true,
            globalDailyLimitCount = 5,
            globalDailyLimitBcp = 20_000L,
            methodDailyLimitCount = 1,
            methodDailyLimitBcp = 1_000L,
            methodUsedCountToday = 1,
            methodUsedBcpToday = 500L
        )
        assertTrue(upiBlocked.isFailure)

        // Binance has used 0/1 (0 BCP) and must not be blocked by UPI's counter
        val binanceAllowed = WithdrawalPolicy.checkDailyWithdrawalLimit(
            amountBcp = 10_000L,
            usedCountToday = 1,
            usedBcpToday = 500L,
            dailyEligibilityEnabled = true,
            globalDailyLimitCount = 5,
            globalDailyLimitBcp = 20_000L,
            methodDailyLimitCount = 1,
            methodDailyLimitBcp = 15_000L,
            methodUsedCountToday = 0,
            methodUsedBcpToday = 0L
        )
        assertTrue(binanceAllowed.isSuccess)

        // Global BCP cap still blocks cross-method excess
        val globalBlocked = WithdrawalPolicy.checkDailyWithdrawalLimit(
            amountBcp = 10_000L,
            usedCountToday = 1,
            usedBcpToday = 500L,
            dailyEligibilityEnabled = true,
            globalDailyLimitCount = 5,
            globalDailyLimitBcp = 10_000L,
            methodDailyLimitCount = 5,
            methodDailyLimitBcp = 50_000L,
            methodUsedCountToday = 0,
            methodUsedBcpToday = 0L
        )
        assertTrue(globalBlocked.isFailure)
    }

    @Test
    fun allBcpAllocationAndRefundRestoreExactBuckets() {
        val alloc = WithdrawalPolicy.allocateWithdrawal(
            eligibleBalance = 200L,
            nonCashableBalance = 400L,
            amountBcp = 500L
        ).getOrThrow()

        assertEquals(200L, alloc.fromEligible)
        assertEquals(300L, alloc.fromNonCashable)
        assertEquals(0L, alloc.newEligible)
        assertEquals(100L, alloc.newNonCashable)
        assertEquals(100L, alloc.newTotal)

        val refunded = WithdrawalPolicy.computeRefundBalances(
            currentEligible = alloc.newEligible,
            currentNonCashable = alloc.newNonCashable,
            currentPendingReserved = 500L,
            fromEligible = alloc.fromEligible,
            fromNonCashable = alloc.fromNonCashable
        )
        assertEquals(200L, refunded.newEligible)
        assertEquals(400L, refunded.newNonCashable)
        assertEquals(600L, refunded.newTotal)
        assertEquals(0L, refunded.newPendingReserved)
    }

    @Test
    fun notificationPolicySanitizesDeduplicatesAndAllowlistsDeepLinks() {
        assertEquals("fallback", NotificationPolicy.sanitizeBodyText("user@example.com payout", "fallback"))
        assertEquals("fallback", NotificationPolicy.sanitizeBodyText("phone 9876543210", "fallback"))
        assertEquals("fallback", NotificationPolicy.sanitizeBodyText("wallet 0x1234567890abcdef1234", "fallback"))
        assertEquals("Task approved!", NotificationPolicy.sanitizeBodyText("Task approved!", "fallback"))

        assertEquals("withdraw", NotificationPolicy.resolveDeepLinkRoute("javascript:alert(1)", "WITHDRAWAL_PAID"))
        assertEquals(
            NotificationPolicy.CHANNEL_WITHDRAWALS,
            NotificationPolicy.resolveChannelId("WITHDRAWAL_PAID", "withdraw")
        )
        assertEquals(
            NotificationPolicy.CHANNEL_TASKS,
            NotificationPolicy.resolveChannelId("TASK_APPROVED", "tasks")
        )

        val seen = NotificationPolicy.appendRecentEvent(emptyList(), "evt_1")
        assertFalse(NotificationPolicy.shouldDeliverEvent(seen, "evt_1"))
        assertTrue(NotificationPolicy.shouldDeliverEvent(seen, "evt_2"))
    }
}
