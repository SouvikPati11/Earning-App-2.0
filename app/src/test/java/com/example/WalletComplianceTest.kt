package com.example

import com.example.data.model.AccountStatus
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalSystemStatus
import com.example.data.model.safeEnumValueOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletComplianceTest {

    @Test
    fun `safeEnumValueOf handles unknown enum strings gracefully`() {
        assertEquals(AccountStatus.ACTIVE, safeEnumValueOf("UNKNOWN_VAL", AccountStatus.ACTIVE))
        assertEquals(AccountStatus.SUSPENDED, safeEnumValueOf("SUSPENDED", AccountStatus.ACTIVE))
    }

    @Test
    fun `default withdrawal rails configure upi and binance defaults with flat fees`() {
        val settings = WithdrawalSettingsPayload()
        assertEquals(WithdrawalSystemStatus.ACTIVE, settings.systemStatusEnum())
        assertEquals("24–48 hours", settings.processingTime)
        assertEquals(0.10, settings.bcpToInrRate, 0.0001)
        assertEquals(0.0001, settings.bcpToUsdRate, 0.000001)
        assertTrue(settings.giftCardDenominations.containsAll(listOf(10L, 20L, 50L, 100L, 1000L)))
        assertEquals(100L, settings.resolvedGiftVouchers().first().bcpAmount)
        assertEquals(10L, settings.resolvedGiftVouchers().first().inrAmount)

        val fallbackOnly = WithdrawalSettingsPayload(
            bcpToInrRate = 0.10,
            giftVouchers = emptyList(),
            giftCardDenominations = listOf(50L, 20L)
        )
        val resolvedFallback = fallbackOnly.resolvedGiftVouchers()
        assertEquals(listOf(20L, 50L), resolvedFallback.map { it.inrAmount })
        assertEquals(listOf(200L, 500L), resolvedFallback.map { it.bcpAmount })

        val defaults = settings.methods.associateBy { it.method }
        val upi = defaults.getValue("UPI")
        assertTrue(upi.enabled)
        assertEquals(10L, upi.minBcp)
        assertEquals(1_000L, upi.maxBcp)
        assertEquals(1L, upi.fixedFeeBcp)

        assertTrue(defaults.getValue("IMPS").enabled)
        assertTrue(defaults.getValue("GIFT_CARD").enabled)

        val binance = defaults.getValue("BINANCE")
        assertTrue(binance.enabled)
        assertEquals(10_000L, binance.minBcp)
        assertEquals(500L, binance.fixedFeeBcp)
        assertFalse(defaults.getValue("USDT").enabled)
    }

    @Test
    fun `default referral tiers match level reward and commission spec`() {
        val levels = com.example.data.model.ReferralSettingsPayload.defaultLevels()
        assertEquals(3, levels.size)
        assertEquals(100L, levels[0].rewardBcp)
        assertEquals(5.0, levels[0].commissionPercent, 0.001)
        assertEquals(50L, levels[1].rewardBcp)
        assertEquals(2.0, levels[1].commissionPercent, 0.001)
        assertEquals(10L, levels[2].rewardBcp)
        assertEquals(1.0, levels[2].commissionPercent, 0.001)
    }

    @Test
    fun `admob default configuration keeps positive cap`() {
        val cfg = AdMobSettingsPayload()
        assertTrue(cfg.rewardBcpPerAd > 0)
        assertTrue(cfg.dailyAdLimit > 0)
    }
}
