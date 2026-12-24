package com.example

import com.example.core.AdIdSafetyPolicy
import com.example.core.AdMobManager
import com.example.data.model.AdFormatType
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdPlacementConfig
import com.example.data.model.AdPlacementKeys
import com.example.data.model.ProductionAdDefaults
import com.example.domain.AdResolutionDiagnosticCode
import com.example.domain.AdsWaterfallPolicy
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductionAdNetworksConfigTest {

    @Test
    fun `production defaults match exact supplied IDs for AdMob Meta and Unity`() {
        val defaults = AdMobSettingsPayload()

        // Google AdMob
        assertEquals("ca-app-pub-9135467957897987~1907996467", ProductionAdDefaults.ADMOB_APP_ID)
        assertEquals("ca-app-pub-9135467957897987/8205452055", defaults.bannerUnitId)
        assertEquals("ca-app-pub-9135467957897987/2998879916", defaults.interstitialUnitId)
        assertEquals("ca-app-pub-9135467957897987/8171315545", defaults.rewardedUnitId)
        assertEquals("ca-app-pub-9135467957897987/4074635358", defaults.admobNativeUnitId)
        assertEquals("ca-app-pub-9135467957897987/3883063663", defaults.admobAppOpenUnitId)

        // Meta Audience Network
        assertEquals("2128358804481716", defaults.metaAppId)
        assertEquals("2128358804481716_2128363187814611", defaults.metaPlacementInterstitial)
        assertEquals("2128358804481716_2128362911147972", defaults.metaPlacementBanner)
        assertEquals("2128358804481716_2130207727630157", defaults.metaPlacementRewardedInterstitial)
        assertEquals("2128358804481716_2130208210963442", defaults.metaPlacementMediumRectangle)
        assertEquals("2128358804481716_2130208467630083", defaults.metaPlacementNative)
        assertEquals("2128358804481716_2130208820963381", defaults.metaPlacementNativeBanner)
        // Standard Meta RewardedVideoAd placement was NOT supplied — must stay blank so Rewarded Interstitial never misroutes.
        assertEquals("", defaults.metaPlacementRewarded)

        // Unity Ads
        assertEquals("800500675", defaults.unityGameId)
        assertEquals("BP_Banner_Android", defaults.unityBannerPlacement)
        assertEquals("BP_Interstitial_Android", defaults.unityInterstitialPlacement)
        assertEquals("BP_Rewarded_Android", defaults.unityRewardedPlacement)
    }

    @Test
    fun `withProductionAdDefaults heals blank legacy Firestore IDs and relocates misplaced Meta Rewarded Interstitial`() {
        val stale = AdMobSettingsPayload(
            unityGameId = "",
            unityBannerPlacement = "",
            unityInterstitialPlacement = "",
            unityRewardedPlacement = "",
            rewardedUnitId = "",
            bannerUnitId = "",
            interstitialUnitId = "",
            admobNativeUnitId = "",
            admobAppOpenUnitId = "",
            metaAppId = "",
            metaPlacementBanner = "",
            metaPlacementMediumRectangle = "",
            metaPlacementInterstitial = "",
            metaPlacementRewarded = "2128358804481716_2130207727630157",
            metaPlacementRewardedInterstitial = "",
            metaPlacementNative = "",
            metaPlacementNativeBanner = ""
        )

        val healed = stale.withProductionAdDefaults()

        assertEquals(ProductionAdDefaults.ADMOB_REWARDED_UNIT_ID, healed.rewardedUnitId)
        assertEquals(ProductionAdDefaults.ADMOB_BANNER_UNIT_ID, healed.bannerUnitId)
        assertEquals(ProductionAdDefaults.ADMOB_INTERSTITIAL_UNIT_ID, healed.interstitialUnitId)
        assertEquals(ProductionAdDefaults.ADMOB_NATIVE_UNIT_ID, healed.admobNativeUnitId)
        assertEquals(ProductionAdDefaults.ADMOB_APP_OPEN_UNIT_ID, healed.admobAppOpenUnitId)
        assertEquals(ProductionAdDefaults.META_APP_ID, healed.metaAppId)
        assertEquals(ProductionAdDefaults.META_BANNER_PLACEMENT_ID, healed.metaPlacementBanner)
        assertEquals(ProductionAdDefaults.META_MEDIUM_RECTANGLE_PLACEMENT_ID, healed.metaPlacementMediumRectangle)
        assertEquals(ProductionAdDefaults.META_INTERSTITIAL_PLACEMENT_ID, healed.metaPlacementInterstitial)
        assertEquals(ProductionAdDefaults.META_NATIVE_PLACEMENT_ID, healed.metaPlacementNative)
        assertEquals(ProductionAdDefaults.META_NATIVE_BANNER_PLACEMENT_ID, healed.metaPlacementNativeBanner)
        // Relocated out of standard RewardedVideoAd slot to prevent Meta Error 1203
        assertEquals("", healed.metaPlacementRewarded)
        assertEquals(
            ProductionAdDefaults.META_REWARDED_INTERSTITIAL_PLACEMENT_ID,
            healed.metaPlacementRewardedInterstitial
        )
    }

    @Test
    fun `Meta Medium Rectangle uses dedicated placement separate from Banner and Rewarded Video never receives Rewarded Interstitial`() {
        val settings = AdMobSettingsPayload(metaEnabled = true)

        val metaBanner = AdsWaterfallPolicy.defaultUnitIdForNetworkFormat(
            AdNetworkType.META, AdFormatType.BANNER, settings
        )
        val metaMrec = AdsWaterfallPolicy.defaultUnitIdForNetworkFormat(
            AdNetworkType.META, AdFormatType.MEDIUM_RECTANGLE, settings
        )
        val metaRewardedVideo = AdsWaterfallPolicy.defaultUnitIdForNetworkFormat(
            AdNetworkType.META, AdFormatType.REWARDED, settings
        )

        assertEquals("2128358804481716_2128362911147972", metaBanner)
        assertEquals("2128358804481716_2130208210963442", metaMrec)
        assertNotEquals(metaBanner, metaMrec)
        assertEquals("", metaRewardedVideo)
        assertNotEquals(settings.metaPlacementRewardedInterstitial, metaRewardedVideo)
    }

    @Test
    fun `all AdMob rewarded placements resolve to exact production Rewarded Unit ID in Release`() {
        val settings = AdMobSettingsPayload()
        val rewardedPlacements = listOf(
            AdPlacementKeys.WATCH_AD,
            AdPlacementKeys.SCRATCH_CARD,
            AdPlacementKeys.SPIN_WHEEL,
            AdPlacementKeys.TASKS,
            AdPlacementKeys.QUIZ,
            AdPlacementKeys.MINI_GAMES
        )
        rewardedPlacements.forEach { placementKey ->
            val res = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
                placementKey = placementKey,
                settings = settings,
                formatOverride = AdFormatType.REWARDED,
                isCashRewardPlacement = true,
                verifiedOnly = placementKey == AdPlacementKeys.TASKS,
                forceTestMode = false
            )
            assertTrue("Expected candidate for $placementKey", res.candidates.isNotEmpty())
            val primary = res.candidates.first()
            assertEquals(AdNetworkType.ADMOB, primary.network)
            assertEquals(AdFormatType.REWARDED, primary.format)
            assertEquals("ca-app-pub-9135467957897987/8171315545", primary.unitId)
        }
    }

    @Test
    fun `AdIdSafetyPolicy serves Google test units in Debug and exact production units in Release`() {
        val debugResolved = AdIdSafetyPolicy.resolveAdMobUnitId(
            configuredId = ProductionAdDefaults.ADMOB_REWARDED_UNIT_ID,
            useTestIds = false,
            isDebugBuild = true,
            testUnitId = AdMobManager.TEST_REWARDED_ID
        )
        val releaseResolved = AdIdSafetyPolicy.resolveAdMobUnitId(
            configuredId = ProductionAdDefaults.ADMOB_REWARDED_UNIT_ID,
            useTestIds = false,
            isDebugBuild = false,
            testUnitId = AdMobManager.TEST_REWARDED_ID
        )
        assertEquals(AdMobManager.TEST_REWARDED_ID, debugResolved)
        assertEquals("ca-app-pub-9135467957897987/8171315545", releaseResolved)
    }

    @Test
    fun `all six supplied Meta placements map to exact SDK formats with Default ID status`() {
        val settings = AdMobSettingsPayload(metaEnabled = true, fallbackEnabled = false)

        val expectedByFormat = mapOf(
            AdFormatType.BANNER to "2128358804481716_2128362911147972",
            AdFormatType.MEDIUM_RECTANGLE to "2128358804481716_2130208210963442",
            AdFormatType.INTERSTITIAL to "2128358804481716_2128363187814611",
            AdFormatType.REWARDED_INTERSTITIAL to "2128358804481716_2130207727630157",
            AdFormatType.NATIVE to "2128358804481716_2130208467630083",
            AdFormatType.NATIVE_BANNER to "2128358804481716_2130208820963381"
        )
        expectedByFormat.forEach { (format, expectedId) ->
            assertTrue("Expected META to support $format", AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.META, format))
            val resolved = AdsWaterfallPolicy.defaultUnitIdForNetworkFormat(AdNetworkType.META, format, settings)
            assertEquals("Mismatch for META $format", expectedId, resolved)
            val status = AdsWaterfallPolicy.resolveUnitStatusLabel(
                placement = AdPlacementConfig(
                    key = AdPlacementKeys.WATCH_AD,
                    displayName = "Test",
                    category = if (format == AdFormatType.REWARDED_INTERSTITIAL) "REWARD" else "PAGE",
                    enabled = true,
                    network = AdNetworkType.META.name,
                    format = format.name
                ),
                settings = settings,
                verifiedOnly = false,
                forceTestMode = false
            )
            assertEquals("Expected Default ID (not Missing ID) for META $format", "Default ID", status)
        }
        assertFalse(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.ADMOB, AdFormatType.REWARDED_INTERSTITIAL))
        assertFalse(AdsWaterfallPolicy.isFormatSupportedByNetwork(AdNetworkType.UNITY, AdFormatType.REWARDED_INTERSTITIAL))
    }

    @Test
    fun `disabling AdMob reports NETWORK_DISABLED and Network OFF instead of forcing AdMob enabled`() {
        val disabledSettings = AdMobSettingsPayload(
            adsEnabled = true,
            admobEnabled = false,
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
        )
        val res = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = disabledSettings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = true,
            forceTestMode = false
        )
        assertTrue(res.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.NETWORK_DISABLED, res.diagnosticCode)
        assertEquals(
            "Network OFF",
            AdsWaterfallPolicy.resolveUnitStatusLabel(
                placement = disabledSettings.placementConfigFor(AdPlacementKeys.WATCH_AD),
                settings = disabledSettings,
                forceTestMode = false
            )
        )
    }

    @Test
    fun `metaSsvVerified allows Meta on general rewarded placements while keeping TASKS blocked`() {
        assertFalse(
            AdsWaterfallPolicy.isNetworkServerVerifiedForReward(
                network = AdNetworkType.META,
                unityS2sVerified = false,
                metaSsvVerified = false,
                isTaskClaim = false
            )
        )
        assertTrue(
            AdsWaterfallPolicy.isNetworkServerVerifiedForReward(
                network = AdNetworkType.META,
                unityS2sVerified = false,
                metaSsvVerified = true,
                isTaskClaim = false
            )
        )
        assertFalse(
            AdsWaterfallPolicy.isNetworkServerVerifiedForReward(
                network = AdNetworkType.META,
                unityS2sVerified = false,
                metaSsvVerified = true,
                isTaskClaim = true
            )
        )

        val settings = AdMobSettingsPayload(metaEnabled = true, fallbackEnabled = false)
        val metaTasksPlacement = AdPlacementConfig(
            key = AdPlacementKeys.TASKS,
            displayName = "Tasks",
            category = "REWARD",
            enabled = true,
            network = AdNetworkType.META.name,
            format = AdFormatType.REWARDED_INTERSTITIAL.name
        )
        // Worker handleMetaSsvCallback does not bind submissionId, so TASKS stays blocked even if META_SSV_TOKEN is set.
        assertEquals(
            "Needs SSV",
            AdsWaterfallPolicy.resolveUnitStatusLabel(
                placement = metaTasksPlacement,
                settings = settings,
                verifiedOnly = true,
                metaSsvVerified = true,
                forceTestMode = false
            )
        )

        val metaDailyPlacement = metaTasksPlacement.copy(key = AdPlacementKeys.DAILY_REWARD, displayName = "Daily Reward Ads")
        assertEquals(
            "Needs SSV",
            AdsWaterfallPolicy.resolveUnitStatusLabel(
                placement = metaDailyPlacement,
                settings = settings,
                verifiedOnly = true,
                metaSsvVerified = false,
                forceTestMode = false
            )
        )
        assertEquals(
            "Default ID",
            AdsWaterfallPolicy.resolveUnitStatusLabel(
                placement = metaDailyPlacement,
                settings = settings,
                verifiedOnly = true,
                metaSsvVerified = true,
                forceTestMode = false
            )
        )
    }

    @Test
    fun `dynamic independent toggles and Meta Rewarded Interstitial routing work per rewarded placement`() {
        assertEquals(AdPlacementKeys.DAILY_REWARD, AdMobSettingsPayload.normalizePlacementKey("daily_reward"))
        assertEquals(AdPlacementKeys.DAILY_REWARD, AdMobSettingsPayload.normalizePlacementKey("checkin_reward"))
        assertEquals(AdPlacementKeys.TASKS, AdMobSettingsPayload.normalizePlacementKey("task_claim"))
        assertTrue(AdPlacementKeys.DAILY_REWARD in AdMobSettingsPayload.ORDERED_PLACEMENT_KEYS)
        assertTrue(AdPlacementKeys.DAILY_CHECKIN in AdMobSettingsPayload.ORDERED_PLACEMENT_KEYS)

        val settings = AdMobSettingsPayload(
            admobEnabled = false,
            unityEnabled = true,
            metaEnabled = true,
            fallbackEnabled = false,
            placementConfigs = mapOf(
                AdPlacementKeys.WATCH_AD to AdPlacementConfig(
                    key = AdPlacementKeys.WATCH_AD,
                    displayName = "Reward Video Ads",
                    category = "REWARD",
                    enabled = true,
                    network = AdNetworkType.UNITY.name,
                    format = AdFormatType.REWARDED.name
                ),
                AdPlacementKeys.SCRATCH_CARD to AdPlacementConfig(
                    key = AdPlacementKeys.SCRATCH_CARD,
                    displayName = "Scratch Card Ads",
                    category = "REWARD",
                    enabled = true,
                    network = AdNetworkType.META.name,
                    format = AdFormatType.REWARDED_INTERSTITIAL.name
                ),
                AdPlacementKeys.DAILY_REWARD to AdPlacementConfig(
                    key = AdPlacementKeys.DAILY_REWARD,
                    displayName = "Daily Reward Ads",
                    category = "REWARD",
                    enabled = true,
                    network = AdNetworkType.META.name,
                    format = AdFormatType.REWARDED_INTERSTITIAL.name
                )
            )
        )

        // Unity resolves in callback mode on non-task placements even when S2S is off and AdMob is OFF.
        val unityCallbackAllowed = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = true,
            verifiedOnly = false,
            unityS2sVerified = false,
            metaSsvVerified = false
        )
        assertEquals(listOf(AdNetworkType.UNITY), unityCallbackAllowed.candidates.map { it.network })
        assertEquals(AdFormatType.REWARDED, unityCallbackAllowed.candidates.first().format)
        assertEquals(ProductionAdDefaults.UNITY_REWARDED_PLACEMENT, unityCallbackAllowed.candidates.first().unitId)

        // Strict SSV mode (used by TASKS) still blocks Unity when S2S is off.
        val unityBlockedWhenVerifiedOnly = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = true,
            verifiedOnly = true,
            unityS2sVerified = false,
            metaSsvVerified = false
        )
        assertTrue(unityBlockedWhenVerifiedOnly.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.SERVER_VERIFICATION_REQUIRED, unityBlockedWhenVerifiedOnly.diagnosticCode)

        // Meta Rewarded Interstitial resolves in callback mode on non-task placements even when Meta SSV is off.
        val metaCallbackAllowed = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.SCRATCH_CARD,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = true,
            verifiedOnly = false,
            unityS2sVerified = false,
            metaSsvVerified = false
        )
        assertEquals(listOf(AdNetworkType.META), metaCallbackAllowed.candidates.map { it.network })
        assertEquals(AdFormatType.REWARDED_INTERSTITIAL, metaCallbackAllowed.candidates.first().format)
        assertEquals(
            ProductionAdDefaults.META_REWARDED_INTERSTITIAL_PLACEMENT_ID,
            metaCallbackAllowed.candidates.first().unitId
        )

        // Meta Daily Reward resolves in callback mode without Meta SSV token.
        val metaDailyCallback = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.DAILY_REWARD,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = true,
            verifiedOnly = false,
            unityS2sVerified = false,
            metaSsvVerified = false
        )
        assertEquals(listOf(AdNetworkType.META), metaDailyCallback.candidates.map { it.network })
        assertEquals(AdFormatType.REWARDED_INTERSTITIAL, metaDailyCallback.candidates.first().format)

        // Strict SSV mode (used by TASKS) still blocks Meta when metaSsvVerified is false.
        val metaBlockedWhenVerifiedOnly = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.DAILY_REWARD,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = true,
            verifiedOnly = true,
            unityS2sVerified = true,
            metaSsvVerified = false
        )
        assertTrue(metaBlockedWhenVerifiedOnly.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.SERVER_VERIFICATION_REQUIRED, metaBlockedWhenVerifiedOnly.diagnosticCode)
    }

    @Test
    fun `adSettingsJson encodes admobEnabled explicitly regardless of default value`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val enabledJson = json.encodeToString(AdMobSettingsPayload(admobEnabled = true))
        val disabledJson = json.encodeToString(AdMobSettingsPayload(admobEnabled = false))

        assertTrue("Expected admobEnabled:true to be encoded", enabledJson.contains("\"admobEnabled\":true"))
        assertTrue("Expected admobEnabled:false to be encoded", disabledJson.contains("\"admobEnabled\":false"))
    }
}
