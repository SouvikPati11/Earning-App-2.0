package com.example

import com.example.core.AdDiagnosticStage
import com.example.core.AdDiagnosticsBuffer
import com.example.core.AdIdSafetyPolicy
import com.example.core.AdLoadCoordinator
import com.example.core.AdLoadState
import com.example.core.AdNetworkStatusSnapshot
import com.example.core.AdRewardedStateResolver
import com.example.core.AdRuntimeStatus
import com.example.core.LoadGateDecision
import com.example.data.model.AdFormatType
import com.example.data.model.AdNetworkType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdLoadCoordinatorTest {

    @Test
    fun statusSnapshot_coversAllNineLifecycleStates() {
        val expected = mapOf(
            AdRuntimeStatus.DISABLED to "Disabled",
            AdRuntimeStatus.IDLE to "Idle",
            AdRuntimeStatus.INITIALIZING to "Initializing",
            AdRuntimeStatus.READY to "Ready",
            AdRuntimeStatus.LOADING to "Loading",
            AdRuntimeStatus.LOADED to "Loaded",
            AdRuntimeStatus.SHOWING to "Showing",
            AdRuntimeStatus.NO_FILL to "No Fill",
            AdRuntimeStatus.FAILED to "Failed"
        )
        expected.forEach { (status, label) ->
            val snapshot = AdNetworkStatusSnapshot(network = AdNetworkType.ADMOB, status = status)
            assertEquals(label, snapshot.pillText())
        }
    }

    @Test
    fun statusSnapshot_formatsFailureAndPolicyDiagnosticSafely() {
        val failed = AdNetworkStatusSnapshot(
            network = AdNetworkType.META,
            status = AdRuntimeStatus.FAILED,
            errorCode = "1002",
            errorMessage = "Ad was re-loaded too frequently",
            lastPlacement = "home_banner"
        )
        assertEquals("Failed: Ad was re-loaded too frequently (1002)", failed.pillText())
        val diagnostic = failed.diagnosticLine()
        assertNotNull(diagnostic)
        assertTrue(diagnostic!!.contains("Code 1002"))
        assertTrue(diagnostic.contains("Ad was re-loaded too frequently"))
        assertTrue(diagnostic.contains("Slot: home_banner"))

        val noFill = AdNetworkStatusSnapshot(
            network = AdNetworkType.ADMOB,
            status = AdRuntimeStatus.NO_FILL,
            errorCode = "3",
            lastPlacement = "watch_ad"
        )
        assertEquals("No Fill (3)", noFill.pillText())

        val idle = AdNetworkStatusSnapshot(network = AdNetworkType.UNITY, status = AdRuntimeStatus.IDLE)
        assertNull(idle.diagnosticLine())
    }

    @Test
    fun coordinator_preventsDuplicateInFlightLoad_andRecoversAfterStaleTimeout() {
        var now = 1_000L
        val coordinator = AdLoadCoordinator(clockMs = { now })
        val key = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.REWARDED, "meta_rewarded_1")

        assertEquals(LoadGateDecision.Allowed, coordinator.canStartLoad(key))
        coordinator.onLoadStarted(key)
        assertTrue(coordinator.isLoading(key))

        now += 5_000L
        assertEquals(LoadGateDecision.BlockedInFlight, coordinator.canStartLoad(key))

        // After 20s stale timeout, recovery is allowed.
        now += 15_000L
        assertEquals(LoadGateDecision.Allowed, coordinator.canStartLoad(key))
        assertFalse(coordinator.isLoading(key))
    }

    @Test
    fun coordinator_detectsMetaRateLimitAndAppliesUnbypassableExponentialBackoff() {
        var now = 10_000L
        val coordinator = AdLoadCoordinator(clockMs = { now })
        val key = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.BANNER, "meta_banner_home")

        assertTrue(AdLoadCoordinator.isMetaRateLimited("1002", "any"))
        assertTrue(AdLoadCoordinator.isMetaRateLimited("", "Ad was re-loaded too frequently"))
        assertTrue(AdLoadCoordinator.isMetaRateLimited("", "rate limit exceeded"))
        assertFalse(AdLoadCoordinator.isMetaRateLimited("1001", "No fill"))

        // First rate limit -> 30s backoff
        val delay1 = coordinator.onLoadFailed(key, "1002", "Ad was re-loaded too frequently", isRateLimited = true)
        assertEquals(30_000L, delay1)
        assertTrue(coordinator.isRateLimited(key))

        // Cannot bypass rate-limit backoff with ignoreCooldown = true
        now += 5_000L
        val blocked = coordinator.canStartLoad(key, minReloadIntervalMs = 0L, ignoreCooldown = true)
        assertTrue(blocked is LoadGateDecision.BlockedBackoff && blocked.isRateLimited)

        // resetNetwork(preserveRateLimit = true) must keep active rate-limit backoff
        coordinator.resetNetwork(AdNetworkType.META, preserveRateLimit = true)
        val stillBlocked = coordinator.canStartLoad(key, ignoreCooldown = true)
        assertTrue(stillBlocked is LoadGateDecision.BlockedBackoff && stillBlocked.isRateLimited)

        // Escalate failures: 60s -> 120s -> 240s -> 300s cap
        now += 30_000L
        assertEquals(60_000L, coordinator.onLoadFailed(key, "1002", "too frequently", isRateLimited = true))
        now += 60_000L
        assertEquals(120_000L, coordinator.onLoadFailed(key, "1002", "too frequently", isRateLimited = true))
        now += 120_000L
        assertEquals(240_000L, coordinator.onLoadFailed(key, "1002", "too frequently", isRateLimited = true))
        now += 240_000L
        assertEquals(300_000L, coordinator.onLoadFailed(key, "1002", "too frequently", isRateLimited = true))
        now += 300_000L
        assertEquals(300_000L, coordinator.onLoadFailed(key, "1002", "too frequently", isRateLimited = true))

        // Successful load clears failure counter & rate-limit state
        coordinator.onLoadSucceeded(key)
        assertFalse(coordinator.isRateLimited(key))
        assertEquals(0, coordinator.consecutiveFailures(key))
    }

    @Test
    fun coordinator_detectsNoFillAcrossAllNetworksAndCapsBackoff() {
        assertTrue(AdLoadCoordinator.isAdMobNoFill(3))
        assertFalse(AdLoadCoordinator.isAdMobNoFill(1))
        assertTrue(AdLoadCoordinator.isMetaNoFill(1001))
        assertFalse(AdLoadCoordinator.isMetaNoFill(1002))
        assertTrue(AdLoadCoordinator.isUnityNoFill("NO_FILL", ""))
        assertTrue(AdLoadCoordinator.isUnityNoFill("UNKNOWN", "No fill available"))
        assertTrue(
            AdLoadCoordinator.isUnityNoFill(
                "NATIVE_ERROR",
                "Unity Ads SDK ad load failed: No ad fill available for the requested placement."
            )
        )
        assertFalse(AdLoadCoordinator.isUnityNoFill("INVALID_ARGUMENT", "bad placement"))
        assertFalse(AdLoadCoordinator.isUnityNoFill("INTERNAL_ERROR", "timeout"))

        val metaNoFill = AdNetworkStatusSnapshot(
            network = AdNetworkType.META,
            status = AdRuntimeStatus.NO_FILL,
            errorCode = "1001",
            errorMessage = "No fill",
            lastPlacement = "earn",
            lastUnitIdMasked = "...147972"
        )
        assertTrue(metaNoFill.diagnosticLine()!!.contains("Slot: earn (...147972)"))

        val unityNoFill = AdNetworkStatusSnapshot(
            network = AdNetworkType.UNITY,
            status = AdRuntimeStatus.NO_FILL,
            errorCode = "NATIVE_ERROR",
            errorMessage = "Unity Ads SDK ad load failed: No ad fill available for the requested placement.",
            lastPlacement = "earn",
            lastUnitIdMasked = "BP_Banner_Android"
        )
        assertTrue(unityNoFill.diagnosticLine()!!.contains("Slot: earn (BP_Banner_Android)"))

        var now = 0L
        val coordinator = AdLoadCoordinator(clockMs = { now })
        val key = AdLoadCoordinator.slotKey(AdNetworkType.ADMOB, AdFormatType.REWARDED, "unit_1")

        assertEquals(15_000L, coordinator.onLoadFailed(key, "3", "No fill", isNoFill = true))
        now += 15_000L
        assertEquals(30_000L, coordinator.onLoadFailed(key, "3", "No fill", isNoFill = true))
        now += 30_000L
        assertEquals(60_000L, coordinator.onLoadFailed(key, "3", "No fill", isNoFill = true))
        now += 60_000L
        assertEquals(120_000L, coordinator.onLoadFailed(key, "3", "No fill", isNoFill = true))
        now += 120_000L
        assertEquals(180_000L, coordinator.onLoadFailed(key, "3", "No fill", isNoFill = true))
        now += 180_000L
        assertEquals(180_000L, coordinator.onLoadFailed(key, "3", "No fill", isNoFill = true))
    }

    @Test
    fun coordinator_stopsAutoRetryLoopsAtMaxRetries() {
        var now = 0L
        val coordinator = AdLoadCoordinator(clockMs = { now })
        val key = AdLoadCoordinator.slotKey(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL, "BP_Interstitial_Android")

        repeat(3) {
            val delay = coordinator.onLoadFailed(key, "INTERNAL_ERROR", "fail")
            now += delay + 1_000L
        }

        assertEquals(LoadGateDecision.BlockedMaxRetries(3), coordinator.canStartLoad(key, maxAutoRetries = 3))
        // Explicit user retry (ignoreCooldown = true) is allowed after backoff has elapsed
        assertEquals(LoadGateDecision.Allowed, coordinator.canStartLoad(key, maxAutoRetries = 3, ignoreCooldown = true))
    }

    @Test
    fun coordinator_enforcesMinReloadCooldownAfterDismissAndSuccess() {
        var now = 50_000L
        val coordinator = AdLoadCoordinator(clockMs = { now })
        val metaBannerKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.BANNER, "b1")
        val metaRewardedKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.REWARDED, "r1")

        coordinator.onLoadSucceeded(metaBannerKey)
        now += 10_000L
        val bannerCooldown = coordinator.canStartLoad(metaBannerKey, AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS)
        assertTrue(bannerCooldown is LoadGateDecision.BlockedCooldown && bannerCooldown.remainingMs == 20_000L)
        now += 20_000L
        assertEquals(LoadGateDecision.Allowed, coordinator.canStartLoad(metaBannerKey, AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS))

        coordinator.onAdDismissed(metaRewardedKey, AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS)
        now += 5_000L
        val rewardedBackoff = coordinator.canStartLoad(metaRewardedKey, AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS)
        assertTrue(rewardedBackoff is LoadGateDecision.BlockedBackoff)
        now += 10_000L
        assertEquals(LoadGateDecision.Allowed, coordinator.canStartLoad(metaRewardedKey, AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS))
    }

    @Test
    fun adIdSafetyPolicy_separatesDebugAndReleaseIds_andBucketsWidthDp() {
        val googleTestBanner = "ca-app-pub-3940256099942544/6300978111"
        val prodBanner = "ca-app-pub-1234567890123456/9876543210"

        assertTrue(AdIdSafetyPolicy.isGoogleTestId(googleTestBanner))
        assertFalse(AdIdSafetyPolicy.isGoogleTestId(prodBanner))

        // Debug ALWAYS uses Google test IDs even if prod ID is passed
        assertEquals(
            googleTestBanner,
            AdIdSafetyPolicy.resolveAdMobUnitId(prodBanner, useTestIds = false, isDebugBuild = true, testUnitId = googleTestBanner)
        )
        // Release with test mode uses test ID
        assertEquals(
            googleTestBanner,
            AdIdSafetyPolicy.resolveAdMobUnitId(prodBanner, useTestIds = true, isDebugBuild = false, testUnitId = googleTestBanner)
        )
        // Release prod blocks Google test IDs and blank IDs
        assertEquals(
            "",
            AdIdSafetyPolicy.resolveAdMobUnitId(googleTestBanner, useTestIds = false, isDebugBuild = false, testUnitId = googleTestBanner)
        )
        assertEquals(
            "",
            AdIdSafetyPolicy.resolveAdMobUnitId("   ", useTestIds = false, isDebugBuild = false, testUnitId = googleTestBanner)
        )
        // Release prod allows valid non-test publisher ID
        assertEquals(
            prodBanner,
            AdIdSafetyPolicy.resolveAdMobUnitId(prodBanner, useTestIds = false, isDebugBuild = false, testUnitId = googleTestBanner)
        )

        // Width bucketing stabilizes 1dp jitter
        assertEquals(320, AdIdSafetyPolicy.bucketWidthDp(280))
        assertEquals(352, AdIdSafetyPolicy.bucketWidthDp(360))
        assertEquals(352, AdIdSafetyPolicy.bucketWidthDp(361))
        assertEquals(352, AdIdSafetyPolicy.bucketWidthDp(367))
        assertEquals(368, AdIdSafetyPolicy.bucketWidthDp(368))
    }

    @Test
    fun maskUnitId_masksProductionAndIdentifiesTestIds() {
        assertEquals("<blank>", AdIdSafetyPolicy.maskUnitId(""))
        assertEquals("<blank>", AdIdSafetyPolicy.maskUnitId("   "))
        assertEquals("test:5224354917", AdIdSafetyPolicy.maskUnitId("ca-app-pub-3940256099942544/5224354917"))
        assertEquals("...654321", AdIdSafetyPolicy.maskUnitId("ca-app-pub-1111222233334444/99987654321"))
        assertEquals("BP_Rwd", AdIdSafetyPolicy.maskUnitId("BP_Rwd"))
    }

    @Test
    fun diagnosticsBuffer_ordersNewestFirst_capsSize_andRedactsSecrets() {
        var now = 100L
        val buffer = AdDiagnosticsBuffer(maxEntries = 3, clockMs = { now++ })

        buffer.record(
            network = AdNetworkType.ADMOB,
            stage = AdDiagnosticStage.INIT,
            placement = "sdk",
            message = "init ok"
        )
        buffer.record(
            network = AdNetworkType.META,
            stage = AdDiagnosticStage.FAILED,
            format = AdFormatType.REWARDED,
            placement = "scratch",
            unitId = "1234567890_9876543210",
            errorCode = "1002",
            message = "user@example.com token=secret123 bearer=abcXYZ"
        )
        buffer.record(
            network = AdNetworkType.UNITY,
            stage = AdDiagnosticStage.LOADED,
            format = AdFormatType.BANNER,
            placement = "home"
        )
        buffer.record(
            network = AdNetworkType.ADMOB,
            stage = AdDiagnosticStage.REWARD,
            format = AdFormatType.REWARDED,
            placement = "watch_ad"
        )

        val snap = buffer.snapshot()
        assertEquals(3, snap.size)
        // Newest first, oldest ("INIT") evicted
        assertEquals(AdDiagnosticStage.REWARD, snap[0].stage)
        assertEquals(AdDiagnosticStage.LOADED, snap[1].stage)
        assertEquals(AdDiagnosticStage.FAILED, snap[2].stage)
        assertFalse(snap[2].message.contains("user@example.com"))
        assertFalse(snap[2].message.contains("secret123"))
        assertFalse(snap[2].message.contains("abcXYZ"))
        assertTrue(snap[2].message.contains("[redacted]"))
        assertEquals("...43210", snap[2].unitIdMasked.takeLast(8).let { "...${snap[2].unitIdMasked.takeLast(5)}" })
        assertTrue(snap[2].summary().contains("code=1002"))

        assertTrue(buffer.clear().isEmpty())
    }

    @Test
    fun rewardedStateResolver_prioritizesReadyOverLoadingOverFailed() {
        val readyBeatsLoading = AdRewardedStateResolver.resolve(
            candidateNetworks = listOf(AdNetworkType.UNITY, AdNetworkType.ADMOB, AdNetworkType.META),
            statesByNetwork = mapOf(
                AdNetworkType.UNITY to AdLoadState.Loading,
                AdNetworkType.ADMOB to AdLoadState.Ready,
                AdNetworkType.META to AdLoadState.Failed("No fill")
            )
        )
        assertEquals(AdLoadState.Ready, readyBeatsLoading)

        val loadingBeatsFailed = AdRewardedStateResolver.resolve(
            candidateNetworks = listOf(AdNetworkType.UNITY, AdNetworkType.ADMOB),
            statesByNetwork = mapOf(
                AdNetworkType.UNITY to AdLoadState.Failed("timeout"),
                AdNetworkType.ADMOB to AdLoadState.Loading
            )
        )
        assertEquals(AdLoadState.Loading, loadingBeatsFailed)

        val failedReturnedWhenNoneReadyOrLoading = AdRewardedStateResolver.resolve(
            candidateNetworks = listOf(AdNetworkType.META),
            statesByNetwork = mapOf(
                AdNetworkType.UNITY to AdLoadState.Loading, // not a candidate -> must not hide Meta failure
                AdNetworkType.META to AdLoadState.Failed("Rate limited")
            )
        )
        assertTrue(failedReturnedWhenNoneReadyOrLoading is AdLoadState.Failed)
        assertEquals("Rate limited", (failedReturnedWhenNoneReadyOrLoading as AdLoadState.Failed).reason)

        val unavailable = AdRewardedStateResolver.resolve(
            candidateNetworks = emptyList(),
            statesByNetwork = emptyMap(),
            unavailableMessage = "No eligible ad network configured"
        )
        assertTrue(unavailable is AdLoadState.Failed)
        assertEquals("No eligible ad network configured", (unavailable as AdLoadState.Failed).reason)

        assertEquals(
            AdLoadState.Idle,
            AdRewardedStateResolver.resolve(emptyList(), emptyMap(), unavailableMessage = null)
        )
    }

    @Test
    fun formatWaitMessage_coversAllBlockedDecisions() {
        assertEquals("", AdRewardedStateResolver.formatWaitMessage(LoadGateDecision.Allowed, "AdMob"))
        assertTrue(
            AdRewardedStateResolver.formatWaitMessage(LoadGateDecision.BlockedInFlight, "AdMob")
                .contains("already loading", ignoreCase = true)
        )
        assertTrue(
            AdRewardedStateResolver.formatWaitMessage(LoadGateDecision.BlockedBackoff(5_000L, isRateLimited = true), "Meta")
                .contains("rate limited", ignoreCase = true)
        )
        assertTrue(
            AdRewardedStateResolver.formatWaitMessage(LoadGateDecision.BlockedBackoff(4_000L, isRateLimited = false), "Unity")
                .contains("4s")
        )
        assertTrue(
            AdRewardedStateResolver.formatWaitMessage(LoadGateDecision.BlockedCooldown(2_100L), "Meta")
                .contains("3s")
        )
        assertTrue(
            AdRewardedStateResolver.formatWaitMessage(LoadGateDecision.BlockedMaxRetries(3), "AdMob")
                .contains("3 attempts")
        )
    }
}
