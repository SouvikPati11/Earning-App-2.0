package com.example

import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.repository.WithdrawalRepository
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RewardMigrationV110Test {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun utcDateKeyNow_usesUtcBoundaryRegardlessOfLocalTimezone() {
        val beforeMidnightUtc = Instant.parse("2026-12-18T23:59:59Z").toEpochMilli()
        val afterMidnightUtc = Instant.parse("2026-12-19T00:00:00Z").toEpochMilli()
        assertEquals("2026-12-18", WithdrawalRepository.utcDateKeyNow(beforeMidnightUtc))
        assertEquals("2026-12-19", WithdrawalRepository.utcDateKeyNow(afterMidnightUtc))
    }

    @Test
    fun withdrawalSettingsPayload_roundTripsCanonicalDailyTotalLimit() {
        val original = WithdrawalSettingsPayload(
            dailyWithdrawalEligibilityEnabled = true,
            dailyWithdrawalLimitCount = 3,
            dailyWithdrawalLimitBcp = 50_000L
        )
        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<WithdrawalSettingsPayload>(encoded)
        assertEquals(3, decoded.dailyWithdrawalLimitCount)
        assertEquals(50_000L, decoded.dailyWithdrawalLimitBcp)
        assertTrue(decoded.dailyWithdrawalEligibilityEnabled)
    }

    @Test
    fun withdrawalSettingsPayload_supportsUnlimitedZeroLimit() {
        val original = WithdrawalSettingsPayload(dailyWithdrawalLimitCount = 0)
        val decoded = json.decodeFromString<WithdrawalSettingsPayload>(json.encodeToString(original))
        assertEquals(0, decoded.dailyWithdrawalLimitCount)
    }

    @Test
    fun withdrawalQuotaResponse_preservesAuthoritativeCounts() {
        val quota = com.example.data.remote.WithdrawalQuotaResponse(
            success = true,
            utcDateKey = "2026-12-19",
            dailyEligibilityEnabled = true,
            globalLimitCount = 3,
            globalUsedCount = 2,
            globalRemainingCount = 1,
            globalLimitBcp = 50_000L,
            globalUsedBcp = 10_500L,
            methodCounts = mapOf("UPI" to 1, "BINANCE" to 1),
            methodBcp = mapOf("UPI" to 500L, "BINANCE" to 10_000L)
        )
        assertEquals(1, quota.globalRemainingCount)
        assertEquals(2, quota.globalUsedCount)
        assertEquals(1, quota.methodCounts["UPI"])
        assertEquals(1, quota.methodCounts["BINANCE"])
    }

    @Test
    fun walletRepository_exposesNoDirectClientMutationMethods() {
        val methods = com.example.data.repository.WalletRepository::class.java.declaredMethods.map { it.name }
        assertTrue("atomicCreditBcp must be removed", "atomicCreditBcp" !in methods)
        assertTrue("atomicDebitBcp must be removed", "atomicDebitBcp" !in methods)
        assertTrue("atomicCreditGamePoints must be removed", "atomicCreditGamePoints" !in methods)
        assertTrue("atomicDebitGamePoints must be removed", "atomicDebitGamePoints" !in methods)
    }

    @Test
    fun ludoRepository_exposesCancelAndRetryWinMethods() {
        val methods = com.example.data.repository.LudoRepository::class.java.declaredMethods.map { it.name }
        assertTrue(
            "cancelWaitingRoom must exist",
            methods.any { it == "cancelWaitingRoom" || it.startsWith("cancelWaitingRoom-") }
        )
        assertTrue(
            "retryClaimOnlineLudoWin must exist",
            methods.any { it == "retryClaimOnlineLudoWin" || it.startsWith("retryClaimOnlineLudoWin-") }
        )
    }
}

