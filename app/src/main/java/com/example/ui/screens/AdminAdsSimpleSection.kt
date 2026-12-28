package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.AdMobConfigHelper
import com.example.core.AdNetworkStatusSnapshot
import com.example.core.AdRuntimeStatus
import com.example.data.model.AdFormatType
import com.example.data.model.AdMobAppIdConfigPayload
import com.example.data.model.AdMobAppIdValidator
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdPlacementConfig
import com.example.data.model.AdPlacementKeys
import com.example.data.model.GlobalAdMode
import com.example.data.model.ProductionAdDefaults
import com.example.domain.AdResolutionDiagnosticCode
import com.example.domain.AdsWaterfallPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.IndigoSkirt

private fun shortNetworkName(network: AdNetworkType): String = when (network) {
    AdNetworkType.UNITY -> "Unity"
    AdNetworkType.ADMOB -> "AdMob"
    AdNetworkType.META -> "Meta"
}

private fun shortFormatName(format: AdFormatType): String = when (format) {
    AdFormatType.REWARDED -> "Rewarded"
    AdFormatType.REWARDED_INTERSTITIAL -> "Rewarded Int."
    AdFormatType.INTERSTITIAL -> "Interstitial"
    AdFormatType.BANNER -> "Banner"
    AdFormatType.MEDIUM_RECTANGLE -> "300×250"
    AdFormatType.NATIVE -> "Native"
    AdFormatType.NATIVE_BANNER -> "Native Banner"
    AdFormatType.APP_OPEN -> "App Open"
}

private fun allowedFormatsForPlacement(
    placement: AdPlacementConfig,
    network: AdNetworkType
): List<AdFormatType> {
    val categoryFormats = when {
        placement.key == AdPlacementKeys.APP_OPEN -> listOf(AdFormatType.APP_OPEN)
        placement.category == "REWARD" && network == AdNetworkType.META -> listOf(
            AdFormatType.REWARDED_INTERSTITIAL,
            AdFormatType.REWARDED
        )
        placement.category == "REWARD" -> listOf(AdFormatType.REWARDED)
        placement.category == "GAME" -> listOf(AdFormatType.INTERSTITIAL)
        else -> AdsWaterfallPolicy.COMPACT_PAGE_FORMATS
    }
    return categoryFormats.filter { AdsWaterfallPolicy.isFormatSupportedByNetwork(network, it) }
}

private fun allowedNetworksForPlacement(placement: AdPlacementConfig): List<AdNetworkType> {
    return when {
        placement.key == AdPlacementKeys.APP_OPEN -> AdsWaterfallPolicy.supportedNetworksFor(AdFormatType.APP_OPEN)
        else -> AdNetworkType.entries
    }
}

