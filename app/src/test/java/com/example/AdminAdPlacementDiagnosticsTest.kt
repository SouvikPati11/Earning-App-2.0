package com.example

import com.example.core.AdLoadCoordinator
import com.example.core.LoadGateDecision
import com.example.data.model.AdFormatType
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdPlacementConfig
import com.example.data.model.AdPlacementKeys
import com.example.domain.AdResolutionDiagnosticCode
import com.example.domain.AdsWaterfallPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminAdPlacementDiagnosticsTest {

    private fun baseSettings(
        fallbackEnabled: Boolean = false,
        admobEnabled: Boolean = true,
        unityEnabled: Boolean = true,
        metaEnabled: Boolean = true,
        admobTestMode: Boolean = false,
        admobCashApproved: Boolean = true,
        unityCashApproved: Boolean = true,
        metaCashApproved: Boolean = true,
        rewardedUnitId: String = "ca-app-pub-1111111111111111/2222222222",
        unityGameId: String = "800500675",
        unityRewardedPlacement: String = "BP_Rewarded_Android",
        metaPlacementRewarded: String = "123456789_987654321",
        placementConfigs: Map<String, AdPlacementConfig> = emptyMap()
    ): AdMobSettingsPayload = AdMobSettingsPayload(
        adsEnabled = true,
        rewardedEnabled = true,
        bannerEnabled = true,
        interstitialEnabled = true,
        fallbackEnabled = fallbackEnabled,
        admobEnabled = admobEnabled,
        unityEnabled = unityEnabled,
        metaEnabled = metaEnabled,
        admobTestMode = admobTestMode,
        unityTestMode = false,
        metaTestMode = false,
        admobCashRewardPolicyApproved = admobCashApproved,
        unityCashRewardPolicyApproved = unityCashApproved,
        metaCashRewardPolicyApproved = metaCashApproved,
        rewardedUnitId = rewardedUnitId,
        bannerUnitId = "ca-app-pub-1111111111111111/3333333333",
        unityGameId = unityGameId,
        unityRewardedPlacement = unityRewardedPlacement,
        metaPlacementRewarded = metaPlacementRewarded,
        priorityOrder = listOf("UNITY", "ADMOB", "META"),
        placementConfigs = placementConfigs
    )

    @Test
    fun `default settings enable AdMob SSV rewarded while keeping unverified networks false`() {
        val defaults = AdMobSettingsPayload()
        assertTrue(defaults.admobCashRewardPolicyApproved)
        assertFalse(defaults.unityCashRewardPolicyApproved)
        assertFalse(defaults.metaCashRewardPolicyApproved)
    }

    @Test
    fun `fallbackEnabled false strictly honors Admin selection and never silently falls back`() {
        val settings = baseSettings(
            fallbackEnabled = false,
            unityEnabled = false, // Selected network disabled
            admobEnabled = true,  // Backup network is ready & valid
            metaEnabled = true,
            placementConfigs = mapOf(
                AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                    key = AdPlacementKeys.WATCH_AD,
                    displayName = "Watch Ad",
                    category = "REWARD",
                    enabled = true,
                    network = AdNetworkType.UNITY.name,
                    format = AdFormatType.REWARDED.name
                )
            )
        )
        val res = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = settings,
            isCashRewardPlacement = true
        )
        assertTrue(res.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.NETWORK_DISABLED, res.diagnosticCode)
        assertEquals(
            mapOf(AdNetworkType.UNITY to AdResolutionDiagnosticCode.NETWORK_DISABLED),
            res.networkReasons
        )
    }

    @Test
    fun `all seven diagnostic codes are emitted accurately`() {
        // 1. NETWORK_DISABLED
        val netDisabled = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = baseSettings(
                fallbackEnabled = false,
                metaEnabled = false,
                placementConfigs = mapOf(
                    AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                        key = AdPlacementKeys.WATCH_AD,
                        displayName = "Watch Ad",
                        category = "REWARD",
                        enabled = true,
                        network = AdNetworkType.META.name,
                        format = AdFormatType.REWARDED.name
                    )
                )
            )
        )
        assertEquals(AdResolutionDiagnosticCode.NETWORK_DISABLED, netDisabled.diagnosticCode)

        // 2. PLACEMENT_DISABLED
        val placementDisabled = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = baseSettings(
                placementConfigs = mapOf(
                    AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                        key = AdPlacementKeys.WATCH_AD,
                        displayName = "Watch Ad",
                        category = "REWARD",
                        enabled = false,
                        network = AdNetworkType.ADMOB.name,
                        format = AdFormatType.REWARDED.name
                    )
                )
            )
        )
        assertEquals(AdResolutionDiagnosticCode.PLACEMENT_DISABLED, placementDisabled.diagnosticCode)

        // 3. MISSING_AD_UNIT_ID
        val missingUnit = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = baseSettings(
                fallbackEnabled = false,
                metaPlacementRewarded = "",
                placementConfigs = mapOf(
                    AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                        key = AdPlacementKeys.WATCH_AD,
                        displayName = "Watch Ad",
                        category = "REWARD",
                        enabled = true,
                        network = AdNetworkType.META.name,
                        format = AdFormatType.REWARDED.name
                    )
                )
            )
        )
        assertEquals(AdResolutionDiagnosticCode.MISSING_AD_UNIT_ID, missingUnit.diagnosticCode)

        // 4. INVALID_CONFIGURATION (Google test publisher ID in production mode)
        val invalidTestId = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = baseSettings(
                fallbackEnabled = false,
                admobTestMode = false,
                rewardedUnitId = "ca-app-pub-3940256099942544/5224354917",
                placementConfigs = mapOf(
                    AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                        key = AdPlacementKeys.WATCH_AD,
                        displayName = "Watch Ad",
                        category = "REWARD",
                        enabled = true,
                        network = AdNetworkType.ADMOB.name,
                        format = AdFormatType.REWARDED.name
                    )
                )
            ),
            forceTestMode = false
        )
        assertEquals(AdResolutionDiagnosticCode.INVALID_CONFIGURATION, invalidTestId.diagnosticCode)

        // 5. PROVIDER_POLICY_RESTRICTED (Admin explicitly turned rewarded eligibility OFF)
        val policyRestricted = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = baseSettings(
                fallbackEnabled = false,
                admobCashApproved = false,
                placementConfigs = mapOf(
                    AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                        key = AdPlacementKeys.WATCH_AD,
                        displayName = "Watch Ad",
                        category = "REWARD",
                        enabled = true,
                        network = AdNetworkType.ADMOB.name,
                        format = AdFormatType.REWARDED.name
                    )
                )
            ),
            isCashRewardPlacement = true
        )
        assertEquals(AdResolutionDiagnosticCode.PROVIDER_POLICY_RESTRICTED, policyRestricted.diagnosticCode)

        // 6. SERVER_VERIFICATION_REQUIRED (Unity/Meta selected on SSV-gated claim)
        val ssvRequired = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.TASKS,
            settings = baseSettings(
                fallbackEnabled = false,
                placementConfigs = mapOf(
                    AdPlacementKeys.TASKS to AdPlacementConfig(
                        key = AdPlacementKeys.TASKS,
                        displayName = "Task Reward",
                        category = "REWARD",
                        enabled = true,
                        network = AdNetworkType.UNITY.name,
                        format = AdFormatType.REWARDED.name
                    )
                )
            ),
            isCashRewardPlacement = true,
            verifiedOnly = true
        )
        assertEquals(AdResolutionDiagnosticCode.SERVER_VERIFICATION_REQUIRED, ssvRequired.diagnosticCode)

        // 7. NO_ELIGIBLE_NETWORK (mixed failure reasons across fallback networks)
        val mixedFailure = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = baseSettings(
                fallbackEnabled = true,
                unityEnabled = false,             // NETWORK_DISABLED
                admobCashApproved = false,        // PROVIDER_POLICY_RESTRICTED
                metaPlacementRewarded = "",       // MISSING_AD_UNIT_ID
                placementConfigs = mapOf(
                    AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                        key = AdPlacementKeys.WATCH_AD,
                        displayName = "Watch Ad",
                        category = "REWARD",
                        enabled = true,
                        network = AdNetworkType.UNITY.name,
                        format = AdFormatType.REWARDED.name
                    )
                )
            ),
            isCashRewardPlacement = true
        )
        assertEquals(AdResolutionDiagnosticCode.NO_ELIGIBLE_NETWORK, mixedFailure.diagnosticCode)
        assertTrue(mixedFailure.message.contains("NETWORK_DISABLED"))
        assertTrue(mixedFailure.message.contains("PROVIDER_POLICY_RESTRICTED"))
        assertTrue(mixedFailure.message.contains("MISSING_AD_UNIT_ID"))
    }

    @Test
    fun `resolveUnitStatusLabel surfaces SSV, policy, test-in-prod, and disabled states`() {
        val cfg = AdPlacementConfig(
            key = AdPlacementKeys.TASKS,
            displayName = "Task Reward",
            category = "REWARD",
            enabled = true,
            network = AdNetworkType.UNITY.name,
            format = AdFormatType.REWARDED.name
        )
        assertEquals(
            "Needs SSV",
            AdsWaterfallPolicy.resolveUnitStatusLabel(cfg, baseSettings(), isCashRewardPlacement = true, verifiedOnly = true)
        )
        assertEquals(
            "Policy OFF",
            AdsWaterfallPolicy.resolveUnitStatusLabel(
                cfg.copy(key = AdPlacementKeys.WATCH_AD, network = AdNetworkType.ADMOB.name),
                baseSettings(admobCashApproved = false),
                isCashRewardPlacement = true,
                verifiedOnly = false
            )
        )
        assertEquals(
            "Test ID in Prod",
            AdsWaterfallPolicy.resolveUnitStatusLabel(
                cfg.copy(key = AdPlacementKeys.WATCH_AD, network = AdNetworkType.ADMOB.name),
                baseSettings(admobTestMode = false, rewardedUnitId = "ca-app-pub-3940256099942544/5224354917"),
                isCashRewardPlacement = true,
                verifiedOnly = false
            )
        )
        assertEquals(
            "Disabled",
            AdsWaterfallPolicy.resolveUnitStatusLabel(
                cfg.copy(enabled = false),
                baseSettings()
            )
        )
        val valid = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = baseSettings(
                fallbackEnabled = false,
                placementConfigs = mapOf(
                    AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                        key = AdPlacementKeys.WATCH_AD,
                        displayName = "Watch Ad",
                        category = "REWARD",
                        enabled = true,
                        network = AdNetworkType.ADMOB.name,
                        format = AdFormatType.REWARDED.name
                    )
                )
            ),
            isCashRewardPlacement = true,
            verifiedOnly = true
        )
        assertNull(valid.diagnosticCode)
        assertEquals(listOf(AdNetworkType.ADMOB), valid.candidates.map { it.network })
    }

    @Test
    fun `AdLoadCoordinator blocks rapid manual retries during Meta NO_FILL backoff to prevent 1002`() {
        var nowMs = 1_000L
        val coordinator = AdLoadCoordinator(clockMs = { nowMs })
        val key = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.REWARDED, "meta_rew_1")

        assertEquals(
            LoadGateDecision.Allowed,
            coordinator.canStartLoad(
                key = key,
                minReloadIntervalMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
                ignoreCooldown = true,
                manualRetryFloorMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
                respectBackoffOnManualRetry = true
            )
        )
        coordinator.onLoadStarted(key)
        val delayMs = coordinator.onLoadFailed(
            key = key,
            errorCode = "1001",
            errorMessage = "No fill",
            isNoFill = true,
            isRateLimited = false
        )
        assertTrue(delayMs >= AdLoadCoordinator.NO_FILL_BASE_BACKOFF_MS)

        // Rapid manual tap 4 seconds later must still be blocked when respectBackoffOnManualRetry = true
        nowMs += 4_000L
        val blocked = coordinator.canStartLoad(
            key = key,
            minReloadIntervalMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
            ignoreCooldown = true,
            manualRetryFloorMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
            respectBackoffOnManualRetry = true
        )
        assertTrue("Expected BlockedBackoff but got $blocked", blocked is LoadGateDecision.BlockedBackoff)

        // Once backoff window expires, manual retry is allowed again
        nowMs += delayMs
        assertEquals(
            LoadGateDecision.Allowed,
            coordinator.canStartLoad(
                key = key,
                minReloadIntervalMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
                ignoreCooldown = true,
                manualRetryFloorMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
                respectBackoffOnManualRetry = true
            )
        )
    }

    @Test
    fun `enabledNetworks independently enables or disables networks per placement`() {
        val allAllowed = AdPlacementConfig(
            key = AdPlacementKeys.WATCH_AD,
            displayName = "Watch Ad",
            category = "REWARD",
            enabled = true,
            network = AdNetworkType.UNITY.name,
            format = AdFormatType.REWARDED.name,
            enabledNetworks = emptyList()
        )
        assertTrue(allAllowed.isNetworkEnabledForPlacement(AdNetworkType.ADMOB))
        assertTrue(allAllowed.isNetworkEnabledForPlacement(AdNetworkType.UNITY))
        assertTrue(allAllowed.isNetworkEnabledForPlacement(AdNetworkType.META))

        val onlyAdMobAndMeta = allAllowed.copy(enabledNetworks = listOf("ADMOB", "META"))
        assertTrue(onlyAdMobAndMeta.isNetworkEnabledForPlacement(AdNetworkType.ADMOB))
        assertFalse(onlyAdMobAndMeta.isNetworkEnabledForPlacement(AdNetworkType.UNITY))
        assertTrue(onlyAdMobAndMeta.isNetworkEnabledForPlacement(AdNetworkType.META))

        // Preferred UNITY is disabled for this placement, fallback OFF -> NETWORK_DISABLED (no silent switch)
        val noFallback = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = baseSettings(
                fallbackEnabled = false,
                placementConfigs = mapOf(AdPlacementKeys.WATCH_AD to onlyAdMobAndMeta)
            ),
            isCashRewardPlacement = true
        )
        assertTrue(noFallback.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.NETWORK_DISABLED, noFallback.diagnosticCode)
        assertEquals(
            mapOf(AdNetworkType.UNITY to AdResolutionDiagnosticCode.NETWORK_DISABLED),
            noFallback.networkReasons
        )

        // Fallback ON -> skips UNITY (disabled for placement) and resolves ADMOB, META
        val withFallback = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = baseSettings(
                fallbackEnabled = true,
                placementConfigs = mapOf(AdPlacementKeys.WATCH_AD to onlyAdMobAndMeta)
            ),
            isCashRewardPlacement = true
        )
        assertNull(withFallback.diagnosticCode)
        assertEquals(
            listOf(AdNetworkType.ADMOB, AdNetworkType.META),
            withFallback.candidates.map { it.network }
        )

        // Status label reflects placement-level disable
        assertEquals(
            "Network OFF",
            AdsWaterfallPolicy.resolveUnitStatusLabel(
                onlyAdMobAndMeta,
                baseSettings(fallbackEnabled = false),
                isCashRewardPlacement = true,
                verifiedOnly = false
            )
        )
    }

    @Test
    fun `Unity rewarded playback resolves without S2S while cash and SSV claims remain restricted`() {
        val unityPlaybackSettings = baseSettings(
            fallbackEnabled = false,
            unityEnabled = true,
            unityCashApproved = false,
            placementConfigs = mapOf(
                AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                    key = AdPlacementKeys.WATCH_AD,
                    displayName = "Watch Ad",
                    category = "REWARD",
                    enabled = true,
                    network = AdNetworkType.UNITY.name,
                    format = AdFormatType.REWARDED.name
                )
            )
        )

        // Basic SDK playback (non-cash, no SSV) resolves Unity normally without S2S or cash-policy flag
        val playbackRes = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = unityPlaybackSettings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = false,
            verifiedOnly = false
        )
        assertNull(playbackRes.diagnosticCode)
        assertEquals(listOf(AdNetworkType.UNITY), playbackRes.candidates.map { it.network })

        // Cash-reward claim remains blocked until explicitly approved by Admin
        val cashRes = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = unityPlaybackSettings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = true,
            verifiedOnly = false
        )
        assertTrue(cashRes.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.PROVIDER_POLICY_RESTRICTED, cashRes.diagnosticCode)

        // SSV-verified task claims remain restricted to verified server flow (AdMob ECDSA SSV)
        val ssvRes = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.TASKS,
            settings = unityPlaybackSettings.copy(
                unityCashRewardPolicyApproved = true,
                placementConfigs = mapOf(
                    AdPlacementKeys.TASKS to AdPlacementConfig(
                        key = AdPlacementKeys.TASKS,
                        displayName = "Task Reward",
                        category = "REWARD",
                        enabled = true,
                        network = AdNetworkType.UNITY.name,
                        format = AdFormatType.REWARDED.name
                    )
                )
            ),
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = true,
            verifiedOnly = true
        )
        assertTrue(ssvRes.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.SERVER_VERIFICATION_REQUIRED, ssvRes.diagnosticCode)
    }

    @Test
    fun `Unity task claims stay fail-closed until server confirms UNITY_S2S_SECRET while Meta remains blocked`() {
        val taskUnityCfg = AdPlacementConfig(
            key = AdPlacementKeys.TASKS,
            displayName = "Task Reward",
            category = "REWARD",
            enabled = true,
            network = AdNetworkType.UNITY.name,
            format = AdFormatType.REWARDED.name,
            enabledNetworks = listOf("UNITY")
        )
        val settings = baseSettings(
            fallbackEnabled = false,
            unityEnabled = true,
            unityCashApproved = true,
            placementConfigs = mapOf(AdPlacementKeys.TASKS to taskUnityCfg)
        )

        // Default fail-closed (server S2S not confirmed)
        val blocked = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.TASKS,
            settings = settings,
            isCashRewardPlacement = true,
            verifiedOnly = true
        )
        assertTrue(blocked.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.SERVER_VERIFICATION_REQUIRED, blocked.diagnosticCode)
        assertEquals(
            "Needs SSV",
            AdsWaterfallPolicy.resolveUnitStatusLabel(taskUnityCfg, settings, isCashRewardPlacement = true, verifiedOnly = true)
        )

        // Server confirms UNITY_S2S_SECRET configured -> Unity allowed for verified task claims
        val verified = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.TASKS,
            settings = settings,
            isCashRewardPlacement = true,
            verifiedOnly = true,
            unityS2sVerified = true
        )
        assertNull(verified.diagnosticCode)
        assertEquals(listOf(AdNetworkType.UNITY), verified.candidates.map { it.network })
        assertEquals(
            "Default ID",
            AdsWaterfallPolicy.resolveUnitStatusLabel(
                taskUnityCfg,
                settings,
                isCashRewardPlacement = true,
                verifiedOnly = true,
                unityS2sVerified = true
            )
        )

        // Meta remains blocked for task claims even when unityS2sVerified = true
        val taskMetaCfg = taskUnityCfg.copy(network = AdNetworkType.META.name, enabledNetworks = listOf("META"))
        val metaBlocked = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.TASKS,
            settings = settings.copy(placementConfigs = mapOf(AdPlacementKeys.TASKS to taskMetaCfg)),
            isCashRewardPlacement = true,
            verifiedOnly = true,
            unityS2sVerified = true
        )
        assertTrue(metaBlocked.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.SERVER_VERIFICATION_REQUIRED, metaBlocked.diagnosticCode)
    }

    @Test
    fun `pending verification state and fail-closed SSV availability preserve all-three-network Watch Ad resolution`() {
        val defaults = com.example.data.repository.EarningRepository.AdVerificationAvailability()
        assertTrue(defaults.admob)
        assertFalse(defaults.unity)
        assertFalse(defaults.meta)

        val pendingErr = com.example.data.repository.EarningRepository.AdRewardVerificationPendingException(
            adNetwork = "META",
            pendingId = "pend_u1_claim1",
            message = "Waiting for META server verification"
        )
        assertEquals("META", pendingErr.adNetwork)
        assertEquals("pend_u1_claim1", pendingErr.pendingId)

        val allThreeWatch = baseSettings(
            fallbackEnabled = true,
            unityEnabled = true,
            admobEnabled = true,
            metaEnabled = true,
            unityCashApproved = true,
            admobCashApproved = true,
            metaCashApproved = true,
            placementConfigs = mapOf(
                AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                    key = AdPlacementKeys.WATCH_AD,
                    displayName = "Watch Ad",
                    category = "REWARD",
                    enabled = true,
                    network = AdNetworkType.META.name,
                    format = AdFormatType.REWARDED.name,
                    enabledNetworks = listOf("META", "UNITY", "ADMOB")
                )
            )
        )
        val res = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = allThreeWatch,
            isCashRewardPlacement = true,
            verifiedOnly = false
        )
        assertNull(res.diagnosticCode)
        assertEquals(
            listOf(AdNetworkType.META, AdNetworkType.UNITY, AdNetworkType.ADMOB),
            res.candidates.map { it.network }
        )

        val pendingUi = com.example.ui.viewmodel.AdRewardVerificationState.Pending(
            adUnitId = "meta_rew_1",
            claimId = "claim_1",
            reason = "Waiting for META verification",
            adNetwork = AdNetworkType.META,
            pendingId = "pend_u1_claim1",
            attempt = 1
        )
        assertEquals(AdNetworkType.META, pendingUi.adNetwork)
        assertEquals("pend_u1_claim1", pendingUi.pendingId)
        assertEquals(1, pendingUi.attempt)
    }

    @Test
    fun `debug forceTestMode falls back from restricted Unity and Meta to AdMob even when prod unit ID is blank`() {
        val watchCfg = AdPlacementConfig(
            key = AdPlacementKeys.WATCH_AD,
            displayName = "Reward Video Ads",
            category = "REWARD",
            enabled = true,
            network = AdNetworkType.UNITY.name,
            format = AdFormatType.REWARDED.name
        )
        val settings = baseSettings(
            fallbackEnabled = true,
            admobEnabled = true,
            unityEnabled = true,
            metaEnabled = true,
            admobTestMode = false,
            admobCashApproved = true,
            unityCashApproved = false,
            metaCashApproved = false,
            rewardedUnitId = "",
            placementConfigs = mapOf(AdPlacementKeys.WATCH_AD to watchCfg)
        )

        val releaseRes = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = settings,
            isCashRewardPlacement = true,
            forceTestMode = false
        )
        assertTrue(releaseRes.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.NO_ELIGIBLE_NETWORK, releaseRes.diagnosticCode)
        assertEquals(AdResolutionDiagnosticCode.PROVIDER_POLICY_RESTRICTED, releaseRes.networkReasons[AdNetworkType.UNITY])
        assertEquals(AdResolutionDiagnosticCode.MISSING_AD_UNIT_ID, releaseRes.networkReasons[AdNetworkType.ADMOB])
        assertEquals(AdResolutionDiagnosticCode.PROVIDER_POLICY_RESTRICTED, releaseRes.networkReasons[AdNetworkType.META])

        val debugRes = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = settings,
            isCashRewardPlacement = true,
            forceTestMode = true
        )
        assertNull(debugRes.diagnosticCode)
        assertEquals(listOf(AdNetworkType.ADMOB), debugRes.candidates.map { it.network })
        assertTrue(debugRes.candidates.first().useTestMode)

        assertEquals(
            "Test Mode",
            AdsWaterfallPolicy.resolveUnitStatusLabel(
                placement = watchCfg.copy(network = AdNetworkType.ADMOB.name),
                settings = settings,
                isCashRewardPlacement = true,
                forceTestMode = true
            )
        )
    }
}


