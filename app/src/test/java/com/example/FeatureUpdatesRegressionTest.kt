package com.example

import com.example.core.UnifiedAdsManager
import com.example.data.model.Campaign
import com.example.data.model.TaskComplianceHelper
import com.example.data.model.TaskProofPolicies
import com.example.data.model.WithdrawalSettingsPayload
import com.example.domain.BackInterstitialConfig
import com.example.domain.BackInterstitialRequest
import com.example.domain.BackInterstitialSessionTracker
import com.example.domain.CampaignVisibilityHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureUpdatesRegressionTest {

    @Test
    fun `extractYouTubeVideoId handles all 5 formats and scheme-less urls while rejecting unsafe schemes`() {
        val id = "dQw4w9WgXcQ"
        assertEquals(id, TaskComplianceHelper.extractYouTubeVideoId("https://www.youtube.com/watch?v=$id"))
        assertEquals(id, TaskComplianceHelper.extractYouTubeVideoId("https://youtu.be/$id?si=abc"))
        assertEquals(id, TaskComplianceHelper.extractYouTubeVideoId("https://www.youtube.com/shorts/$id"))
        assertEquals(id, TaskComplianceHelper.extractYouTubeVideoId("https://www.youtube.com/embed/$id"))
        assertEquals(id, TaskComplianceHelper.extractYouTubeVideoId("https://www.youtube.com/live/$id?feature=share"))
        assertEquals(id, TaskComplianceHelper.extractYouTubeVideoId("youtube.com/watch?v=$id"))
        assertEquals(id, TaskComplianceHelper.extractYouTubeVideoId("youtu.be/$id"))
        assertEquals("", TaskComplianceHelper.extractYouTubeVideoId("javascript:alert('$id')"))
        assertEquals("", TaskComplianceHelper.extractYouTubeVideoId("https://example.com/watch?v=$id"))
        assertTrue(TaskComplianceHelper.privacyEnhancedEmbedUrl(id).contains("playsinline=1"))
        assertEquals("https://www.youtube.com/watch?v=$id", TaskComplianceHelper.watchUrl(id))
    }

    @Test
    fun `task proof policies restrict YouTube fake engagement proof and allow manual social proof`() {
        val ytPolicy = TaskProofPolicies.forCategory("YouTube Video")
        assertFalse(ytPolicy.supportsScreenshot)
        assertFalse(ytPolicy.supportsUrl)
        assertFalse(ytPolicy.supportsReference)
        assertTrue(ytPolicy.supportsText)

        val socialPolicy = TaskProofPolicies.forCategory("Social")
        assertTrue(socialPolicy.supportsScreenshot)
        assertTrue(socialPolicy.supportsText)
        assertTrue(socialPolicy.supportsUrl)
        assertTrue(socialPolicy.supportsReference)
    }

    @Test
    fun `campaign visibility helper hides inactive expired and future campaigns`() {
        val now = 1_000_000L
        val activeUnscheduled = Campaign(id = "c1", title = "Always On", active = true)
        val activeInWindow = Campaign(id = "c2", title = "Live", active = true, startAtMillis = now - 5_000L, endAtMillis = now + 5_000L)
        val inactive = Campaign(id = "c3", title = "Off", active = false)
        val expired = Campaign(id = "c4", title = "Past", active = true, endAtMillis = now - 1L)
        val future = Campaign(id = "c5", title = "Soon", active = true, startAtMillis = now + 1L)

        val visible = CampaignVisibilityHelper.filterActive(
            listOf(activeUnscheduled, activeInWindow, inactive, expired, future),
            nowMs = now
        )
        assertEquals(listOf("c2", "c1"), visible.map { it.id })
    }

    @Test
    fun `back interstitial policy enforces config timing cooldown cap routes exit flag and dedup`() {
        val tracker = BackInterstitialSessionTracker(initialTimeMs = 1_000L)
        val baseCfg = BackInterstitialConfig(
            enabled = true,
            minSessionSeconds = 60L,
            cooldownSeconds = 120L,
            maxPerSession = 2,
            showOnExit = false
        )

        // Disabled flag blocks
        assertFalse(
            tracker.evaluate(
                baseCfg.copy(enabled = false),
                BackInterstitialRequest("referral", false, false, false, nowMs = 90_000L)
            ).shouldShow
        )

        // Min foreground usage time enforced (30s < 60s)
        assertEquals(
            "min_session_time_not_met",
            tracker.evaluate(
                baseCfg,
                BackInterstitialRequest("referral", false, false, false, nowMs = 31_000L)
            ).reason
        )

        // Sensitive routes blocked even after usage threshold
        listOf("wallet", "withdraw", "tasks", "task_detail", "admin", "auth", "login", "ludo_match").forEach { route ->
            assertFalse(
                "Route $route must be blocked",
                tracker.evaluate(
                    baseCfg,
                    BackInterstitialRequest(route, false, false, false, nowMs = 90_000L)
                ).shouldShow
            )
        }

        // In-flight transaction/claim blocks
        assertFalse(
            tracker.evaluate(
                baseCfg,
                BackInterstitialRequest("referral", false, false, true, nowMs = 90_000L)
            ).shouldShow
        )

        // Exit excluded by default
        assertEquals(
            "exit_confirmation_excluded",
            tracker.evaluate(
                baseCfg,
                BackInterstitialRequest("home", true, false, false, nowMs = 90_000L)
            ).reason
        )
        assertTrue(
            tracker.evaluate(
                baseCfg.copy(showOnExit = true),
                BackInterstitialRequest("home", true, false, false, nowMs = 90_000L)
            ).shouldShow
        )

        // Eligible back shows once, blocks rapid double-back while in flight
        assertTrue(
            tracker.evaluate(
                baseCfg,
                BackInterstitialRequest("referral", false, false, false, nowMs = 90_000L)
            ).shouldShow
        )
        tracker.markAdDisplayStarted()
        assertEquals(
            "ad_in_flight",
            tracker.evaluate(
                baseCfg,
                BackInterstitialRequest("referral", false, false, false, nowMs = 90_100L)
            ).reason
        )

        // If ad wasn't actually shown, cooldown/cap are NOT consumed
        tracker.markAdDisplayCompleted(91_000L, actuallyShown = false)
        assertEquals(0, tracker.shownCount())

        // After a real show, cooldown applies
        tracker.markAdDisplayStarted()
        tracker.markAdDisplayCompleted(92_000L, actuallyShown = true)
        assertEquals(1, tracker.shownCount())
        assertEquals(
            "cooldown_active",
            tracker.evaluate(
                baseCfg,
                BackInterstitialRequest("support", false, false, false, nowMs = 150_000L)
            ).reason
        )

        // After cooldown, 2nd show allowed, then session cap reached
        assertTrue(
            tracker.evaluate(
                baseCfg,
                BackInterstitialRequest("support", false, false, false, nowMs = 220_000L)
            ).shouldShow
        )
        tracker.markAdDisplayStarted()
        tracker.markAdDisplayCompleted(221_000L, actuallyShown = true)
        assertEquals(
            "session_cap_reached",
            tracker.evaluate(
                baseCfg,
                BackInterstitialRequest("notifications", false, false, false, nowMs = 500_000L)
            ).reason
        )
    }

    @Test
    fun `buildTaskClaimCustomData caps total length at 120 and preserves full nonce`() {
        val longSubId = "sub_" + "a".repeat(220)
        val nonce = "N0NC31234567"
        val customData = UnifiedAdsManager.buildTaskClaimCustomData(longSubId, nonce)
        assertTrue("Expected length <= 120, got ${customData.length}", customData.length <= 120)
        assertTrue(customData.startsWith("tc|"))
        assertTrue("Nonce must be preserved intact", customData.endsWith("|$nonce"))
    }

    @Test
    fun `withdrawal settings defaults to fixed boxes only`() {
        val settings = WithdrawalSettingsPayload()
        assertTrue(settings.requireFixedAmountSelection)
    }
}