@Composable
internal fun AdminAdsNetworksAndPlacementsContent(
    adMobSettings: AdMobSettingsPayload,
    adMobAppIdConfig: AdMobAppIdConfigPayload,
    networkHealth: Map<AdNetworkType, String>,
    networkStatus: Map<AdNetworkType, AdNetworkStatusSnapshot> = emptyMap(),
    unityS2sVerified: Boolean = false,
    metaSsvVerified: Boolean = false,
    inFlightActions: Set<String>,
    onSaveAdMob: (AdMobSettingsPayload) -> Unit,
    onSaveAdMobAppId: (String) -> Unit
) {
    var admobEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.admobEnabled) }
    var unityEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.unityEnabled) }
    var metaEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.metaEnabled) }
    var priorityOrder by remember(adMobSettings) { mutableStateOf(adMobSettings.resolvedPriorityOrder()) }
    var fallbackEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.fallbackEnabled) }
    var maxRetryAttempts by remember(adMobSettings) { mutableStateOf(adMobSettings.maxRetryAttempts.toString()) }
    var retryBaseDelaySec by remember(adMobSettings) { mutableStateOf(adMobSettings.retryBaseDelaySeconds.toString()) }
    var interstitialCooldownSec by remember(adMobSettings) { mutableStateOf(adMobSettings.interstitialCooldownSeconds.toString()) }
    var appOpenCooldownSec by remember(adMobSettings) { mutableStateOf(adMobSettings.appOpenCooldownSeconds.toString()) }
    var appOpenDailyLimit by remember(adMobSettings) { mutableStateOf(adMobSettings.appOpenDailyLimit.toString()) }
    var backInterstitialEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.backInterstitialEnabled) }
    var backInterstitialMinSessionSec by remember(adMobSettings) { mutableStateOf(adMobSettings.backInterstitialMinSessionSeconds.toString()) }
    var backInterstitialCooldownSec by remember(adMobSettings) { mutableStateOf(adMobSettings.backInterstitialCooldownSeconds.toString()) }
    var backInterstitialMaxPerSession by remember(adMobSettings) { mutableStateOf(adMobSettings.backInterstitialMaxPerSession.toString()) }
    var backInterstitialShowOnExit by remember(adMobSettings) { mutableStateOf(adMobSettings.backInterstitialShowOnExit) }

    var unityGameId by remember(adMobSettings) { mutableStateOf(adMobSettings.unityGameId.ifBlank { ProductionAdDefaults.UNITY_GAME_ID }) }
    var unityBannerId by remember(adMobSettings) { mutableStateOf(adMobSettings.unityBannerPlacement.ifBlank { ProductionAdDefaults.UNITY_BANNER_PLACEMENT }) }
    var unityInterstitialId by remember(adMobSettings) { mutableStateOf(adMobSettings.unityInterstitialPlacement.ifBlank { ProductionAdDefaults.UNITY_INTERSTITIAL_PLACEMENT }) }
    var unityRewardedId by remember(adMobSettings) { mutableStateOf(adMobSettings.unityRewardedPlacement.ifBlank { ProductionAdDefaults.UNITY_REWARDED_PLACEMENT }) }

    var rewardedUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.rewardedUnitId.ifBlank { ProductionAdDefaults.ADMOB_REWARDED_UNIT_ID }) }
    var bannerUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.bannerUnitId.ifBlank { ProductionAdDefaults.ADMOB_BANNER_UNIT_ID }) }
    var interstitialUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.interstitialUnitId.ifBlank { ProductionAdDefaults.ADMOB_INTERSTITIAL_UNIT_ID }) }
    var admobNativeUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.admobNativeUnitId.ifBlank { ProductionAdDefaults.ADMOB_NATIVE_UNIT_ID }) }
    var appOpenUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.admobAppOpenUnitId.ifBlank { ProductionAdDefaults.ADMOB_APP_OPEN_UNIT_ID }) }

    var metaBannerId by remember(adMobSettings) { mutableStateOf(adMobSettings.metaPlacementBanner.ifBlank { ProductionAdDefaults.META_BANNER_PLACEMENT_ID }) }
    var metaMediumRectId by remember(adMobSettings) { mutableStateOf(adMobSettings.metaPlacementMediumRectangle.ifBlank { ProductionAdDefaults.META_MEDIUM_RECTANGLE_PLACEMENT_ID }) }
    var metaInterstitialId by remember(adMobSettings) { mutableStateOf(adMobSettings.metaPlacementInterstitial.ifBlank { ProductionAdDefaults.META_INTERSTITIAL_PLACEMENT_ID }) }
    var metaRewardedId by remember(adMobSettings) { mutableStateOf(adMobSettings.metaPlacementRewarded) }
    var metaRewardedInterstitialId by remember(adMobSettings) { mutableStateOf(adMobSettings.metaPlacementRewardedInterstitial.ifBlank { ProductionAdDefaults.META_REWARDED_INTERSTITIAL_PLACEMENT_ID }) }
    var metaNativeId by remember(adMobSettings) { mutableStateOf(adMobSettings.metaPlacementNative.ifBlank { ProductionAdDefaults.META_NATIVE_PLACEMENT_ID }) }
    var metaNativeBannerId by remember(adMobSettings) { mutableStateOf(adMobSettings.metaPlacementNativeBanner.ifBlank { ProductionAdDefaults.META_NATIVE_BANNER_PLACEMENT_ID }) }

    var adRewardBcp by remember(adMobSettings) { mutableStateOf(adMobSettings.rewardBcpPerAd.toString()) }
    var adLimit by remember(adMobSettings) { mutableStateOf(adMobSettings.dailyAdLimit.toString()) }
    var adTotalLimit by remember(adMobSettings) { mutableStateOf(adMobSettings.perUserTotalAdLimit.toString()) }

    var placementMap by remember(adMobSettings) {
        mutableStateOf(
            AdMobSettingsPayload.ORDERED_PLACEMENT_KEYS.associateWith { key ->
                adMobSettings.placementConfigFor(key)
            }
        )
    }
    var expandedPlacementKey by remember { mutableStateOf<String?>(null) }
    var showNetworkDefaults by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }

    var admobAppIdInput by remember(adMobAppIdConfig.admobAppId) {
        mutableStateOf(adMobAppIdConfig.admobAppId)
    }
    val context = LocalContext.current
    val manifestAppId = remember(context) { AdMobConfigHelper.readManifestAppId(context) }
    val appIdError = remember(admobAppIdInput) {
        if (admobAppIdInput.isBlank()) null else AdMobAppIdValidator.validateMessage(admobAppIdInput)
    }
    val savedAppId = adMobAppIdConfig.admobAppId.trim()
    val appIdStatus = remember(savedAppId, manifestAppId) {
        when {
            savedAppId.isBlank() -> Triple("NOT SET", CoralDanger, "No production App ID saved.")
            savedAppId == manifestAppId && AdMobAppIdValidator.isTestAppId(manifestAppId) ->
                Triple("TEST ID", GoldAccent, "Build uses Google's test App ID.")
            savedAppId == manifestAppId ->
                Triple("ACTIVE", EmeraldPrimary, "Matches this APK's manifest.")
            else ->
                Triple("PENDING BUILD", GoldAccent, "Set ADMOB_APP_ID on next release build.")
        }
    }

    val draftSettings = remember(
        admobEnabled, unityEnabled, metaEnabled, priorityOrder, fallbackEnabled, unityGameId, unityBannerId,
        unityInterstitialId, unityRewardedId, rewardedUnit, bannerUnit,
        interstitialUnit, admobNativeUnit, appOpenUnit,
        metaBannerId, metaMediumRectId, metaInterstitialId, metaRewardedId,
        metaRewardedInterstitialId, metaNativeId, metaNativeBannerId,
        placementMap
    ) {
        adMobSettings.copy(
            adsEnabled = true,
            admobEnabled = admobEnabled,
            unityEnabled = unityEnabled,
            metaEnabled = metaEnabled,
            unityTestMode = false,
            admobTestMode = false,
            metaTestMode = false,
            priorityOrder = priorityOrder.map { it.name },
            fallbackEnabled = fallbackEnabled,
            unityGameId = unityGameId.trim().ifBlank { ProductionAdDefaults.UNITY_GAME_ID },
            unityBannerPlacement = unityBannerId.trim().ifBlank { ProductionAdDefaults.UNITY_BANNER_PLACEMENT },
            unityInterstitialPlacement = unityInterstitialId.trim().ifBlank { ProductionAdDefaults.UNITY_INTERSTITIAL_PLACEMENT },
            unityRewardedPlacement = unityRewardedId.trim().ifBlank { ProductionAdDefaults.UNITY_REWARDED_PLACEMENT },
            rewardedUnitId = rewardedUnit.trim(),
            bannerUnitId = bannerUnit.trim(),
            interstitialUnitId = interstitialUnit.trim(),
            admobNativeUnitId = admobNativeUnit.trim(),
            admobAppOpenUnitId = appOpenUnit.trim(),
            metaAppId = adMobSettings.metaAppId.ifBlank { ProductionAdDefaults.META_APP_ID },
            metaPlacementBanner = metaBannerId.trim(),
            metaPlacementMediumRectangle = metaMediumRectId.trim(),
            metaPlacementInterstitial = metaInterstitialId.trim(),
            metaPlacementRewarded = metaRewardedId.trim(),
            metaPlacementRewardedInterstitial = metaRewardedInterstitialId.trim(),
            metaPlacementNative = metaNativeId.trim(),
            metaPlacementNativeBanner = metaNativeBannerId.trim(),
            placementConfigs = placementMap
        )
    }

    val savingAdSettings = "save_admob" in inFlightActions
    val savingAppId = "save_admob_app_id" in inFlightActions

    // Card 1: Ad Networks Status (read-only; Google AdMob SSV stays active for verified rewards)
    Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(icon = Icons.Filled.PlayCircle, accent = IndigoAccent, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            SectionHeader(
                title = "Ad Networks",
                subtitle = "Google AdMob SSV is active for verified BCP & Diamond rewards",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_server_verification_strip"),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                Triple("AdMob: SSV", true, EmeraldPrimary),
                Triple(
                    if (unityS2sVerified) "Unity: S2S" else "Unity: Callback",
                    unityS2sVerified,
                    if (unityS2sVerified) EmeraldPrimary else IndigoAccent
                ),
                Triple(
                    if (metaSsvVerified) "Meta: SSV" else "Meta: Callback",
                    metaSsvVerified,
                    if (metaSsvVerified) EmeraldPrimary else IndigoAccent
                )
            ).forEach { (label, active, color) ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = color.copy(alpha = if (active) 0.16f else 0.12f),
                    border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = color,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NetworkStatusCard(
                network = AdNetworkType.ADMOB,
                roleBadge = "Primary • SSV",
                health = if (admobEnabled) (networkHealth[AdNetworkType.ADMOB] ?: "Idle") else "Disabled",
                snapshot = if (admobEnabled) networkStatus[AdNetworkType.ADMOB] else null,
                accent = MaterialTheme.colorScheme.primary,
                enabled = admobEnabled,
                onEnabledChange = { admobEnabled = it },
                switchTestTag = "admin_network_switch_admob",
                helperNote = if (!admobEnabled) "AdMob is OFF — turn ON and tap Save Ads Settings to serve verified rewards." else null
            )
            NetworkStatusCard(
                network = AdNetworkType.UNITY,
                roleBadge = if (unityS2sVerified) "S2S Verified" else "Callback Mode",
                health = if (unityEnabled) (networkHealth[AdNetworkType.UNITY] ?: "Idle") else "Disabled",
                snapshot = if (unityEnabled) networkStatus[AdNetworkType.UNITY] else null,
                accent = EmeraldPrimary,
                enabled = unityEnabled,
                onEnabledChange = { unityEnabled = it },
                switchTestTag = "admin_network_switch_unity"
            )
            NetworkStatusCard(
                network = AdNetworkType.META,
                roleBadge = if (metaSsvVerified) "SSV Verified" else "Callback Mode",
                health = if (metaEnabled) (networkHealth[AdNetworkType.META] ?: "Idle") else "Disabled",
                snapshot = if (metaEnabled) networkStatus[AdNetworkType.META] else null,
                accent = IndigoAccent,
                enabled = metaEnabled,
                onEnabledChange = { metaEnabled = it },
                switchTestTag = "admin_network_switch_meta"
            )
        }
    }

    // Card 2: Ad Placements grouped by Reward / Game / Page
    Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
        SectionHeader(
            title = "Ad Placements",
            subtitle = "Choose network, format & optional Unit ID per placement"
        )
        Spacer(Modifier.height(10.dp))

        val groups = listOf(
            "Reward Ads" to listOf(
                AdPlacementKeys.WATCH_AD,
                AdPlacementKeys.SCRATCH_CARD,
                AdPlacementKeys.SPIN_WHEEL,
                AdPlacementKeys.DAILY_REWARD,
                AdPlacementKeys.TASKS,
                AdPlacementKeys.APP_OPEN
            ),
            "Game Ads" to listOf(
                AdPlacementKeys.TIC_TAC_TOE,
                AdPlacementKeys.LUDO,
                AdPlacementKeys.QUIZ,
                AdPlacementKeys.MINI_GAMES
            ),
            "Page Ads" to listOf(
                AdPlacementKeys.DAILY_CHECKIN,
                AdPlacementKeys.EARN,
                AdPlacementKeys.GAME,
                AdPlacementKeys.HOME,
                AdPlacementKeys.WALLET
            )
        )

        groups.forEachIndexed { groupIdx, (groupTitle, keys) ->
            if (groupIdx > 0) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Spacer(Modifier.height(10.dp))
            }
            Text(
                text = groupTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                keys.forEach { key ->
                    val cfg = placementMap[key] ?: adMobSettings.placementConfigFor(key)
                    val expanded = expandedPlacementKey == key
                    PlacementConfigRow(
                        config = cfg,
                        settings = draftSettings,
                        expanded = expanded,
                        unityS2sVerified = unityS2sVerified,
                        metaSsvVerified = metaSsvVerified,
                        liveStatus = networkStatus[cfg.networkEnum()],
                        onToggleExpand = {
                            expandedPlacementKey = if (expanded) null else key
                        },
                        onUpdate = { updated ->
                            placementMap = placementMap.toMutableMap().apply { put(key, updated) }
                        }
                    )
                }
            }
        }
    }

    // Card 3: Reward Points & Limits (always visible for quick Admin control)
    Arena3dCard(accentColor = EmeraldPrimary, contentPadding = PaddingValues(16.dp)) {
        SectionHeader(
            title = "Reward Points & Limits",
            subtitle = "Points per completed rewarded ad and user caps"
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Arena3dTextField(
                value = adRewardBcp,
                onValueChange = { adRewardBcp = it },
                label = "BCP / Ad",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("admin_reward_bcp_per_ad")
            )
            Arena3dTextField(
                value = adLimit,
                onValueChange = { adLimit = it },
                label = "Daily Cap",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("admin_reward_daily_limit")
            )
            Arena3dTextField(
                value = adTotalLimit,
                onValueChange = { adTotalLimit = it },
                label = "Lifetime",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("admin_reward_total_limit")
            )
        }
    }

    // Card 4: Collapsible Network Default IDs & App Settings
    Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { showNetworkDefaults = !showNetworkDefaults }
                .padding(vertical = 6.dp, horizontal = 4.dp)
                .testTag("admin_toggle_network_defaults"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Arena3dIconBadge(icon = Icons.Filled.Settings, accent = IndigoAccent, contentDescription = null, size = 38.dp, iconSize = 20.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Network Default IDs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Fallback unit IDs & AdMob App ID", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                imageVector = if (showNetworkDefaults) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (showNetworkDefaults) "Collapse defaults" else "Expand defaults"
            )
        }

        AnimatedVisibility(visible = showNetworkDefaults) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                Text("Unity Ads Defaults", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Arena3dTextField(value = unityGameId, onValueChange = { unityGameId = it }, label = "Game ID", modifier = Modifier.weight(1f))
                    Arena3dTextField(value = unityBannerId, onValueChange = { unityBannerId = it }, label = "Banner ID", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Arena3dTextField(value = unityInterstitialId, onValueChange = { unityInterstitialId = it }, label = "Interstitial ID", modifier = Modifier.weight(1f))
                    Arena3dTextField(value = unityRewardedId, onValueChange = { unityRewardedId = it }, label = "Rewarded ID", modifier = Modifier.weight(1f))
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AdMob Defaults", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    StatusPill(
                        text = appIdStatus.first,
                        containerColor = appIdStatus.second.copy(alpha = 0.16f),
                        contentColor = appIdStatus.second
                    )
                }
                Arena3dTextField(
                    value = admobAppIdInput,
                    onValueChange = { admobAppIdInput = it },
                    label = "AdMob App ID (ca-app-pub-...~...)",
                    modifier = Modifier.testTag("admin_admob_app_id_input")
                )
                if (appIdError != null) {
                    Text(appIdError, style = MaterialTheme.typography.bodySmall, color = CoralDanger)
                } else {
                    Text(
                        text = appIdStatus.third,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Arena3dCompactButton(
                    text = if (savingAppId) "Saving..." else "Save App ID",
                    icon = Icons.Filled.VerifiedUser,
                    enabled = !savingAppId,
                    onClick = { onSaveAdMobAppId(admobAppIdInput) },
                    containerColor = IndigoAccent,
                    modifier = Modifier.testTag("admin_save_admob_app_id_button")
                )
                Arena3dTextField(value = rewardedUnit, onValueChange = { rewardedUnit = it }, label = "Rewarded Unit ID")
                Arena3dTextField(value = bannerUnit, onValueChange = { bannerUnit = it }, label = "Banner / 300×250 Unit ID")
                Arena3dTextField(value = interstitialUnit, onValueChange = { interstitialUnit = it }, label = "Interstitial Unit ID")
                Arena3dTextField(value = admobNativeUnit, onValueChange = { admobNativeUnit = it }, label = "Native Unit ID")
                Arena3dTextField(value = appOpenUnit, onValueChange = { appOpenUnit = it }, label = "App Open Unit ID")

                Spacer(Modifier.height(4.dp))
                Text("Meta Defaults (App ID: ${ProductionAdDefaults.META_APP_ID})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Arena3dTextField(value = metaBannerId, onValueChange = { metaBannerId = it }, label = "Banner (320×50) Placement ID")
                Arena3dTextField(value = metaMediumRectId, onValueChange = { metaMediumRectId = it }, label = "Medium Rectangle (300×250) Placement ID")
                Arena3dTextField(value = metaInterstitialId, onValueChange = { metaInterstitialId = it }, label = "Interstitial Placement ID")
                Arena3dTextField(value = metaRewardedInterstitialId, onValueChange = { metaRewardedInterstitialId = it }, label = "Rewarded Interstitial Placement ID")
                Arena3dTextField(value = metaRewardedId, onValueChange = { metaRewardedId = it }, label = "Rewarded Video Placement ID (optional)")
                Arena3dTextField(value = metaNativeId, onValueChange = { metaNativeId = it }, label = "Native Placement ID")
                Arena3dTextField(value = metaNativeBannerId, onValueChange = { metaNativeBannerId = it }, label = "Native Banner Placement ID")
            }
        }
    }

    // Card 4: Collapsible Advanced & Safeguards (keeps compliance controls intact without clutter)
    Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { showAdvanced = !showAdvanced }
                .padding(vertical = 6.dp, horizontal = 4.dp)
                .testTag("admin_toggle_ads_advanced"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Arena3dIconBadge(icon = Icons.Filled.Shield, accent = GoldAccent, contentDescription = null, size = 38.dp, iconSize = 20.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Advanced & Safeguards", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Fallback order, retry timing & reward eligibility", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                imageVector = if (showAdvanced) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (showAdvanced) "Collapse advanced" else "Expand advanced"
            )
        }

        AnimatedVisibility(visible = showAdvanced) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                Arena3dToggleRow(
                    title = "Automatic Backup Network",
                    subtitle = "When OFF, only the placement's selected network is used",
                    icon = Icons.Filled.Tune,
                    checked = fallbackEnabled,
                    onCheckedChange = { fallbackEnabled = it },
                    accentColor = IndigoAccent
                )
                Text("Backup Priority Order", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                priorityOrder.forEachIndexed { idx, network ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("#${idx + 1} ${network.label}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Row {
                                IconButton(
                                    onClick = {
                                        if (idx > 0) {
                                            val updated = priorityOrder.toMutableList()
                                            val item = updated.removeAt(idx)
                                            updated.add(idx - 1, item)
                                            priorityOrder = updated
                                        }
                                    },
                                    enabled = idx > 0
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move ${network.name} up")
                                }
                                IconButton(
                                    onClick = {
                                        if (idx < priorityOrder.lastIndex) {
                                            val updated = priorityOrder.toMutableList()
                                            val item = updated.removeAt(idx)
                                            updated.add(idx + 1, item)
                                            priorityOrder = updated
                                        }
                                    },
                                    enabled = idx < priorityOrder.lastIndex
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move ${network.name} down")
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Arena3dTextField(
                        value = maxRetryAttempts,
                        onValueChange = { maxRetryAttempts = it },
                        label = "Retries",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = retryBaseDelaySec,
                        onValueChange = { retryBaseDelaySec = it },
                        label = "Retry (s)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Arena3dTextField(
                        value = interstitialCooldownSec,
                        onValueChange = { interstitialCooldownSec = it },
                        label = "Interstitial Cool (s)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = appOpenCooldownSec,
                        onValueChange = { appOpenCooldownSec = it },
                        label = "App Open Cool (s)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = appOpenDailyLimit,
                        onValueChange = { appOpenDailyLimit = it },
                        label = "App Open/Day",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Back-Navigation Interstitials",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Never interrupts withdrawals, payments, claims, proofs, or auth",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = backInterstitialEnabled,
                        onCheckedChange = { backInterstitialEnabled = it },
                        modifier = Modifier.testTag("admin_back_interstitial_switch")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Arena3dTextField(
                        value = backInterstitialMinSessionSec,
                        onValueChange = { backInterstitialMinSessionSec = it.filter(Char::isDigit).take(4) },
                        label = "Min Usage (s)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = backInterstitialCooldownSec,
                        onValueChange = { backInterstitialCooldownSec = it.filter(Char::isDigit).take(4) },
                        label = "Back Cool (s)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = backInterstitialMaxPerSession,
                        onValueChange = { backInterstitialMaxPerSession = it.filter(Char::isDigit).take(2) },
                        label = "Max/Session",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Show on exit confirmation",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Switch(
                        checked = backInterstitialShowOnExit,
                        onCheckedChange = { backInterstitialShowOnExit = it },
                        modifier = Modifier.testTag("admin_back_interstitial_exit_switch")
                    )
                }
            }
        }
    }

    Tactile3dButton(
        text = if (savingAdSettings) "Saving Ads Settings..." else "Save Ads Settings",
        enabled = !savingAdSettings,
        isLoading = savingAdSettings,
        onClick = {
            val normalizedPriority = priorityOrder.map { it.name }.distinct()
            val normalizedPlacements = placementMap
            onSaveAdMob(
                draftSettings.copy(
                    adsEnabled = true,
                    admobEnabled = admobEnabled,
                    unityEnabled = unityEnabled,
                    metaEnabled = metaEnabled,
                    admobTestMode = false,
                    unityTestMode = false,
                    metaTestMode = false,
                    priorityOrder = normalizedPriority,
                    rewardBcpPerAd = (adRewardBcp.toLongOrNull() ?: adMobSettings.rewardBcpPerAd).coerceIn(1L, 500L),
                    dailyAdLimit = (adLimit.toLongOrNull() ?: adMobSettings.dailyAdLimit).coerceAtLeast(1L),
                    perUserTotalAdLimit = (adTotalLimit.toLongOrNull() ?: adMobSettings.perUserTotalAdLimit).coerceAtLeast(0L),
                    maxRetryAttempts = (maxRetryAttempts.toIntOrNull() ?: adMobSettings.maxRetryAttempts).coerceIn(0, 5),
                    retryBaseDelaySeconds = (retryBaseDelaySec.toLongOrNull() ?: adMobSettings.retryBaseDelaySeconds).coerceIn(1L, 30L),
                    interstitialCooldownSeconds = (interstitialCooldownSec.toLongOrNull() ?: adMobSettings.interstitialCooldownSeconds).coerceIn(0L, 600L),
                    appOpenCooldownSeconds = (appOpenCooldownSec.toLongOrNull() ?: adMobSettings.appOpenCooldownSeconds).coerceIn(30L, 3600L),
                    appOpenDailyLimit = (appOpenDailyLimit.toLongOrNull() ?: adMobSettings.appOpenDailyLimit).coerceIn(0L, 20L),
                    backInterstitialEnabled = backInterstitialEnabled,
                    backInterstitialMinSessionSeconds = (backInterstitialMinSessionSec.toLongOrNull() ?: adMobSettings.backInterstitialMinSessionSeconds).coerceIn(0L, 3600L),
                    backInterstitialCooldownSeconds = (backInterstitialCooldownSec.toLongOrNull() ?: adMobSettings.backInterstitialCooldownSeconds).coerceIn(10L, 3600L),
                    backInterstitialMaxPerSession = (backInterstitialMaxPerSession.toIntOrNull() ?: adMobSettings.backInterstitialMaxPerSession).coerceIn(0, 20),
                    backInterstitialShowOnExit = backInterstitialShowOnExit,
                    placementConfigs = normalizedPlacements
                )
            )
        },
        containerColor = IndigoAccent,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        skirtColor = IndigoSkirt,
        height = 48.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_save_ads_mediation_button")
    )
}

