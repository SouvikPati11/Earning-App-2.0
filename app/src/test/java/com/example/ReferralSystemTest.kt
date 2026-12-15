package com.example

import com.android.installreferrer.api.InstallReferrerClient
import com.example.data.model.ReferralLevelRule
import com.example.data.model.ReferralSettingsPayload
import com.example.data.referral.InstallReferrerFetchOutcome
import com.example.data.referral.InstallReferrerHelper
import com.example.domain.ReferralPolicy
import com.example.domain.WalletLedgerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLDecoder

class ReferralSystemTest {

    @Test
    fun `normal Play Store listing URL uses exact package name and single question mark`() {
        val url = ReferralPolicy.buildPlayStoreListingUrl()
        assertEquals(
            "https://play.google.com/store/apps/details?id=com.aistudio.bcparena.qzkmvx",
            url
        )
        assertEquals(1, url.count { it == '?' })
        assertTrue(ReferralPolicy.isValidPlayStoreShareUrl(url))
    }

    @Test
    fun `referral Play Store URL encodes referrer parameter cleanly and never appends second question mark`() {
        val url = ReferralPolicy.buildPlayStoreReferralUrl("BCP2I08AU")
        assertEquals(
            "https://play.google.com/store/apps/details?id=com.aistudio.bcparena.qzkmvx&referrer=referral_code%3DBCP2I08AU",
            url
        )
        assertNotNull(url)
        assertEquals(1, url!!.count { it == '?' })
        assertTrue(ReferralPolicy.isValidPlayStoreShareUrl(url))

        // Decoding the referrer query param yields the exact referral_code pair
        val rawReferrerParam = url.substringAfter("&referrer=")
        assertEquals("referral_code=BCP2I08AU", URLDecoder.decode(rawReferrerParam, Charsets.UTF_8.name()))

        // Lowercase / hyphenated user input normalizes cleanly
        assertEquals(url, ReferralPolicy.buildPlayStoreReferralUrl(" bcp-2i08au "))
    }

    @Test
    fun `old malformed Play Store URL with second question mark and ref param is rejected`() {
        val broken = "https://play.google.com/store/apps/details?id=com.aistudio.bcparena.qzkmvx?ref=BCP2I08AU"
        assertFalse(ReferralPolicy.isValidPlayStoreShareUrl(broken))

        // Unencoded '=' inside referrer value must be rejected
        val unencoded = "https://play.google.com/store/apps/details?id=com.aistudio.bcparena.qzkmvx&referrer=referral_code=BCP2I08AU"
        assertFalse(ReferralPolicy.isValidPlayStoreShareUrl(unencoded))

        // Wrong package name must be rejected
        val wrongPkg = "https://play.google.com/store/apps/details?id=com.wrong.pkg&referrer=referral_code%3DBCP2I08AU"
        assertFalse(ReferralPolicy.isValidPlayStoreShareUrl(wrongPkg))
    }

    @Test
    fun `invalid or placeholder referral codes never produce broken referral URLs`() {
        assertNull(ReferralPolicy.buildPlayStoreReferralUrl(""))
        assertNull(ReferralPolicy.buildPlayStoreReferralUrl("--"))
        assertNull(ReferralPolicy.buildPlayStoreReferralUrl("AB"))
        assertNull(ReferralPolicy.buildPlayStoreReferralUrl("   "))

        val fallbackMsg = ReferralPolicy.buildReferralShareMessage("--", 20L)
        assertTrue(fallbackMsg.contains("https://play.google.com/store/apps/details?id=com.aistudio.bcparena.qzkmvx"))
        assertFalse(fallbackMsg.contains("?ref="))
        assertFalse(fallbackMsg.contains("referrer="))

        val validMsg = ReferralPolicy.buildReferralShareMessage("BCP2I08AU", 20L)
        assertTrue(validMsg.contains("https://play.google.com/store/apps/details?id=com.aistudio.bcparena.qzkmvx&referrer=referral_code%3DBCP2I08AU"))
        assertTrue(validMsg.contains("BCP2I08AU"))
    }

    @Test
    fun `defaultCodeForUser matches AuthRepository format without hyphen`() {
        assertEquals("BCP2I08AU", ReferralPolicy.defaultCodeForUser("2i08au999999"))
        assertEquals("", ReferralPolicy.defaultCodeForUser("   "))
    }

    @Test
    fun `Install Referrer parameter decoding supports encoded, plain, double-encoded, and multi-param strings`() {
        assertEquals("BCP2I08AU", ReferralPolicy.extractReferralCodeFromInstallReferrer("referral_code%3DBCP2I08AU"))
        assertEquals("BCP2I08AU", ReferralPolicy.extractReferralCodeFromInstallReferrer("referral_code=BCP2I08AU"))
        assertEquals("BCP2I08AU", ReferralPolicy.extractReferralCodeFromInstallReferrer("referral_code%253DBCP2I08AU"))
        assertEquals(
            "BCP2I08AU",
            ReferralPolicy.extractReferralCodeFromInstallReferrer("utm_source=google-play&referral_code=bcp2i08au&utm_medium=share")
        )
        assertNull(ReferralPolicy.extractReferralCodeFromInstallReferrer(null))
        assertNull(ReferralPolicy.extractReferralCodeFromInstallReferrer(""))
        assertNull(ReferralPolicy.extractReferralCodeFromInstallReferrer("utm_source=google-play&utm_medium=organic"))
        assertNull(ReferralPolicy.extractReferralCodeFromInstallReferrer("referral_code=AB"))
    }

