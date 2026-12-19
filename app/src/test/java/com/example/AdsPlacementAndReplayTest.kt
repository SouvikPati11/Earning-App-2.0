package com.example

import com.example.data.model.AdFormatType
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdPlacementConfig
import com.example.data.model.AdPlacementKeys
import com.example.domain.AdsWaterfallPolicy
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdsPlacementAndReplayTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun multiNetworkSettings(
        unityRewardApproved: Boolean = false,
        admobRewardApproved: Boolean = false,
        metaRewardApproved: Boolean = false,
        fallbackEnabled: Boolean = false
    ): AdMobSettingsPayload {
        val placements = linkedMapOf(
            AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                key = AdPlacementKeys.WATCH_AD,
                displayName = "Reward Video Ads",
                category = "REWARD",
                enabled = true,
                network = AdNetworkType.UNITY.name,
                format = AdFormatType.REWARDED.name,
                adUnitId = "unity_reward_video_custom"
            ),
            AdPlacementKeys.SCRATCH_CARD to AdPlacementConfig(
                key = AdPlacementKeys.SCRATCH_CARD,
                displayName = "Scratch Card Ads",
                category = "REWARD",
                enabled = true,
                network = AdNetworkType.META.name,
                format = AdFormatType.REWARDED.name,
                adUnitId = "meta_scratch_rewarded_123"
            ),
            AdPlacementKeys.DAILY_CHECKIN to AdPlacementConfig(
                key = AdPlacementKeys.DAILY_CHECKIN,
                displayName = "Daily Check-in Page",
                category = "PAGE",
                enabled = true,
                network = AdNetworkType.ADMOB.name,
                format = AdFormatType.MEDIUM_RECTANGLE.name,
                adUnitId = "ca-app-pub-111/checkin_mrec"
            ),
            AdPlacementKeys.EARN to AdPlacementConfig(
                key = AdPlacementKeys.EARN,
                displayName = "Earn Page",
                category = "PAGE",
                enabled = true,
                network = AdNetworkType.META.name,
                format = AdFormatType.NATIVE.name,
                adUnitId = "meta_earn_native_456"
            ),
            AdPlacementKeys.GAME to AdPlacementConfig(
                key = AdPlacementKeys.GAME,
                displayName = "Game Page",
                category = "PAGE",
                enabled = true,
                network = AdNetworkType.UNITY.name,
                format = AdFormatType.BANNER.name,
                adUnitId = "unity_game_banner_custom"
            ),
            AdPlacementKeys.TIC_TAC_TOE to AdPlacementConfig(
                key = AdPlacementKeys.TIC_TAC_TOE,
                displayName = "Tic Tac Toe Ads",
                category = "GAME",
                enabled = true,
                network = AdNetworkType.ADMOB.name,
                format = AdFormatType.INTERSTITIAL.name,
                adUnitId = "ca-app-pub-111/ttt_interstitial",
                frequencySeconds = 15L
            )
        )
        return AdMobSettingsPayload(
            adsEnabled = true,
            unityEnabled = true,
            admobEnabled = true,
            metaEnabled = true,
            unityTestMode = false,
            admobTestMode = false,
            metaTestMode = false,
            unityCashRewardPolicyApproved = unityRewardApproved,
            admobCashRewardPolicyApproved = admobRewardApproved,
            metaCashRewardPolicyApproved = metaRewardApproved,
            fallbackEnabled = fallbackEnabled,
            unityGameId = "800500675",
            unityBannerPlacement = "BP_Banner_Android",
            unityInterstitialPlacement = "BP_Interstitial_Android",
            unityRewardedPlacement = "BP_Rewarded_Android",
            bannerUnitId = "ca-app-pub-111/default_banner",
            interstitialUnitId = "ca-app-pub-111/default_inter",
            rewardedUnitId = "ca-app-pub-111/default_reward",
            admobNativeUnitId = "ca-app-pub-111/default_native",
            metaPlacementBanner = "meta_default_banner",
            metaPlacementInterstitial = "meta_default_inter",
            metaPlacementRewarded = "meta_default_reward",
            metaPlacementNative = "meta_default_native",
            metaPlacementNativeBanner = "meta_default_native_banner",
            placementConfigs = placements
        )
    }

    @Test
    fun allThreeNetworksCanBeEnabledSimultaneously() {
        val settings = multiNetworkSettings(
            unityRewardApproved = true,
            metaRewardApproved = true,
            admobRewardApproved = true
        )
        assertTrue(settings.isNetworkEnabled(AdNetworkType.UNITY))
        assertTrue(settings.isNetworkEnabled(AdNetworkType.ADMOB))
        assertTrue(settings.isNetworkEnabled(AdNetworkType.META))

        val watchAd = AdsWaterfallPolicy.resolvePlacementCandidates(
            AdPlacementKeys.WATCH_AD, settings, isCashRewardPlacement = true
        )
        val scratch = AdsWaterfallPolicy.resolvePlacementCandidates(
            AdPlacementKeys.SCRATCH_CARD, settings, isCashRewardPlacement = true
        )
        val checkin = AdsWaterfallPolicy.resolvePlacementCandidates(
            AdPlacementKeys.DAILY_CHECKIN, settings, isCashRewardPlacement = false
        )
        val earn = AdsWaterfallPolicy.resolvePlacementCandidates(
            AdPlacementKeys.EARN, settings, isCashRewardPlacement = false
        )
        val game = AdsWaterfallPolicy.resolvePlacementCandidates(
            AdPlacementKeys.GAME, settings, isCashRewardPlacement = false
        )
        val ttt = AdsWaterfallPolicy.resolvePlacementCandidates(
            AdPlacementKeys.TIC_TAC_TOE, settings, isCashRewardPlacement = false
        )

        assertEquals(AdNetworkType.UNITY, watchAd.single().network)
        assertEquals("unity_reward_video_custom", watchAd.single().unitId)

        assertEquals(AdNetworkType.META, scratch.single().network)
        assertEquals("meta_scratch_rewarded_123", scratch.single().unitId)

        assertEquals(AdNetworkType.ADMOB, checkin.single().network)
        assertEquals(AdFormatType.MEDIUM_RECTANGLE, checkin.single().format)
        assertEquals("ca-app-pub-111/checkin_mrec", checkin.single().unitId)

        assertEquals(AdNetworkType.META, earn.single().network)
        assertEquals(AdFormatType.NATIVE, earn.single().format)
        assertEquals("meta_earn_native_456", earn.single().unitId)

        assertEquals(AdNetworkType.UNITY, game.single().network)
        assertEquals(AdFormatType.BANNER, game.single().format)
        assertEquals("unity_game_banner_custom", game.single().unitId)

        assertEquals(AdNetworkType.ADMOB, ttt.single().network)
        assertEquals(AdFormatType.INTERSTITIAL, ttt.single().format)
        assertEquals("ca-app-pub-111/ttt_interstitial", ttt.single().unitId)
    }

    @Test
    fun blankPlacementUnitIdFallsBackToNetworkDefault() {
        val base = multiNetworkSettings()
        val updated = base.copy(
            placementConfigs = base.placementConfigs.toMutableMap().apply {
                put(
                    AdPlacementKeys.TIC_TAC_TOE,
                    base.placementConfigFor(AdPlacementKeys.TIC_TAC_TOE).copy(adUnitId = "")
                )
            }
        )
        val candidates = AdsWaterfallPolicy.resolvePlacementCandidates(
            AdPlacementKeys.TIC_TAC_TOE, updated
        )
        assertEquals("ca-app-pub-111/default_inter", candidates.single().unitId)
        assertEquals("Default ID", AdsWaterfallPolicy.resolveUnitStatusLabel(updated.placementConfigFor(AdPlacementKeys.TIC_TAC_TOE), updated))
    }

    @Test
    fun sdkFormatCompatibilityMatrixMatchesBundledAars() {
        // Supported combinations
        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.ADMOB, AdFormatType.BANNER))
        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.ADMOB, AdFormatType.MEDIUM_RECTANGLE))
        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.ADMOB, AdFormatType.NATIVE))
        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.ADMOB, AdFormatType.APP_OPEN))

        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.META, AdFormatType.BANNER))
        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.META, AdFormatType.MEDIUM_RECTANGLE))
        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.META, AdFormatType.NATIVE))
        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.META, AdFormatType.NATIVE_BANNER))

        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.UNITY, AdFormatType.BANNER))
        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.UNITY, AdFormatType.MEDIUM_RECTANGLE))
        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL))
        assertTrue(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.UNITY, AdFormatType.REWARDED))

        // Unsupported combinations
        assertFalse(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.UNITY, AdFormatType.NATIVE))
        assertFalse(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.UNITY, AdFormatType.NATIVE_BANNER))
        assertFalse(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.UNITY, AdFormatType.APP_OPEN))
        assertFalse(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.ADMOB, AdFormatType.NATIVE_BANNER))
        assertFalse(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.META, AdFormatType.APP_OPEN))
    }

    @Test
    fun cashRewardPolicyGateRemainsEnforcedWithoutBlockingPassiveFormats() {
        val unapproved = multiNetworkSettings(
            unityRewardApproved = false,
            admobRewardApproved = false,
            metaRewardApproved = false,
            fallbackEnabled = true
        )
        // Cash-convertible rewarded placements stay blocked until explicitly approved
        val watchAdCandidates = AdsWaterfallPolicy.resolvePlacementCandidates(
            AdPlacementKeys.WATCH_AD, unapproved, isCashRewardPlacement = true
        )
        assertTrue(watchAdCandidates.isEmpty())

        // Passive formats (Banner / Medium Rectangle / Native / Interstitial) still work
        assertTrue(AdsWaterfallPolicy.resolvePlacementCandidates(AdPlacementKeys.DAILY_CHECKIN, unapproved).isNotEmpty())
        assertTrue(AdsWaterfallPolicy.resolvePlacementCandidates(AdPlacementKeys.EARN, unapproved).isNotEmpty())
        assertTrue(AdsWaterfallPolicy.resolvePlacementCandidates(AdPlacementKeys.GAME, unapproved).isNotEmpty())
        assertTrue(AdsWaterfallPolicy.resolvePlacementCandidates(AdPlacementKeys.TIC_TAC_TOE, unapproved).isNotEmpty())
    }

    @Test
    fun fallbackSkipsUnsupportedNetworksForNativeFormat() {
        val settings = multiNetworkSettings(fallbackEnabled = true)
        val earnCandidates = AdsWaterfallPolicy.resolvePlacementCandidates(
            AdPlacementKeys.EARN, settings
        )
        // Meta (preferred) + AdMob (backup), Unity excluded because Unity 4.22.0 has no Native SDK format
        assertEquals(listOf(AdNetworkType.META, AdNetworkType.ADMOB), earnCandidates.map { it.network })
    }

    @Test
    fun nativeBannerNeverFallsBackToUnsupportedNetworks() {
        val base = multiNetworkSettings(fallbackEnabled = true)
        val settings = base.copy(
            placementConfigs = base.placementConfigs.toMutableMap().apply {
                put(
                    AdPlacementKeys.EARN,
                    base.placementConfigFor(AdPlacementKeys.EARN).copy(
                        network = AdNetworkType.META.name,
                        format = AdFormatType.NATIVE_BANNER.name,
                        adUnitId = "meta_nb_1"
                    )
                )
            }
        )
        val earnCandidates = AdsWaterfallPolicy.resolvePlacementCandidates(AdPlacementKeys.EARN, settings)
        assertEquals(listOf(AdNetworkType.META), earnCandidates.map { it.network })
    }

    @Test
    fun disabledPlacementOrRemoveAdsReturnsEmptyCandidates() {
        val base = multiNetworkSettings()
        assertTrue(
            AdsWaterfallPolicy.resolvePlacementCandidates(
                AdPlacementKeys.DAILY_CHECKIN, base, userRemoveAdsUnlocked = true
            ).isEmpty()
        )
        val disabledGame = base.copy(
            placementConfigs = base.placementConfigs.toMutableMap().apply {
                put(
                    AdPlacementKeys.TIC_TAC_TOE,
                    base.placementConfigFor(AdPlacementKeys.TIC_TAC_TOE).copy(enabled = false)
                )
            }
        )
        assertTrue(AdsWaterfallPolicy.resolvePlacementCandidates(AdPlacementKeys.TIC_TAC_TOE, disabledGame).isEmpty())
    }

    @Test
    fun legacyJsonWithoutPlacementConfigsDecodesCleanly() {
        val legacyJson = """
            {
              "adsEnabled": true,
              "unityEnabled": true,
              "admobEnabled": true,
              "metaEnabled": false,
              "rewardedEnabled": true,
              "bannerEnabled": true,
              "homeBannerEnabled": true,
              "earnBannerEnabled": true,
              "interstitialEnabled": true,
              "ludoInterstitialEnabled": true,
              "unityGameId": "800500675",
              "bannerUnitId": "ca-app-pub-999/banner"
            }
        """.trimIndent()
        val decoded = json.decodeFromString<AdMobSettingsPayload>(legacyJson)
        assertTrue(decoded.placementConfigs.isEmpty())
        assertTrue(decoded.placementConfigFor(AdPlacementKeys.HOME).enabled)
        assertTrue(decoded.placementConfigFor(AdPlacementKeys.DAILY_CHECKIN).enabled)
        assertTrue(decoded.placementConfigFor(AdPlacementKeys.TIC_TAC_TOE).enabled)
        assertFalse(decoded.placementConfigFor(AdPlacementKeys.WALLET).enabled)

        // Round-trip serialization preserves explicit placement configs
        val modern = multiNetworkSettings()
        val redecoded = json.decodeFromString<AdMobSettingsPayload>(json.encodeToString(modern))
        assertEquals(modern.placementConfigs.size, redecoded.placementConfigs.size)
        assertEquals(
            AdNetworkType.META.name,
            redecoded.placementConfigFor(AdPlacementKeys.EARN).network
        )
        assertEquals(
            AdFormatType.NATIVE.name,
            redecoded.placementConfigFor(AdPlacementKeys.EARN).format
        )
    }
}
