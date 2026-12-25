package com.example

import com.example.domain.AdminAccessPolicy
import com.example.domain.WalletLedgerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminAuthorizationTest {

    @Test
    fun `bootstrap admin email is exactly souvikpati22 and requires verified email`() {
        assertEquals("souvikpati22@gmail.com", AdminAccessPolicy.BOOTSTRAP_ADMIN_EMAIL)
        assertTrue(AdminAccessPolicy.isBootstrapAdminEmail("souvikpati22@gmail.com", isEmailVerified = true))
        assertTrue(AdminAccessPolicy.isBootstrapAdminEmail("  SOUVIKPATI22@GMAIL.COM ", isEmailVerified = true))

        // Unverified spoof attempt must be denied
        assertFalse(AdminAccessPolicy.isBootstrapAdminEmail("souvikpati22@gmail.com", isEmailVerified = false))

        // Old bootstrap email or other users must not be treated as bootstrap admin
        assertFalse(AdminAccessPolicy.isBootstrapAdminEmail("souvikpatiofficial@gmail.com", isEmailVerified = true))
        assertFalse(AdminAccessPolicy.isBootstrapAdminEmail("souvikpati22+admin@gmail.com", isEmailVerified = true))
        assertFalse(AdminAccessPolicy.isBootstrapAdminEmail("admin@bcparena.com", isEmailVerified = true))
        assertFalse(AdminAccessPolicy.isBootstrapAdminEmail("student@gmail.com", isEmailVerified = true))
        assertFalse(AdminAccessPolicy.isBootstrapAdminEmail("", isEmailVerified = true))
        assertFalse(AdminAccessPolicy.isBootstrapAdminEmail(null, isEmailVerified = true))
    }

    @Test
    fun `authorized admin accepts verified bootstrap email or active admin role only`() {
        assertTrue(AdminAccessPolicy.isAuthorizedAdmin("souvikpati22@gmail.com", true, null))
        assertFalse(AdminAccessPolicy.isAuthorizedAdmin("souvikpati22@gmail.com", false, null))
        assertFalse(AdminAccessPolicy.isAuthorizedAdmin("souvikpatiofficial@gmail.com", true, roleActive = null))
        assertFalse(AdminAccessPolicy.isAuthorizedAdmin("souvikpatiofficial@gmail.com", true, roleActive = false))
        assertTrue(AdminAccessPolicy.isAuthorizedAdmin("moderator@gmail.com", true, roleActive = true))
        assertFalse(AdminAccessPolicy.isAuthorizedAdmin("student@gmail.com", true, roleActive = false))
        assertFalse(AdminAccessPolicy.isAuthorizedAdmin("student@gmail.com", true, roleActive = null))
        assertFalse(AdminAccessPolicy.isAuthorizedAdmin(null, false, roleActive = null))
    }

    @Test
    fun `admin wallet adjustment blocks converting AdMob non-cashable rewards into withdrawable balance`() {
        val blocked = WalletLedgerPolicy.validateAdminWalletAdjustment(
            amountBcp = 100L,
            isCredit = true,
            withdrawableEligible = true,
            reason = "Convert AdMob non-cashable reward to cashable"
        )
        assertTrue(blocked.isFailure)

        val validBonus = WalletLedgerPolicy.validateAdminWalletAdjustment(
            amountBcp = 100L,
            isCredit = true,
            withdrawableEligible = true,
            reason = "Manual task verification compensation"
        )
        assertTrue(validBonus.isSuccess)

        val invalidReason = WalletLedgerPolicy.validateAdminWalletAdjustment(
            amountBcp = 50L,
            isCredit = false,
            withdrawableEligible = false,
            reason = "ok"
        )
        assertTrue(invalidReason.isFailure)
    }
}
