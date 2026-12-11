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
    fun `default withdrawal rails enable upi imps gift card and keep crypto rails disabled`() {
        val settings = WithdrawalSettingsPayload()
        assertEquals(WithdrawalSystemStatus.ACTIVE, settings.systemStatusEnum())
        assertEquals(0.10, settings.bcpToInrRate, 0.0001)
        assertEquals(0.0012, settings.bcpToUsdRate, 0.0001)
        assertTrue(settings.giftCardDenominations.containsAll(listOf(10L, 20L, 50L, 100L, 1000L)))

        val defaults = settings.methods.associateBy { it.method }
        assertTrue(defaults.getValue("UPI").enabled)
        assertTrue(defaults.getValue("IMPS").enabled)
        assertTrue(defaults.getValue("GIFT_CARD").enabled)
        assertFalse(defaults.getValue("BINANCE").enabled)
        assertFalse(defaults.getValue("USDT").enabled)
    }

    @Test
    fun `admob default configuration keeps positive cap`() {
        val cfg = AdMobSettingsPayload()
        assertTrue(cfg.rewardBcpPerAd > 0)
        assertTrue(cfg.dailyAdLimit > 0)
    }
}