    @Test
    fun `InstallReferrerHelper maps all Play Store response codes accurately`() {
        val captured = InstallReferrerHelper.mapResponse(
            InstallReferrerClient.InstallReferrerResponse.OK,
            "referral_code%3DBCP2I08AU"
        )
        assertEquals(InstallReferrerFetchOutcome.CodeCaptured("BCP2I08AU"), captured)

        val noCode = InstallReferrerHelper.mapResponse(
            InstallReferrerClient.InstallReferrerResponse.OK,
            "utm_source=google-play&utm_medium=organic"
        )
        assertEquals(InstallReferrerFetchOutcome.NoReferralCode, noCode)

        val unsupported = InstallReferrerHelper.mapResponse(
            InstallReferrerClient.InstallReferrerResponse.FEATURE_NOT_SUPPORTED,
            null
        )
        assertEquals(InstallReferrerFetchOutcome.FeatureNotSupported, unsupported)

        val devError = InstallReferrerHelper.mapResponse(
            InstallReferrerClient.InstallReferrerResponse.DEVELOPER_ERROR,
            null
        )
        assertEquals(InstallReferrerFetchOutcome.DeveloperError, devError)

        val unavailable = InstallReferrerHelper.mapResponse(
            InstallReferrerClient.InstallReferrerResponse.SERVICE_UNAVAILABLE,
            null
        )
        assertTrue(unavailable is InstallReferrerFetchOutcome.TransientFailure)

        val disconnected = InstallReferrerHelper.mapResponse(
            InstallReferrerClient.InstallReferrerResponse.SERVICE_DISCONNECTED,
            null
        )
        assertTrue(disconnected is InstallReferrerFetchOutcome.TransientFailure)
    }

    @Test
    fun `referral validation blocks self-referral, duplicate claims, missing codes, and paused program`() {
        val settings = ReferralSettingsPayload(
            enabled = true,
            referrerRewardBcp = 30L,
            refereeRewardBcp = 20L,
            maxReferralsPerUser = 5L,
            multiLevelEnabled = true,
            levels = listOf(
                ReferralLevelRule(1, 30L, true),
                ReferralLevelRule(2, 15L, true),
                ReferralLevelRule(3, 5L, true)
            )
        )

        // Valid new user claim
        assertTrue(ReferralPolicy.validateReferralClaim("newUser", "ownerUid", null, 0L, settings).isSuccess)
        // Missing / invalid code owner
        assertTrue(ReferralPolicy.validateReferralClaim("newUser", null, null, 0L, settings).isFailure)
        assertTrue(ReferralPolicy.validateReferralClaim("newUser", "", null, 0L, settings).isFailure)
        // Self-referral blocked
        assertTrue(ReferralPolicy.validateReferralClaim("sameUid", "sameUid", null, 0L, settings).isFailure)
        // Duplicate claim / already referred blocked
        assertTrue(ReferralPolicy.validateReferralClaim("newUser", "ownerUid", "priorOwner", 0L, settings).isFailure)
        // Max referrals cap enforced
        assertTrue(ReferralPolicy.validateReferralClaim("newUser", "ownerUid", null, 5L, settings).isFailure)
        // Program paused blocked
        assertTrue(
            ReferralPolicy.validateReferralClaim("newUser", "ownerUid", null, 0L, settings.copy(enabled = false)).isFailure
        )
    }

    @Test
    fun `transient failure classifier retains pending code on network issues but terminates invalid claims`() {
        assertTrue(ReferralPolicy.isTransientInstallReferrerFailure(IOException("Network down")))
        assertTrue(ReferralPolicy.isTransientInstallReferrerFailure(SocketTimeoutException("Timed out")))
        assertTrue(ReferralPolicy.isTransientInstallReferrerFailure(IllegalStateException("Firestore UNAVAILABLE")))
        assertTrue(ReferralPolicy.isTransientInstallReferrerFailure(IllegalStateException("DEADLINE_EXCEEDED")))

        assertFalse(ReferralPolicy.isTransientInstallReferrerFailure(IllegalStateException("Self-referral is blocked.")))
        assertFalse(ReferralPolicy.isTransientInstallReferrerFailure(IllegalArgumentException("Referral code not found.")))
        assertFalse(ReferralPolicy.isTransientInstallReferrerFailure(IllegalStateException("A referral code has already been applied.")))
    }

    @Test
    fun `referral transaction idempotency keys are deterministic to prevent duplicate wallet credits`() {
        val refereeKey = WalletLedgerPolicy.sanitizeKey("ref_referee_user123")
        assertEquals("tx_ref_referee_user123", WalletLedgerPolicy.txDocId(refereeKey))

        val hostKey = WalletLedgerPolicy.sanitizeKey("ref_host_owner1_user123")
        assertEquals("tx_ref_host_owner1_user123", WalletLedgerPolicy.txDocId(hostKey))

        val l1Key = WalletLedgerPolicy.sanitizeKey("ref_L1_user123_owner1")
        assertEquals("tx_ref_L1_user123_owner1", WalletLedgerPolicy.txDocId(l1Key))
    }
}
