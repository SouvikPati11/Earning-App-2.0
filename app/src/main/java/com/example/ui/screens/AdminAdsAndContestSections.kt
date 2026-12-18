package com.example.ui.screens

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.AdMobConfigHelper
import com.example.data.model.AdCooldownConfigPayload
import com.example.data.model.AdCooldownTier
import com.example.data.model.AdMobAppIdConfigPayload
import com.example.data.model.AdMobAppIdValidator
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.GameContestConfig
import com.example.data.model.GameContestsPayload
import com.example.data.model.GlobalAdMode
import com.example.data.model.LudoMode
import com.example.data.model.LudoRoom
import com.example.data.model.LudoSettingsPayload
import com.example.domain.AdCooldownPolicy
import com.example.domain.GamePointsPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.IndigoSkirt
import java.util.UUID

@Composable
fun AdminAdsMediationSection(
    adMobSettings: AdMobSettingsPayload,
    adMobAppIdConfig: AdMobAppIdConfigPayload = AdMobAppIdConfigPayload(),
    adCooldownConfig: AdCooldownConfigPayload,
    networkHealth: Map<AdNetworkType, String> = emptyMap(),
    inFlightActions: Set<String> = emptySet(),
    onSaveAdMob: (AdMobSettingsPayload) -> Unit,
    onSaveAdMobAppId: (String) -> Unit = {},
    onSaveAdCooldown: (AdCooldownConfigPayload) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        var adsEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.adsEnabled) }

        var unityEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.unityEnabled) }
        var admobEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.admobEnabled) }
        var metaEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.metaEnabled) }

        var unityTestMode by remember(adMobSettings) { mutableStateOf(adMobSettings.unityTestMode) }
        var admobTestMode by remember(adMobSettings) { mutableStateOf(adMobSettings.admobTestMode) }
        var metaTestMode by remember(adMobSettings) { mutableStateOf(adMobSettings.metaTestMode) }

        var admobCashPolicyApproved by remember(adMobSettings) { mutableStateOf(adMobSettings.admobCashRewardPolicyApproved) }
        var unityCashPolicyApproved by remember(adMobSettings) { mutableStateOf(adMobSettings.unityCashRewardPolicyApproved) }
        var metaCashPolicyApproved by remember(adMobSettings) { mutableStateOf(adMobSettings.metaCashRewardPolicyApproved) }

        var rewardedEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.rewardedEnabled) }
        var bannerEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.bannerEnabled) }
        var homeBannerEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.homeBannerEnabled) }
        var earnBannerEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.earnBannerEnabled) }
        var interstitialEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.interstitialEnabled) }
        var ludoInterstitialEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.ludoInterstitialEnabled) }
        var appOpenEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.appOpenEnabled) }

        var screenPlacements by remember(adMobSettings) {
            mutableStateOf(AdMobSettingsPayload.defaultScreenPlacements() + adMobSettings.screenPlacements)
        }
        var priorityOrder by remember(adMobSettings) {
            mutableStateOf(adMobSettings.resolvedPriorityOrder())
        }
        var fallbackEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.fallbackEnabled) }
        var maxRetryAttempts by remember(adMobSettings) { mutableStateOf(adMobSettings.maxRetryAttempts.toString()) }
        var retryBaseDelaySec by remember(adMobSettings) { mutableStateOf(adMobSettings.retryBaseDelaySeconds.toString()) }
        var interstitialCooldownSec by remember(adMobSettings) { mutableStateOf(adMobSettings.interstitialCooldownSeconds.toString()) }
        var appOpenCooldownSec by remember(adMobSettings) { mutableStateOf(adMobSettings.appOpenCooldownSeconds.toString()) }
        var appOpenDailyLimit by remember(adMobSettings) { mutableStateOf(adMobSettings.appOpenDailyLimit.toString()) }

        var selectedMode by remember(adMobSettings) { mutableStateOf(adMobSettings.effectiveAdMode()) }

        var unityGameId by remember(adMobSettings) { mutableStateOf(adMobSettings.unityGameId.ifBlank { "800500675" }) }
        var unityBannerId by remember(adMobSettings) { mutableStateOf(adMobSettings.unityBannerPlacement.ifBlank { "BP_Banner_Android" }) }
        var unityInterstitialId by remember(adMobSettings) { mutableStateOf(adMobSettings.unityInterstitialPlacement.ifBlank { "BP_Interstitial_Android" }) }
        var unityRewardedId by remember(adMobSettings) { mutableStateOf(adMobSettings.unityRewardedPlacement.ifBlank { "BP_Rewarded_Android" }) }

        var rewardedUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.rewardedUnitId) }
        var bannerUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.bannerUnitId) }
        var interstitialUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.interstitialUnitId) }
        var appOpenUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.admobAppOpenUnitId) }

        var metaBannerId by remember(adMobSettings) { mutableStateOf(adMobSettings.metaPlacementBanner) }
        var metaInterstitialId by remember(adMobSettings) { mutableStateOf(adMobSettings.metaPlacementInterstitial) }
        var metaRewardedId by remember(adMobSettings) { mutableStateOf(adMobSettings.metaPlacementRewarded) }

        var adRewardBcp by remember(adMobSettings) { mutableStateOf(adMobSettings.rewardBcpPerAd.toString()) }
        var adLimit by remember(adMobSettings) { mutableStateOf(adMobSettings.dailyAdLimit.toString()) }
        var adTotalLimit by remember(adMobSettings) { mutableStateOf(adMobSettings.perUserTotalAdLimit.toString()) }
        var ssvEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.ssvEnabled) }
        var ssvNote by remember(adMobSettings) { mutableStateOf(adMobSettings.ssvNote) }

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
                savedAppId.isBlank() -> Triple("NOT SET", CoralDanger, "No production App ID saved yet.")
                savedAppId == manifestAppId && AdMobAppIdValidator.isTestAppId(manifestAppId) ->
                    Triple("TEST APP ID", GoldAccent, "Matches APK build, but this is Google's test App ID.")
                savedAppId == manifestAppId ->
                    Triple("MATCHES APK", EmeraldPrimary, "Active in this installed build's AndroidManifest.")
                else ->
                    Triple("REBUILD NEEDED", GoldAccent, "Saved securely. Set ADMOB_APP_ID on next release build to apply.")
            }
        }

        val savingAdSettings = "save_admob" in inFlightActions
        val savingAppId = "save_admob_app_id" in inFlightActions
        val savingCooldowns = "save_ad_cooldowns" in inFlightActions

        val primaryEnabledNetwork = remember(priorityOrder, unityEnabled, admobEnabled, metaEnabled) {
            priorityOrder.firstOrNull { net ->
                when (net) {
                    AdNetworkType.UNITY -> unityEnabled
                    AdNetworkType.ADMOB -> admobEnabled
                    AdNetworkType.META -> metaEnabled
                }
            } ?: selectedMode.network
        }

        val activeAccent = if (selectedMode.testMode) GoldAccent else EmeraldPrimary
        val missingRealAdMobIds = admobEnabled && !admobTestMode &&
            (rewardedUnit.isBlank() || bannerUnit.isBlank() || interstitialUnit.isBlank())
        val missingMetaIds = metaEnabled &&
            (metaBannerId.isBlank() && metaInterstitialId.isBlank() && metaRewardedId.isBlank())

        Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.PlayCircle, accent = IndigoAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Multi-Network Mediation & Waterfall",
                    subtitle = "Independent SDK toggles, priority fallback, policy gates & formats",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))

            // Live SDK Health Pills
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AdNetworkType.entries) { network ->
                    val statusText = networkHealth[network] ?: "Idle"
                    val isEnabled = when (network) {
                        AdNetworkType.UNITY -> unityEnabled
                        AdNetworkType.ADMOB -> admobEnabled
                        AdNetworkType.META -> metaEnabled
                    }
                    val pillColor = when {
                        !isEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                        statusText.contains("Fail", ignoreCase = true) || statusText.contains("Error", ignoreCase = true) -> CoralDanger
                        statusText.contains("Ready", ignoreCase = true) || statusText.contains("Loaded", ignoreCase = true) || statusText.contains("Init", ignoreCase = true) -> EmeraldPrimary
                        else -> IndigoAccent
                    }
                    StatusPill(
                        text = "${network.name}: ${if (isEnabled) statusText else "Disabled"}",
                        containerColor = pillColor.copy(alpha = 0.14f),
                        contentColor = pillColor
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Legacy v1.0.1 Sync Mode", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                StatusPill(
                    text = selectedMode.label.uppercase(),
                    containerColor = activeAccent.copy(alpha = 0.16f),
                    contentColor = activeAccent
                )
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Arena3dPillTab(
                        selected = selectedMode == GlobalAdMode.UNITY_REAL,
                        label = GlobalAdMode.UNITY_REAL.label,
                        selectedColor = EmeraldPrimary,
                        selectedSecondaryColor = EmeraldPrimary,
                        onClick = {
                            selectedMode = GlobalAdMode.UNITY_REAL
                            unityEnabled = true
                            unityTestMode = false
                            priorityOrder = listOf(AdNetworkType.UNITY) + priorityOrder.filterNot { it == AdNetworkType.UNITY }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_ad_mode_unity_real")
                    )
                    Arena3dPillTab(
                        selected = selectedMode == GlobalAdMode.UNITY_TEST,
                        label = GlobalAdMode.UNITY_TEST.label,
                        selectedColor = GoldAccent,
                        selectedSecondaryColor = GoldAccent,
                        onClick = {
                            selectedMode = GlobalAdMode.UNITY_TEST
                            unityEnabled = true
                            unityTestMode = true
                            priorityOrder = listOf(AdNetworkType.UNITY) + priorityOrder.filterNot { it == AdNetworkType.UNITY }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_ad_mode_unity_test")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Arena3dPillTab(
                        selected = selectedMode == GlobalAdMode.ADMOB_REAL,
                        label = GlobalAdMode.ADMOB_REAL.label,
                        selectedColor = EmeraldPrimary,
                        selectedSecondaryColor = EmeraldPrimary,
                        onClick = {
                            selectedMode = GlobalAdMode.ADMOB_REAL
                            admobEnabled = true
                            admobTestMode = false
                            priorityOrder = listOf(AdNetworkType.ADMOB) + priorityOrder.filterNot { it == AdNetworkType.ADMOB }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_ad_mode_admob_real")
                    )
                    Arena3dPillTab(
                        selected = selectedMode == GlobalAdMode.ADMOB_TEST,
                        label = GlobalAdMode.ADMOB_TEST.label,
                        selectedColor = GoldAccent,
                        selectedSecondaryColor = GoldAccent,
                        onClick = {
                            selectedMode = GlobalAdMode.ADMOB_TEST
                            admobEnabled = true
                            admobTestMode = true
                            priorityOrder = listOf(AdNetworkType.ADMOB) + priorityOrder.filterNot { it == AdNetworkType.ADMOB }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_ad_mode_admob_test")
                    )
                }
            }

            if (missingRealAdMobIds) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Warning: One or more AdMob Real Unit IDs are blank. Real AdMob requests will fail over to the next enabled waterfall network if fallback is ON.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CoralDanger,
                    fontWeight = FontWeight.Medium
                )
            }
            if (missingMetaIds) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Warning: Meta Audience Network is enabled, but all Meta Placement IDs are blank.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CoralDanger,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dToggleRow("Enable Ads Globally", adsEnabled, { adsEnabled = it }, icon = Icons.Filled.PowerSettingsNew, accentColor = IndigoAccent)
                Arena3dToggleRow("Unity Ads Enabled", unityEnabled, { unityEnabled = it }, accentColor = EmeraldPrimary)
                if (unityEnabled) {
                    Arena3dToggleRow("Unity Test Mode", unityTestMode, { unityTestMode = it }, accentColor = GoldAccent)
                    Arena3dToggleRow(
                        title = "Unity Cash-Reward Policy Approved",
                        subtitle = "Enable only if your Unity Ads placement allows incentivized rewards",
                        checked = unityCashPolicyApproved,
                        onCheckedChange = { unityCashPolicyApproved = it },
                        accentColor = GoldAccent
                    )
                }
                Arena3dToggleRow("Google AdMob Enabled", admobEnabled, { admobEnabled = it }, accentColor = MaterialTheme.colorScheme.primary)
                if (admobEnabled) {
                    Arena3dToggleRow("AdMob Test Mode (Google Test Units)", admobTestMode, { admobTestMode = it }, accentColor = GoldAccent)
                    Arena3dToggleRow(
                        title = "AdMob Cash-Reward Policy Approved",
                        subtitle = "Keep OFF unless AdMob explicitly permits cash-convertible rewarded placements",
                        checked = admobCashPolicyApproved,
                        onCheckedChange = { admobCashPolicyApproved = it },
                        accentColor = CoralDanger
                    )
                }
                Arena3dToggleRow("Meta Audience Network Enabled", metaEnabled, { metaEnabled = it }, accentColor = IndigoAccent)
                if (metaEnabled) {
                    Arena3dToggleRow("Meta Test Ads (Debug/Test Devices)", metaTestMode, { metaTestMode = it }, accentColor = GoldAccent)
                    Arena3dToggleRow(
                        title = "Meta Cash-Reward Policy Approved",
                        subtitle = "Keep OFF unless Meta Audience Network explicitly approved cash-rewarded placements",
                        checked = metaCashPolicyApproved,
                        onCheckedChange = { metaCashPolicyApproved = it },
                        accentColor = CoralDanger
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "Ad Formats & Screen Placements",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dToggleRow("Rewarded Video Ads", rewardedEnabled, { rewardedEnabled = it }, accentColor = IndigoAccent)
                Arena3dToggleRow("Banner Ads (Master Toggle)", bannerEnabled, { bannerEnabled = it }, accentColor = IndigoAccent)
                Arena3dToggleRow("Home Screen Banner (Max 1)", homeBannerEnabled, { homeBannerEnabled = it }, accentColor = IndigoAccent)
                Arena3dToggleRow("Earn Screen Banner (Max 1)", earnBannerEnabled, { earnBannerEnabled = it }, accentColor = IndigoAccent)
                Arena3dToggleRow("Interstitial Ads", interstitialEnabled, { interstitialEnabled = it }, accentColor = IndigoAccent)
                Arena3dToggleRow("Game Entry / Post-Match Interstitial", ludoInterstitialEnabled, { ludoInterstitialEnabled = it }, accentColor = IndigoAccent)
                Arena3dToggleRow("App Open Ads (Strict Daily Cap & Cooldown)", appOpenEnabled, { appOpenEnabled = it }, accentColor = IndigoAccent)
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "Per-Screen Ad Gates",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            val screenLabels = listOf(
                "home" to "Home",
                "earn" to "Earn",
                "games" to "Mini Games",
                "ludo" to "Ludo",
                "quiz" to "Quiz",
                "spin" to "Spin",
                "scratch" to "Scratch",
                "tasks" to "Tasks",
                "wallet" to "Wallet"
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(screenLabels) { (key, label) ->
                    val enabled = screenPlacements[key] ?: true
                    Arena3dPillTab(
                        selected = enabled,
                        label = "$label: ${if (enabled) "ON" else "OFF"}",
                        selectedColor = EmeraldPrimary,
                        selectedSecondaryColor = EmeraldPrimary,
                        onClick = {
                            screenPlacements = screenPlacements.toMutableMap().apply { put(key, !enabled) }
                        },
                        modifier = Modifier.testTag("admin_ad_screen_$key")
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "Waterfall Priority Order & Retry Policy",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                priorityOrder.forEachIndexed { idx, network ->
                    val isNetOn = when (network) {
                        AdNetworkType.UNITY -> unityEnabled
                        AdNetworkType.ADMOB -> admobEnabled
                        AdNetworkType.META -> metaEnabled
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "#${idx + 1} ${network.name}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isNetOn) "Enabled in waterfall" else "Currently disabled",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isNetOn) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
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
            }
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow(
                title = "Automatic Waterfall Fallback",
                subtitle = "Try the next enabled network automatically when the primary fails",
                icon = Icons.Filled.Tune,
                checked = fallbackEnabled,
                onCheckedChange = { fallbackEnabled = it },
                accentColor = IndigoAccent
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = maxRetryAttempts,
                    onValueChange = { maxRetryAttempts = it },
                    label = "Max Retries",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = retryBaseDelaySec,
                    onValueChange = { retryBaseDelaySec = it },
                    label = "Retry Base (s)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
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
                    label = "App Open / Day",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = if (unityEnabled) "Unity Ads Configuration (ENABLED)" else "Unity Ads Configuration (Disabled)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (unityEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = unityGameId,
                    onValueChange = { unityGameId = it },
                    label = "Unity Game ID",
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = unityBannerId,
                    onValueChange = { unityBannerId = it },
                    label = "Banner Placement",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = unityInterstitialId,
                    onValueChange = { unityInterstitialId = it },
                    label = "Interstitial Placement",
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = unityRewardedId,
                    onValueChange = { unityRewardedId = it },
                    label = "Rewarded Placement",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = if (admobEnabled) "Google AdMob Configuration (ENABLED)" else "Google AdMob Configuration (Disabled)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (admobEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AdMob App ID (Admin-Only)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatusPill(
                    text = appIdStatus.first,
                    containerColor = appIdStatus.second.copy(alpha = 0.16f),
                    contentColor = appIdStatus.second
                )
            }
            Spacer(Modifier.height(4.dp))
            Arena3dTextField(
                value = admobAppIdInput,
                onValueChange = { admobAppIdInput = it },
                label = "AdMob App ID (ca-app-pub-...~...)",
                modifier = Modifier.testTag("admin_admob_app_id_input")
            )
            if (appIdError != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = appIdError,
                    style = MaterialTheme.typography.bodySmall,
                    color = CoralDanger
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Active APK Manifest ID: ${manifestAppId.ifBlank { "Missing" }}\n${appIdStatus.third}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Android requires the AdMob App ID inside AndroidManifest.xml at app launch (MobileAds SDK cannot replace it at runtime). Save here for admin-only storage, then pass the same ADMOB_APP_ID during your Release build.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Arena3dCompactButton(
                text = if (savingAppId) "Saving..." else "Save AdMob App ID",
                icon = Icons.Filled.VerifiedUser,
                enabled = !savingAppId,
                onClick = { onSaveAdMobAppId(admobAppIdInput) },
                containerColor = IndigoAccent,
                modifier = Modifier.testTag("admin_save_admob_app_id_button")
            )
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(value = rewardedUnit, onValueChange = { rewardedUnit = it }, label = "AdMob Rewarded Unit ID")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = bannerUnit, onValueChange = { bannerUnit = it }, label = "AdMob Banner Unit ID")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = interstitialUnit, onValueChange = { interstitialUnit = it }, label = "AdMob Interstitial Unit ID")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = appOpenUnit, onValueChange = { appOpenUnit = it }, label = "AdMob App Open Unit ID")

            Spacer(Modifier.height(12.dp))
            Text(
                text = if (metaEnabled) "Meta Audience Network Placements (ENABLED)" else "Meta Audience Network Placements (Disabled)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (metaEnabled) IndigoAccent else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Arena3dTextField(value = metaBannerId, onValueChange = { metaBannerId = it }, label = "Meta Banner Placement ID")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = metaInterstitialId, onValueChange = { metaInterstitialId = it }, label = "Meta Interstitial Placement ID")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = metaRewardedId, onValueChange = { metaRewardedId = it }, label = "Meta Rewarded Video Placement ID")

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = adRewardBcp,
                    onValueChange = { adRewardBcp = it },
                    label = "BCP / Ad",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = adLimit,
                    onValueChange = { adLimit = it },
                    label = "Daily Cap",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = adTotalLimit,
                    onValueChange = { adTotalLimit = it },
                    label = "Lifetime Cap",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow(
                title = "Server-Side Verification (SSV)",
                subtitle = "Strict callback verification marker for production ad networks",
                icon = Icons.Filled.VerifiedUser,
                checked = ssvEnabled,
                onCheckedChange = { ssvEnabled = it },
                accentColor = IndigoAccent
            )
            if (ssvEnabled) {
                Spacer(Modifier.height(8.dp))
                Arena3dTextField(value = ssvNote, onValueChange = { ssvNote = it }, label = "SSV Endpoint / Key Note")
            }

            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = if (savingAdSettings) "Saving Ads Settings..." else "Save Multi-Network Ads Config",
                enabled = !savingAdSettings,
                isLoading = savingAdSettings,
                onClick = {
                    val syncedMode = when (primaryEnabledNetwork) {
                        AdNetworkType.UNITY -> if (unityTestMode) GlobalAdMode.UNITY_TEST else GlobalAdMode.UNITY_REAL
                        AdNetworkType.ADMOB -> if (admobTestMode) GlobalAdMode.ADMOB_TEST else GlobalAdMode.ADMOB_REAL
                        AdNetworkType.META -> if (admobTestMode) GlobalAdMode.ADMOB_TEST else GlobalAdMode.ADMOB_REAL
                    }
                    onSaveAdMob(
                        adMobSettings.withGlobalAdMode(syncedMode).copy(
                            adsEnabled = adsEnabled,
                            admobEnabled = admobEnabled,
                            unityEnabled = unityEnabled,
                            metaEnabled = metaEnabled,
                            admobTestMode = admobTestMode,
                            unityTestMode = unityTestMode,
                            metaTestMode = metaTestMode,
                            admobCashRewardPolicyApproved = admobCashPolicyApproved,
                            unityCashRewardPolicyApproved = unityCashPolicyApproved,
                            metaCashRewardPolicyApproved = metaCashPolicyApproved,
                            rewardedEnabled = rewardedEnabled,
                            bannerEnabled = bannerEnabled,
                            homeBannerEnabled = homeBannerEnabled,
                            earnBannerEnabled = earnBannerEnabled,
                            interstitialEnabled = interstitialEnabled,
                            ludoInterstitialEnabled = ludoInterstitialEnabled,
                            appOpenEnabled = appOpenEnabled,
                            screenPlacements = screenPlacements,
                            priorityOrder = priorityOrder.map { it.name },
                            fallbackEnabled = fallbackEnabled,
                            maxRetryAttempts = (maxRetryAttempts.toIntOrNull() ?: adMobSettings.maxRetryAttempts).coerceIn(0, 5),
                            retryBaseDelaySeconds = (retryBaseDelaySec.toLongOrNull() ?: adMobSettings.retryBaseDelaySeconds).coerceIn(1L, 30L),
                            interstitialCooldownSeconds = (interstitialCooldownSec.toLongOrNull() ?: adMobSettings.interstitialCooldownSeconds).coerceIn(5L, 600L),
                            appOpenCooldownSeconds = (appOpenCooldownSec.toLongOrNull() ?: adMobSettings.appOpenCooldownSeconds).coerceIn(30L, 3600L),
                            appOpenDailyLimit = (appOpenDailyLimit.toLongOrNull() ?: adMobSettings.appOpenDailyLimit).coerceIn(0L, 20L),
                            bannerNetwork = primaryEnabledNetwork.name,
                            interstitialNetwork = primaryEnabledNetwork.name,
                            rewardedNetwork = primaryEnabledNetwork.name,
                            unityGameId = unityGameId.trim().ifBlank { "800500675" },
                            unityBannerPlacement = unityBannerId.trim().ifBlank { "BP_Banner_Android" },
                            unityInterstitialPlacement = unityInterstitialId.trim().ifBlank { "BP_Interstitial_Android" },
                            unityRewardedPlacement = unityRewardedId.trim().ifBlank { "BP_Rewarded_Android" },
                            rewardedUnitId = rewardedUnit.trim(),
                            bannerUnitId = bannerUnit.trim(),
                            interstitialUnitId = interstitialUnit.trim(),
                            admobAppOpenUnitId = appOpenUnit.trim(),
                            metaPlacementBanner = metaBannerId.trim(),
                            metaPlacementInterstitial = metaInterstitialId.trim(),
                            metaPlacementRewarded = metaRewardedId.trim(),
                            rewardBcpPerAd = (adRewardBcp.toLongOrNull() ?: adMobSettings.rewardBcpPerAd).coerceIn(1L, 500L),
                            dailyAdLimit = (adLimit.toLongOrNull() ?: adMobSettings.dailyAdLimit).coerceAtLeast(1L),
                            perUserTotalAdLimit = (adTotalLimit.toLongOrNull() ?: adMobSettings.perUserTotalAdLimit).coerceAtLeast(0L),
                            ssvEnabled = ssvEnabled,
                            ssvNote = ssvNote.trim()
                        )
                    )
                },
                containerColor = IndigoAccent,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = IndigoSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_ads_mediation_button")
            )
        }

        // Tiered Ad Reward & Cooldown Config Card
        var scratchCooldownEn by remember(adCooldownConfig) { mutableStateOf(adCooldownConfig.scratchCooldownEnabled) }
        var scratchTiers by remember(adCooldownConfig) {
            mutableStateOf(adCooldownConfig.scratchTiers.ifEmpty { AdCooldownConfigPayload.defaultScratchTiers() })
        }
        var spinCooldownEn by remember(adCooldownConfig) { mutableStateOf(adCooldownConfig.spinCooldownEnabled) }
        var spinTiers by remember(adCooldownConfig) {
            mutableStateOf(adCooldownConfig.spinTiers.ifEmpty { AdCooldownConfigPayload.defaultSpinTiers() })
        }
        var watchCooldownEn by remember(adCooldownConfig) { mutableStateOf(adCooldownConfig.watchAdCooldownEnabled) }
        var watchTiers by remember(adCooldownConfig) {
            mutableStateOf(adCooldownConfig.watchAdTiers.ifEmpty { AdCooldownConfigPayload.defaultWatchAdTiers() })
        }

        val scratchValid = remember(scratchTiers) { AdCooldownPolicy.validateTiers(scratchTiers) }
        val spinValid = remember(spinTiers) { AdCooldownPolicy.validateTiers(spinTiers) }
        val watchValid = remember(watchTiers) { AdCooldownPolicy.validateTiers(watchTiers) }

        Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Timer, accent = GoldAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Rewarded Ad Tiers & Cooldowns",
                    subtitle = "Set reward BCP and wait timers per ad range",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow("Scratch Card Ad Tiers Enabled", scratchCooldownEn, { scratchCooldownEn = it }, accentColor = EmeraldPrimary)
            Spacer(Modifier.height(8.dp))
            CooldownTierEditorList(
                title = "Scratch Card Tiers",
                tiers = scratchTiers,
                accent = EmeraldPrimary,
                errorText = scratchValid.exceptionOrNull()?.message,
                onChange = { scratchTiers = it }
            )

            Spacer(Modifier.height(14.dp))
            Arena3dToggleRow("Spin Wheel Ad Tiers Enabled", spinCooldownEn, { spinCooldownEn = it }, accentColor = GoldAccent)
            Spacer(Modifier.height(8.dp))
            CooldownTierEditorList(
                title = "Spin Wheel Tiers",
                tiers = spinTiers,
                accent = GoldAccent,
                errorText = spinValid.exceptionOrNull()?.message,
                onChange = { spinTiers = it }
            )

            Spacer(Modifier.height(14.dp))
            Arena3dToggleRow("Watch Ad Tiers Enabled", watchCooldownEn, { watchCooldownEn = it }, accentColor = IndigoAccent)
            Spacer(Modifier.height(8.dp))
            CooldownTierEditorList(
                title = "Watch Ad Tiers",
                tiers = watchTiers,
                accent = IndigoAccent,
                errorText = watchValid.exceptionOrNull()?.message,
                onChange = { watchTiers = it }
            )

            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = if (savingCooldowns) "Saving Rules..." else "Save Tiered Ad Rules",
                enabled = !savingCooldowns && scratchValid.isSuccess && spinValid.isSuccess && watchValid.isSuccess,
                isLoading = savingCooldowns,
                onClick = {
                    onSaveAdCooldown(
                        AdCooldownConfigPayload(
                            scratchCooldownEnabled = scratchCooldownEn,
                            scratchTiers = scratchTiers,
                            spinCooldownEnabled = spinCooldownEn,
                            spinTiers = spinTiers,
                            watchAdCooldownEnabled = watchCooldownEn,
                            watchAdTiers = watchTiers
                        )
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_cooldowns_button")
            )
        }
    }
}

@Composable
private fun CooldownTierEditorList(
    title: String,
    tiers: List<AdCooldownTier>,
    accent: Color,
    errorText: String?,
    onChange: (List<AdCooldownTier>) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (errorText != null) {
                Text(errorText, style = MaterialTheme.typography.labelSmall, color = CoralDanger)
            }
        }
        Arena3dCompactButton(
            text = "Add Tier",
            icon = Icons.Filled.Add,
            filled = false,
            containerColor = accent,
            onClick = {
                val nextStart = (tiers.maxOfOrNull { maxOf(it.startAdNumber, it.endAdNumber) } ?: 0L) + 1L
                onChange(
                    tiers + AdCooldownTier(
                        id = "tier_${UUID.randomUUID().toString().take(6)}",
                        startAdNumber = nextStart,
                        endAdNumber = 0L,
                        rewardBcp = 10L,
                        cooldownSeconds = 60L,
                        enabled = true
                    )
                )
            }
        )
    }
    Spacer(Modifier.height(6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiers.forEachIndexed { idx, tier ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Arena3dTextField(
                        value = tier.startAdNumber.toString(),
                        onValueChange = { v ->
                            val mutable = tiers.toMutableList()
                            mutable[idx] = tier.copy(startAdNumber = (v.toLongOrNull() ?: 1L).coerceAtLeast(1L))
                            onChange(mutable)
                        },
                        label = "From #",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = tier.endAdNumber.toString(),
                        onValueChange = { v ->
                            val mutable = tiers.toMutableList()
                            mutable[idx] = tier.copy(endAdNumber = (v.toLongOrNull() ?: 0L).coerceAtLeast(0L))
                            onChange(mutable)
                        },
                        label = "To # (0=+)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = tier.rewardBcp.toString(),
                        onValueChange = { v ->
                            val mutable = tiers.toMutableList()
                            mutable[idx] = tier.copy(rewardBcp = (v.toLongOrNull() ?: 0L).coerceIn(0L, 1000L))
                            onChange(mutable)
                        },
                        label = "Reward BCP",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Arena3dTextField(
                        value = tier.cooldownSeconds.toString(),
                        onValueChange = { v ->
                            val mutable = tiers.toMutableList()
                            mutable[idx] = tier.copy(cooldownSeconds = (v.toLongOrNull() ?: 0L).coerceIn(0L, 86400L))
                            onChange(mutable)
                        },
                        label = "Wait (s)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dCompactButton(
                        text = if (tier.enabled) "ON" else "OFF",
                        filled = tier.enabled,
                        containerColor = accent,
                        contentColor = Color.White,
                        onClick = {
                            val mutable = tiers.toMutableList()
                            mutable[idx] = tier.copy(enabled = !tier.enabled)
                            onChange(mutable)
                        }
                    )
                    if (tiers.size > 1) {
                        IconButton(onClick = {
                            val mutable = tiers.toMutableList()
                            mutable.removeAt(idx)
                            onChange(mutable)
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove Tier", tint = CoralDanger)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminGameContestsSection(
    gameContests: GameContestsPayload,
    ludoSettings: LudoSettingsPayload,
    ludoRooms: List<LudoRoom>,
    onSaveContests: (GameContestsPayload) -> Unit,
    onSaveLudoSettings: (LudoSettingsPayload) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        var contestsList by remember(gameContests) {
            mutableStateOf(gameContests.contests.ifEmpty { GameContestsPayload.defaultContests() })
        }
        var editingId by remember { mutableStateOf<String?>(null) }
        val editingItem = remember(editingId, contestsList) { contestsList.firstOrNull { it.id == editingId } }
        var cTitle by remember(editingId, editingItem) {
            mutableStateOf(editingItem?.title ?: "")
        }
        var cMode by remember(editingId, editingItem) {
            mutableStateOf(
                editingItem?.let { raw ->
                    LudoMode.entries.firstOrNull { it.name == raw.mode } ?: LudoMode.TWO_PLAYER
                } ?: LudoMode.TWO_PLAYER
            )
        }
        var cEntry by remember(editingId, editingItem) {
            mutableStateOf((editingItem?.entryFeeBcp ?: 10L).toString())
        }
        var cPrize by remember(editingId, editingItem) {
            mutableStateOf((editingItem?.winningPrizeBcp ?: 20L).toString())
        }
        var cBonus by remember(editingId, editingItem) {
            mutableStateOf((editingItem?.winnerAdBonusBcp ?: 10L).toString())
        }
        var cChance by remember(editingId, editingItem) {
            mutableStateOf(editingItem?.winningChanceLabel ?: "50% • Balanced")
        }
        var cRules by remember(editingId, editingItem) {
            mutableStateOf(editingItem?.rules ?: "Standard Ludo rules. Capture opponents on non-safe squares.")
        }

        Arena3dCard(accentColor = GamePointsTeal, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.EmojiEvents, accent = GamePointsTeal, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = if (editingId == null) "Create Game Contest" else "Edit Contest",
                    subtitle = "BCP entry fees, prizes & optional Winner Ad bonus",
                    actionText = if (editingId != null) "Cancel" else null,
                    onActionClick = if (editingId != null) { { editingId = null } } else null,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(value = cTitle, onValueChange = { cTitle = it }, label = "Contest Name")
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LudoMode.entries) { mode ->
                    Arena3dPillTab(
                        selected = cMode == mode,
                        label = mode.label,
                        selectedColor = GamePointsTeal,
                        selectedSecondaryColor = GamePointsTeal,
                        onClick = { cMode = mode }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = cEntry,
                    onValueChange = { cEntry = it },
                    label = "Entry BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = cPrize,
                    onValueChange = { cPrize = it },
                    label = "Win Prize BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = cBonus,
                    onValueChange = { cBonus = it },
                    label = "Winner Ad +BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = cChance, onValueChange = { cChance = it }, label = "Winning Chance Label (e.g., 50% • Easy)")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = cRules, onValueChange = { cRules = it }, label = "Contest Rules", singleLine = false, minLines = 2)
            Spacer(Modifier.height(12.dp))

            val draftContest = GameContestConfig(
                id = editingId ?: "contest_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                title = cTitle.trim(),
                mode = cMode.name,
                entryFeeBcp = (cEntry.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                winningPrizeBcp = (cPrize.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                winningChanceLabel = cChance.trim().ifBlank { "Balanced" },
                winnerAdBonusBcp = (cBonus.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                rules = cRules.trim().ifBlank { "Standard Ludo rules." },
                enabled = contestsList.firstOrNull { it.id == editingId }?.enabled ?: true,
                displayOrder = contestsList.firstOrNull { it.id == editingId }?.displayOrder ?: contestsList.size
            )
            val validContest = GamePointsPolicy.validateContestConfig(draftContest)

            Tactile3dButton(
                text = if (editingId == null) "Add Contest" else "Update Contest",
                enabled = validContest.isSuccess,
                onClick = {
                    val updated = if (editingId == null) {
                        contestsList + draftContest
                    } else {
                        contestsList.map { if (it.id == editingId) draftContest else it }
                    }
                    contestsList = updated
                    editingId = null
                    cTitle = ""
                    cEntry = "10"
                    cPrize = "20"
                    cBonus = "10"
                    cChance = "50% • Balanced"
                    cRules = "Standard Ludo rules. Capture opponents on non-safe squares."
                    onSaveContests(GameContestsPayload(contests = updated))
                },
                containerColor = GamePointsTeal,
                contentColor = Color.White,
                skirtColor = GamePointsSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_contest_button")
            )
        }

        SectionHeader(title = "Configured Contests (${contestsList.size})", subtitle = "Students join enabled contests directly on the Game screen")
        contestsList.forEach { contest ->
            Arena3dCard(accentColor = if (contest.enabled) GamePointsTeal else MaterialTheme.colorScheme.outline, contentPadding = PaddingValues(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(contest.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${contest.mode.replace("_", " ")} • Entry ${contest.entryFeeBcp} BCP -> Win ${contest.winningPrizeBcp} BCP (+${contest.winnerAdBonusBcp} Ad Bonus)",
                            style = MaterialTheme.typography.bodySmall,
                            color = GamePointsTeal
                        )
                    }
                    StatusPill(
                        text = if (contest.enabled) "ACTIVE" else "PAUSED",
                        containerColor = if (contest.enabled) EmeraldPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (contest.enabled) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Arena3dCompactButton(
                        text = "Edit",
                        icon = Icons.Filled.Edit,
                        filled = false,
                        onClick = { editingId = contest.id }
                    )
                    Arena3dCompactButton(
                        text = if (contest.enabled) "Pause" else "Enable",
                        icon = Icons.Filled.PowerSettingsNew,
                        filled = false,
                        containerColor = if (contest.enabled) GoldAccent else EmeraldPrimary,
                        onClick = {
                            val updated = contestsList.map { if (it.id == contest.id) it.copy(enabled = !it.enabled) else it }
                            contestsList = updated
                            onSaveContests(GameContestsPayload(contests = updated))
                        }
                    )
                    if (contestsList.size > 1) {
                        Arena3dCompactButton(
                            text = "Delete",
                            icon = Icons.Filled.Delete,
                            filled = false,
                            containerColor = CoralDanger,
                            onClick = {
                                val updated = contestsList.filterNot { it.id == contest.id }
                                contestsList = updated
                                onSaveContests(GameContestsPayload(contests = updated))
                            }
                        )
                    }
                }
            }
        }

        // Global Ludo Rules Card
        var contestMode by remember(ludoSettings) { mutableStateOf(ludoSettings.contestModeEnabled) }
        var freePlay by remember(ludoSettings) { mutableStateOf(ludoSettings.freePlayEnabled) }
        var p2Enabled by remember(ludoSettings) { mutableStateOf(ludoSettings.twoPlayerEnabled) }
        var p3Enabled by remember(ludoSettings) { mutableStateOf(ludoSettings.threePlayerEnabled) }
        var p4Enabled by remember(ludoSettings) { mutableStateOf(ludoSettings.fourPlayerEnabled) }
        var extraSix by remember(ludoSettings) { mutableStateOf(ludoSettings.extraTurnOnSix) }
        var extraCapture by remember(ludoSettings) { mutableStateOf(ludoSettings.extraTurnOnCapture) }

        Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.SportsEsports, accent = MaterialTheme.colorScheme.primary, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Global Ludo Board Rules",
                    subtitle = "${ludoRooms.size} total rooms tracked in Firestore",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dToggleRow("Contests Enabled", contestMode, { contestMode = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Allow Free-Entry Contests", freePlay, { freePlay = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Allow 2P Tables", p2Enabled, { p2Enabled = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Allow 3P Tables", p3Enabled, { p3Enabled = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Allow 4P Tables", p4Enabled, { p4Enabled = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Extra Turn on Rolling 6", extraSix, { extraSix = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Extra Turn on Capture", extraCapture, { extraCapture = it }, accentColor = GamePointsTeal)
            }
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Game Rules",
                onClick = {
                    onSaveLudoSettings(
                        ludoSettings.copy(
                            contestModeEnabled = contestMode,
                            freePlayEnabled = freePlay,
                            twoPlayerEnabled = p2Enabled,
                            threePlayerEnabled = p3Enabled,
                            fourPlayerEnabled = p4Enabled,
                            extraTurnOnSix = extraSix,
                            extraTurnOnCapture = extraCapture
                        )
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (ludoRooms.isEmpty()) {
            EmptyStateCard("No Active Contests", "Active contest matches appear here once players join.")
        } else {
            SectionHeader(title = "Recent Contest Matches (${ludoRooms.size})")
            ludoRooms.take(10).forEach { room ->
                Arena3dCard(accentColor = GamePointsTeal, contentPadding = PaddingValues(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${room.contestTitle.ifBlank { room.mode }} • Code ${room.roomCode}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(room.status, GamePointsTeal.copy(alpha = 0.14f), GamePointsTeal)
                    }
                    Text(
                        text = "Entry ${room.entryFeeBcp} BCP • Prize ${room.rewardBcp} BCP • Players ${room.playerUids.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
