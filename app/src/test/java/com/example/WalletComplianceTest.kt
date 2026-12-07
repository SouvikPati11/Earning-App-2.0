package com.example

import com.example.data.model.AccountStatus
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.WithdrawalSettingsPayload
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
    fun `high risk withdrawal rails default to disabled pending compliance`() {
        val defaults = WithdrawalSettingsPayload.defaultMethods().associateBy { it.method }
        assertTrue(defaults.getValue("UPI").enabled)
        assertTrue(defaults.getValue("GIFT_CARD").enabled)
        assertFalse(defaults.getValue("IMPS").enabled)
        assertFalse(defaults.getValue("BINANCE").enabled)
        assertFalse(defaults.getValue("USDT").enabled)
    }

    @Test
    fun `admob default configuration keeps positive non-cashable cap`() {
        val cfg = AdMobSettingsPayload()
        assertTrue(cfg.rewardBcpPerAd > 0)
        assertTrue(cfg.dailyAdLimit > 0)
    }
}