@Composable
private fun NetworkStatusCard(
    network: AdNetworkType,
    roleBadge: String,
    health: String,
    snapshot: AdNetworkStatusSnapshot? = null,
    accent: Color,
    enabled: Boolean? = null,
    onEnabledChange: ((Boolean) -> Unit)? = null,
    switchTestTag: String? = null,
    helperNote: String? = null
) {
    val effectiveStatus = when {
        enabled == false -> AdRuntimeStatus.DISABLED
        snapshot != null -> snapshot.status
        else -> when {
            health.contains("Fail", ignoreCase = true) || health.contains("Error", ignoreCase = true) -> AdRuntimeStatus.FAILED
            health.contains("No Fill", ignoreCase = true) -> AdRuntimeStatus.NO_FILL
            health.contains("Show", ignoreCase = true) -> AdRuntimeStatus.SHOWING
            health.contains("Loaded", ignoreCase = true) -> AdRuntimeStatus.LOADED
            health.contains("Loading", ignoreCase = true) -> AdRuntimeStatus.LOADING
            health.contains("Init", ignoreCase = true) -> AdRuntimeStatus.INITIALIZING
            health.contains("Ready", ignoreCase = true) -> AdRuntimeStatus.READY
            health.contains("Disabled", ignoreCase = true) -> AdRuntimeStatus.DISABLED
            else -> AdRuntimeStatus.IDLE
        }
    }
    val pillLabel = if (enabled == false) "Disabled" else (snapshot?.pillText() ?: health)
    val pillColor = when (effectiveStatus) {
        AdRuntimeStatus.DISABLED, AdRuntimeStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
        AdRuntimeStatus.INITIALIZING -> accent
        AdRuntimeStatus.READY, AdRuntimeStatus.LOADED -> EmeraldPrimary
        AdRuntimeStatus.LOADING, AdRuntimeStatus.NO_FILL -> GoldAccent
        AdRuntimeStatus.SHOWING -> IndigoAccent
        AdRuntimeStatus.FAILED -> CoralDanger
    }
    val diagnostic = if (enabled == false) null else snapshot?.diagnosticLine()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_network_card_${network.name.lowercase()}")
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(network.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = roleBadge,
                            containerColor = accent.copy(alpha = 0.14f),
                            contentColor = accent
                        )
                        StatusPill(
                            text = pillLabel,
                            containerColor = pillColor.copy(alpha = 0.14f),
                            contentColor = pillColor
                        )
                    }
                }
                if (enabled != null && onEnabledChange != null) {
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = enabled,
                        onCheckedChange = onEnabledChange,
                        modifier = if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier
                    )
                }
            }
            if (!diagnostic.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = diagnostic,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (effectiveStatus == AdRuntimeStatus.FAILED) CoralDanger else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!helperNote.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = helperNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldAccent,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun PlacementConfigRow(
    config: AdPlacementConfig,
    settings: AdMobSettingsPayload,
    expanded: Boolean,
    unityS2sVerified: Boolean = false,
    metaSsvVerified: Boolean = false,
    liveStatus: AdNetworkStatusSnapshot? = null,
    onToggleExpand: () -> Unit,
    onUpdate: (AdPlacementConfig) -> Unit
) {
    val selectedNetwork = config.networkEnum()
    val selectedFormat = config.formatEnum()
    val isCashReward = config.category == "REWARD" && config.key != AdPlacementKeys.APP_OPEN
    val isTaskClaim = config.key == AdPlacementKeys.TASKS
    val requiresSsv = isTaskClaim
    val isClientCallbackMode = isCashReward && !isTaskClaim &&
        !AdsWaterfallPolicy.isNetworkServerVerifiedForReward(
            network = selectedNetwork,
            unityS2sVerified = unityS2sVerified,
            metaSsvVerified = metaSsvVerified,
            isTaskClaim = false
        )
    val needsNetworkSsv = requiresSsv &&
        !AdsWaterfallPolicy.isNetworkServerVerifiedForReward(
            network = selectedNetwork,
            unityS2sVerified = unityS2sVerified,
            metaSsvVerified = metaSsvVerified,
            isTaskClaim = isTaskClaim
        )
    val statusLabel = AdsWaterfallPolicy.resolveUnitStatusLabel(
        placement = config,
        settings = settings,
        isCashRewardPlacement = isCashReward,
        verifiedOnly = requiresSsv,
        unityS2sVerified = unityS2sVerified,
        metaSsvVerified = metaSsvVerified,
        forceTestMode = BuildConfig.DEBUG
    )
    val resolution = remember(config, settings, isCashReward, requiresSsv, unityS2sVerified, metaSsvVerified) {
        AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = config.key,
            settings = settings,
            isCashRewardPlacement = isCashReward,
            verifiedOnly = requiresSsv,
            unityS2sVerified = unityS2sVerified,
            metaSsvVerified = metaSsvVerified,
            forceTestMode = BuildConfig.DEBUG
        )
    }
    val statusColor = when (statusLabel) {
        "Configured", "Default ID" -> EmeraldPrimary
        "Test Mode", "Needs SSV" -> GoldAccent
        "Network OFF", "Disabled" -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> CoralDanger
    }
    val networkLiveError = if (settings.isNetworkEnabled(selectedNetwork) &&
        liveStatus != null &&
        (liveStatus.status == AdRuntimeStatus.FAILED || liveStatus.status == AdRuntimeStatus.NO_FILL)
    ) {
        liveStatus
    } else {
        null
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(
            1.dp,
            if (expanded) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleExpand)
                    .padding(vertical = 4.dp)
                    .testTag("admin_placement_row_${config.key}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = config.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            StatusPill(
                                text = shortNetworkName(selectedNetwork),
                                containerColor = IndigoAccent.copy(alpha = 0.14f),
                                contentColor = IndigoAccent
                            )
                        }
                        item {
                            StatusPill(
                                text = shortFormatName(selectedFormat),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        item {
                            StatusPill(
                                text = statusLabel,
                                containerColor = statusColor.copy(alpha = 0.14f),
                                contentColor = statusColor
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isCashReward) {
                        val (badgeText, badgeColor) = when {
                            !config.enabled -> "DISABLED" to MaterialTheme.colorScheme.onSurfaceVariant
                            !settings.isNetworkEnabled(selectedNetwork) ||
                                !config.isNetworkEnabledForPlacement(selectedNetwork) -> "NET OFF" to MaterialTheme.colorScheme.onSurfaceVariant
                            statusLabel == "Unsupported" -> "UNSUPPORTED" to CoralDanger
                            statusLabel == "Missing ID" -> "MISSING ID" to CoralDanger
                            statusLabel == "Test ID in Prod" -> "TEST ID" to CoralDanger
                            needsNetworkSsv -> "NEEDS SSV" to GoldAccent
                            networkLiveError?.status == AdRuntimeStatus.FAILED -> "SDK ERROR" to CoralDanger
                            networkLiveError?.status == AdRuntimeStatus.NO_FILL -> "NO FILL" to GoldAccent
                            isClientCallbackMode -> "CALLBACK" to IndigoAccent
                            else -> "READY" to EmeraldPrimary
                        }
                        StatusPill(
                            text = badgeText,
                            containerColor = badgeColor.copy(alpha = 0.14f),
                            contentColor = badgeColor
                        )
                    }
                    Switch(
                        checked = config.enabled,
                        onCheckedChange = { onUpdate(config.copy(enabled = it)) },
                        modifier = Modifier.testTag("admin_placement_switch_${config.key}")
                    )
                }
            }
            val diagLine = networkLiveError?.diagnosticLine()
            if (!diagLine.isNullOrBlank() && config.enabled) {
                Text(
                    text = diagLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (networkLiveError.status == AdRuntimeStatus.FAILED) CoralDanger else GoldAccent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                )
            } else if (isClientCallbackMode && settings.isNetworkEnabled(selectedNetwork) && config.enabled) {
                Text(
                    text = "Client callback • Withdrawable BCP (no S2S secret required)",
                    style = MaterialTheme.typography.labelSmall,
                    color = IndigoAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    val networks = allowedNetworksForPlacement(config)
                    if (networks.size > 1) {
                        Text(
                            text = "Enabled Networks",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(networks) { net ->
                                val isAllowed = config.isNetworkEnabledForPlacement(net)
                                Arena3dPillTab(
                                    selected = isAllowed,
                                    label = shortNetworkName(net),
                                    selectedColor = EmeraldPrimary,
                                    selectedSecondaryColor = EmeraldPrimary,
                                    onClick = {
                                        val currentSet = networks.filter { config.isNetworkEnabledForPlacement(it) }.toMutableSet()
                                        if (isAllowed) {
                                            if (currentSet.size <= 1) return@Arena3dPillTab
                                            currentSet.remove(net)
                                        } else {
                                            currentSet.add(net)
                                        }
                                        val normalized = if (currentSet.size == networks.size) {
                                            emptyList()
                                        } else {
                                            networks.filter { it in currentSet }.map { it.name }
                                        }
                                        onUpdate(config.copy(enabledNetworks = normalized))
                                    },
                                    modifier = Modifier.testTag("admin_placement_${config.key}_allow_${net.name.lowercase()}")
                                )
                            }
                        }
                    }

                    Text("Preferred Network", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(networks) { net ->
                            Arena3dPillTab(
                                selected = selectedNetwork == net,
                                label = shortNetworkName(net),
                                selectedColor = IndigoAccent,
                                selectedSecondaryColor = IndigoAccent,
                                onClick = {
                                    val validFormats = allowedFormatsForPlacement(config, net)
                                    val nextFormat = when {
                                        net == AdNetworkType.META &&
                                            config.category == "REWARD" &&
                                            settings.metaPlacementRewarded.isBlank() &&
                                            AdFormatType.REWARDED_INTERSTITIAL in validFormats -> AdFormatType.REWARDED_INTERSTITIAL
                                        selectedFormat in validFormats -> selectedFormat
                                        else -> validFormats.firstOrNull() ?: selectedFormat
                                    }
                                    onUpdate(config.copy(network = net.name, format = nextFormat.name))
                                },
                                modifier = Modifier.testTag("admin_placement_${config.key}_net_${net.name.lowercase()}")
                            )
                        }
                    }

                    val formats = allowedFormatsForPlacement(config, selectedNetwork)
                    if (formats.size > 1) {
                        Text("Ad Format", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(formats) { fmt ->
                                Arena3dPillTab(
                                    selected = selectedFormat == fmt,
                                    label = shortFormatName(fmt),
                                    selectedColor = MaterialTheme.colorScheme.primary,
                                    selectedSecondaryColor = MaterialTheme.colorScheme.primary,
                                    onClick = { onUpdate(config.copy(format = fmt.name)) },
                                    modifier = Modifier.testTag("admin_placement_${config.key}_fmt_${fmt.name.lowercase()}")
                                )
                            }
                        }
                    }

                    Arena3dTextField(
                        value = config.adUnitId,
                        onValueChange = { onUpdate(config.copy(adUnitId = it)) },
                        label = "Ad Unit ID (blank = network default)",
                        modifier = Modifier.testTag("admin_placement_unit_${config.key}")
                    )

                    if (config.category == "GAME" || config.key == AdPlacementKeys.APP_OPEN) {
                        Arena3dTextField(
                            value = config.frequencySeconds.toString(),
                            onValueChange = { v ->
                                val sec = v.filter { it.isDigit() }.toLongOrNull() ?: 0L
                                onUpdate(config.copy(frequencySeconds = sec.coerceIn(0L, 86400L)))
                            },
                            label = "Cooldown / Frequency (seconds)",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.testTag("admin_placement_freq_${config.key}")
                        )
                    }

                    val diagCode = resolution.diagnosticCode
                    if (diagCode != null) {
                        Surface(
                            color = CoralDanger.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CoralDanger.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Text(
                                    text = "Diagnostic: ${diagCode.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = CoralDanger
                                )
                                if (resolution.message.isNotBlank()) {
                                    Text(
                                        text = resolution.message,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (AdResolutionDiagnosticCode.MISSING_AD_UNIT_ID in resolution.networkReasons.values) {
                                    Text(
                                        text = "Enter your real AdMob Rewarded Unit ID in Network Defaults (or above) for production builds.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else if (resolution.candidates.isNotEmpty()) {
                        val route = resolution.candidates.joinToString(" → ") { shortNetworkName(it.network) }
                        val primaryCandidate = resolution.candidates.first().network
                        val selectedReason = resolution.networkReasons[selectedNetwork]
                        if (primaryCandidate != selectedNetwork && selectedReason != null) {
                            Text(
                                text = "${shortNetworkName(selectedNetwork)} unavailable (${selectedReason.name}) • Backup route: $route",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                fontWeight = FontWeight.Medium
                            )
                        } else {
                            Text(
                                text = "Active route: $route",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}
