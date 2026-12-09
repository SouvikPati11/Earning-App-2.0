package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdminRole
import com.example.data.model.AdminRoleType
import com.example.data.model.AppConfigPayload
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.RewardConfig
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.SupportRequest
import com.example.data.model.SupportStatus
import com.example.data.model.WithdrawalSettingsPayload
import com.example.domain.RewardEngineLogic
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.AccentThemePreset
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldSkirt
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.IndigoSkirt
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Composable
fun AdminPaymentRailsEditor(
    settings: WithdrawalSettingsPayload,
    onSave: (WithdrawalSettingsPayload) -> Unit
) {
    var rules by remember(settings) { mutableStateOf(settings.methods) }
    var selectedIdx by remember { mutableStateOf(0) }
    val current = rules.getOrNull(selectedIdx)

    Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(
                icon = Icons.Filled.AccountBalance,
                accent = MaterialTheme.colorScheme.primary,
                contentDescription = null
            )
            Spacer(Modifier.width(12.dp))
            SectionHeader(
                title = "Payment Methods, Rates & Fees",
                subtitle = "IMPS/Crypto rails default off until regional compliance checks pass",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            items(rules.indices.toList()) { idx ->
                val rule = rules[idx]
                Arena3dPillTab(
                    selected = idx == selectedIdx,
                    label = rule.method,
                    onClick = { selectedIdx = idx }
                )
            }
        }
        if (current != null) {
            var enabled by remember(selectedIdx, current) { mutableStateOf(current.enabled) }
            var rateText by remember(selectedIdx, current) { mutableStateOf(current.exchangeRatePerBcp.toString()) }
            var feeText by remember(selectedIdx, current) { mutableStateOf(current.feePercent.toString()) }
            var minText by remember(selectedIdx, current) { mutableStateOf(current.minBcp.toString()) }
            var maxText by remember(selectedIdx, current) { mutableStateOf(current.maxBcp.toString()) }

            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow(
                title = current.displayName,
                subtitle = current.complianceNote,
                icon = Icons.Filled.Payments,
                accentColor = if (enabled) EmeraldPrimary else MaterialTheme.colorScheme.primary,
                checked = enabled,
                onCheckedChange = { enabled = it }
            )

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    label = "${current.currencyCode}/BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = feeText,
                    onValueChange = { feeText = it },
                    label = "Fee %",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = minText,
                    onValueChange = { minText = it },
                    label = "Min BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = maxText,
                    onValueChange = { maxText = it },
                    label = "Max BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save ${current.method} Rail",
                onClick = {
                    val updated = rules.toMutableList()
                    updated[selectedIdx] = current.copy(
                        enabled = enabled,
                        exchangeRatePerBcp = rateText.toDoubleOrNull() ?: current.exchangeRatePerBcp,
                        feePercent = feeText.toDoubleOrNull() ?: current.feePercent,
                        minBcp = minText.toLongOrNull() ?: current.minBcp,
                        maxBcp = maxText.toLongOrNull() ?: current.maxBcp
                    )
                    rules = updated
                    onSave(WithdrawalSettingsPayload(methods = updated))
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_rail_button")
            )
        }
    }
}

@Composable
fun AdminRewardsAdMobLudoConfigSection(
    rewardConfigs: Map<String, RewardConfig>,
    adMobSettings: AdMobSettingsPayload,
    ludoSettings: LudoSettingsPayload,
    appConfig: AppConfigPayload,
    onSaveRewardConfig: (RewardConfig) -> Unit,
    onSaveAdMob: (AdMobSettingsPayload) -> Unit,
    onSaveLudo: (LudoSettingsPayload) -> Unit,
    onSaveAppConfig: (AppConfigPayload) -> Unit
) {
    val json = remember { Json { encodeDefaults = true } }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // App-Wide Controls
        var maintenanceMode by remember(appConfig) { mutableStateOf(appConfig.maintenanceMode) }
        var maintenanceMsg by remember(appConfig) { mutableStateOf(appConfig.maintenanceMessage) }
        var accentPreset by remember(appConfig) { mutableStateOf(appConfig.accentThemePreset) }
        var checkinEn by remember(appConfig) { mutableStateOf(appConfig.checkinEnabled) }
        var scratchEn by remember(appConfig) { mutableStateOf(appConfig.scratchEnabled) }
        var spinEn by remember(appConfig) { mutableStateOf(appConfig.spinEnabled) }
        var tasksEn by remember(appConfig) { mutableStateOf(appConfig.tasksEnabled) }
        var adsEn by remember(appConfig) { mutableStateOf(appConfig.adsEnabled) }
        var withdrawalsEn by remember(appConfig) { mutableStateOf(appConfig.withdrawalsEnabled) }
        var ludoEn by remember(appConfig) { mutableStateOf(appConfig.ludoEnabled) }
        var referralsEn by remember(appConfig) { mutableStateOf(appConfig.referralsEnabled) }

        Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(
                    icon = Icons.Filled.Tune,
                    accent = MaterialTheme.colorScheme.primary,
                    contentDescription = null
                )
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "App Config & Maintenance",
                    subtitle = "Global feature gates, maintenance notice & student brand theme",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow(
                title = "Maintenance Mode",
                subtitle = "Blocks student users; Admins still bypass safely",
                icon = Icons.Filled.Build,
                accentColor = CoralDanger,
                checked = maintenanceMode,
                onCheckedChange = { maintenanceMode = it }
            )
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(
                value = maintenanceMsg,
                onValueChange = { maintenanceMsg = it },
                label = "Maintenance Banner Message",
                singleLine = false,
                minLines = 2
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(
                    icon = Icons.Filled.Palette,
                    accent = IndigoAccent,
                    size = 32.dp,
                    iconSize = 17.dp
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Accent Theme Preset",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AccentThemePreset.entries) { preset ->
                    Arena3dPillTab(
                        selected = accentPreset == preset.id,
                        label = preset.label,
                        onClick = { accentPreset = preset.id }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dToggleRow("Daily Check-In Enabled", checkinEn, { checkinEn = it }, icon = Icons.Filled.EventAvailable)
                Arena3dToggleRow("Scratch Card Enabled", scratchEn, { scratchEn = it }, icon = Icons.Filled.AutoAwesome)
                Arena3dToggleRow("Spin Wheel Enabled", spinEn, { spinEn = it }, icon = Icons.Filled.Casino)
                Arena3dToggleRow("Tasks Enabled", tasksEn, { tasksEn = it }, icon = Icons.Filled.TaskAlt)
                Arena3dToggleRow("Rewarded Ads Enabled", adsEn, { adsEn = it }, icon = Icons.Filled.PlayCircle)
                Arena3dToggleRow("Withdrawals Enabled", withdrawalsEn, { withdrawalsEn = it }, icon = Icons.Filled.Payments)
                Arena3dToggleRow("Online Ludo Rooms Enabled", ludoEn, { ludoEn = it }, icon = Icons.Filled.SportsEsports, accentColor = GamePointsTeal)
                Arena3dToggleRow("Referral Program Enabled", referralsEn, { referralsEn = it }, icon = Icons.Filled.CardGiftcard)
            }

            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Global App Config",
                onClick = {
                    onSaveAppConfig(
                        AppConfigPayload(
                            maintenanceMode = maintenanceMode,
                            maintenanceMessage = maintenanceMsg.trim().ifBlank { "BCP Arena is undergoing scheduled upgrades." },
                            accentThemePreset = accentPreset,
                            checkinEnabled = checkinEn,
                            scratchEnabled = scratchEn,
                            spinEnabled = spinEn,
                            tasksEnabled = tasksEn,
                            adsEnabled = adsEn,
                            withdrawalsEnabled = withdrawalsEn,
                            ludoEnabled = ludoEn,
                            referralsEnabled = referralsEn
                        )
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_app_config_button")
            )
        }

        // Daily Checkin / Scratch / Spin Config with Ad-Gate + Lifetime Cap
        listOf("daily_checkin", "scratch_card", "spin_wheel").forEach { key ->
            val cfg = rewardConfigs[key] ?: RewardConfig(id = key, featureKey = key)
            val (featureTitle, featureIcon) = rewardFeatureMeta(key)
            var enabled by remember(cfg) { mutableStateOf(cfg.enabled) }
            var dailyLimit by remember(cfg) { mutableStateOf(cfg.dailyLimit.toString()) }
            var totalLimit by remember(cfg) { mutableStateOf(cfg.perUserTotalLimit.toString()) }
            var baseReward by remember(cfg) { mutableStateOf(cfg.baseRewardBcp.toString()) }
            var streakBonus by remember(cfg) { mutableStateOf(cfg.streakBonusBcp.toString()) }
            var requireAd by remember(cfg) { mutableStateOf(cfg.requireRewardedAd) }
            var withdrawable by remember(cfg) { mutableStateOf(cfg.withdrawableEligible) }

            val parsedScratch = remember(cfg.optionsJson) { RewardEngineLogic.parseScratchConfig(cfg.optionsJson) }
            var scratchPrizesText by remember(cfg) { mutableStateOf(parsedScratch.prizes.joinToString(", ")) }
            var revealBeforeClaim by remember(cfg) { mutableStateOf(parsedScratch.revealBeforeClaim) }
            var spinJsonText by remember(cfg) { mutableStateOf(cfg.optionsJson) }

            Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Arena3dIconBadge(icon = featureIcon, accent = GoldAccent, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    SectionHeader(
                        title = featureTitle,
                        subtitle = if (enabled) "Feature active for students" else "Currently paused",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Arena3dToggleRow(
                    title = "$featureTitle Enabled",
                    icon = Icons.Filled.PowerSettingsNew,
                    accentColor = GoldAccent,
                    checked = enabled,
                    onCheckedChange = { enabled = it }
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Arena3dTextField(
                        value = dailyLimit,
                        onValueChange = { dailyLimit = it },
                        label = "Daily Cap",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = totalLimit,
                        onValueChange = { totalLimit = it },
                        label = "Lifetime Cap",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = baseReward,
                        onValueChange = { baseReward = it },
                        label = "Base BCP",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (key == "daily_checkin") {
                    Spacer(Modifier.height(8.dp))
                    Arena3dTextField(
                        value = streakBonus,
                        onValueChange = { streakBonus = it },
                        label = "7-Day Streak Bonus (+BCP/day)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }

                if (key == "scratch_card") {
                    Spacer(Modifier.height(8.dp))
                    Arena3dTextField(
                        value = scratchPrizesText,
                        onValueChange = { scratchPrizesText = it },
                        label = "Scratch Prize Pool (comma-separated BCP)"
                    )
                    Spacer(Modifier.height(8.dp))
                    Arena3dToggleRow(
                        title = "Require Foil Scratch Before Claim",
                        icon = Icons.Filled.TouchApp,
                        accentColor = GoldAccent,
                        checked = revealBeforeClaim,
                        onCheckedChange = { revealBeforeClaim = it }
                    )
                }

                if (key == "spin_wheel") {
                    Spacer(Modifier.height(8.dp))
                    Arena3dTextField(
                        value = spinJsonText,
                        onValueChange = { spinJsonText = it },
                        label = "Spin Segments JSON (optional override)",
                        singleLine = false,
                        minLines = 2
                    )
                }

                Spacer(Modifier.height(8.dp))
                Arena3dToggleRow(
                    title = "Require Rewarded Ad Before Unlock",
                    icon = Icons.Filled.PlayCircle,
                    accentColor = GoldAccent,
                    checked = requireAd,
                    onCheckedChange = { requireAd = it }
                )
                Spacer(Modifier.height(8.dp))
                Arena3dToggleRow(
                    title = "Withdrawable-eligible BCP",
                    icon = Icons.Filled.VerifiedUser,
                    accentColor = EmeraldPrimary,
                    checked = withdrawable,
                    onCheckedChange = { withdrawable = it }
                )

                Spacer(Modifier.height(12.dp))
                Tactile3dButton(
                    text = "Save $featureTitle",
                    onClick = {
                        val updatedOptionsJson = when (key) {
                            "scratch_card" -> {
                                val prizes = scratchPrizesText.split(",")
                                    .mapNotNull { it.trim().toLongOrNull() }
                                    .filter { it in 1L..5000L }
                                    .ifEmpty { listOf(5L, 10L, 15L, 20L, 25L, 50L) }
                                json.encodeToString(ScratchConfigPayload(prizes = prizes, revealBeforeClaim = revealBeforeClaim))
                            }
                            "spin_wheel" -> spinJsonText.trim()
                            else -> cfg.optionsJson
                        }
                        onSaveRewardConfig(
                            cfg.copy(
                                id = key,
                                featureKey = key,
                                enabled = enabled,
                                dailyLimit = dailyLimit.toLongOrNull() ?: cfg.dailyLimit,
                                perUserTotalLimit = (totalLimit.toLongOrNull() ?: cfg.perUserTotalLimit).coerceAtLeast(0L),
                                baseRewardBcp = baseReward.toLongOrNull() ?: cfg.baseRewardBcp,
                                streakBonusBcp = streakBonus.toLongOrNull() ?: cfg.streakBonusBcp,
                                requireRewardedAd = requireAd,
                                withdrawableEligible = withdrawable,
                                optionsJson = updatedOptionsJson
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
        }

        // AdMob Placement & Cap Controls
        var adsEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.adsEnabled) }
        var homeBannerEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.homeBannerEnabled) }
        var earnBannerEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.earnBannerEnabled) }
        var ludoInterstitialEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.ludoInterstitialEnabled) }
        var rewardedUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.rewardedUnitId) }
        var bannerUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.bannerUnitId) }
        var adRewardBcp by remember(adMobSettings) { mutableStateOf(adMobSettings.rewardBcpPerAd.toString()) }
        var adLimit by remember(adMobSettings) { mutableStateOf(adMobSettings.dailyAdLimit.toString()) }
        var adTotalLimit by remember(adMobSettings) { mutableStateOf(adMobSettings.perUserTotalAdLimit.toString()) }

        Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.PlayCircle, accent = IndigoAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "AdMob Placements & Caps",
                    subtitle = "Rewarded Ad BCP is strictly locked non-cashable",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dToggleRow("Enable Ads Globally", adsEnabled, { adsEnabled = it }, icon = Icons.Filled.PowerSettingsNew, accentColor = IndigoAccent)
                Arena3dToggleRow("Home Screen Banner Enabled", homeBannerEnabled, { homeBannerEnabled = it }, accentColor = IndigoAccent)
                Arena3dToggleRow("Earn Screen Banner Enabled", earnBannerEnabled, { earnBannerEnabled = it }, accentColor = IndigoAccent)
                Arena3dToggleRow("Post-Match Ludo Interstitial Enabled", ludoInterstitialEnabled, { ludoInterstitialEnabled = it }, accentColor = IndigoAccent)
            }
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(
                value = rewardedUnit,
                onValueChange = { rewardedUnit = it },
                label = "Rewarded Ad Unit ID (blank = Google Test)"
            )
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(
                value = bannerUnit,
                onValueChange = { bannerUnit = it },
                label = "Banner Ad Unit ID (blank = Google Test)"
            )
            Spacer(Modifier.height(8.dp))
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
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save AdMob Config",
                onClick = {
                    onSaveAdMob(
                        adMobSettings.copy(
                            adsEnabled = adsEnabled,
                            bannerEnabled = homeBannerEnabled || earnBannerEnabled,
                            homeBannerEnabled = homeBannerEnabled,
                            earnBannerEnabled = earnBannerEnabled,
                            interstitialEnabled = ludoInterstitialEnabled,
                            ludoInterstitialEnabled = ludoInterstitialEnabled,
                            rewardedUnitId = rewardedUnit.trim(),
                            bannerUnitId = bannerUnit.trim(),
                            rewardBcpPerAd = adRewardBcp.toLongOrNull() ?: adMobSettings.rewardBcpPerAd,
                            dailyAdLimit = adLimit.toLongOrNull() ?: adMobSettings.dailyAdLimit,
                            perUserTotalAdLimit = (adTotalLimit.toLongOrNull() ?: adMobSettings.perUserTotalAdLimit).coerceAtLeast(0L)
                        )
                    )
                },
                containerColor = IndigoAccent,
                contentColor = Color.White,
                skirtColor = IndigoSkirt,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Ludo Contest Game Points Settings
        var contestMode by remember(ludoSettings) { mutableStateOf(ludoSettings.contestModeEnabled) }
        var freePlay by remember(ludoSettings) { mutableStateOf(ludoSettings.freePlayEnabled) }
        var entryFees by remember(ludoSettings) { mutableStateOf(ludoSettings.entryFeesEnabled) }
        var p2Enabled by remember(ludoSettings) { mutableStateOf(ludoSettings.twoPlayerEnabled) }
        var p3Enabled by remember(ludoSettings) { mutableStateOf(ludoSettings.threePlayerEnabled) }
        var p4Enabled by remember(ludoSettings) { mutableStateOf(ludoSettings.fourPlayerEnabled) }
        var defaultFeeGp by remember(ludoSettings) { mutableStateOf(ludoSettings.defaultEntryFeeBcp.toString()) }
        var win2pGp by remember(ludoSettings) { mutableStateOf(ludoSettings.defaultWinRewardBcp.toString()) }
        var win3pGp by remember(ludoSettings) { mutableStateOf(ludoSettings.threePlayerWinRewardGp.toString()) }
        var win4pGp by remember(ludoSettings) { mutableStateOf(ludoSettings.fourPlayerWinRewardGp.toString()) }
        var starterGp by remember(ludoSettings) { mutableStateOf(ludoSettings.dailyStarterGamePoints.toString()) }
        var extraSix by remember(ludoSettings) { mutableStateOf(ludoSettings.extraTurnOnSix) }
        var extraCapture by remember(ludoSettings) { mutableStateOf(ludoSettings.extraTurnOnCapture) }

        Arena3dCard(accentColor = GamePointsTeal, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.SportsEsports, accent = GamePointsTeal, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Ludo Contest & Game Points Rules",
                    subtitle = "Strict non-cashable contest points — never convertible to real cash",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dToggleRow("Contest Mode (GP Entry -> GP Prize)", contestMode, { contestMode = it }, icon = Icons.Filled.MonetizationOn, accentColor = GamePointsTeal)
                Arena3dToggleRow("Free-Play Mode Enabled", freePlay, { freePlay = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("GP Entry Fees Enabled", entryFees, { entryFees = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow(
                    title = "2P / 3P / 4P Modes Enabled",
                    checked = p2Enabled && p3Enabled && p4Enabled,
                    onCheckedChange = {
                        p2Enabled = true
                        p3Enabled = it
                        p4Enabled = it
                    },
                    accentColor = GamePointsTeal
                )
                Arena3dToggleRow(
                    title = "Extra Turn on 6 / Capture",
                    checked = extraSix && extraCapture,
                    onCheckedChange = {
                        extraSix = it
                        extraCapture = it
                    },
                    accentColor = GamePointsTeal
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = defaultFeeGp,
                    onValueChange = { defaultFeeGp = it },
                    label = "Entry GP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = starterGp,
                    onValueChange = { starterGp = it },
                    label = "Starter GP/Day",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = win2pGp,
                    onValueChange = { win2pGp = it },
                    label = "2P Prize GP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = win3pGp,
                    onValueChange = { win3pGp = it },
                    label = "3P Prize GP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = win4pGp,
                    onValueChange = { win4pGp = it },
                    label = "4P Prize GP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Ludo Contest Rules",
                onClick = {
                    onSaveLudo(
                        ludoSettings.copy(
                            contestModeEnabled = contestMode,
                            freePlayEnabled = freePlay,
                            entryFeesEnabled = entryFees,
                            twoPlayerEnabled = p2Enabled,
                            threePlayerEnabled = p3Enabled,
                            fourPlayerEnabled = p4Enabled,
                            defaultEntryFeeBcp = (defaultFeeGp.toLongOrNull() ?: ludoSettings.defaultEntryFeeBcp).coerceAtLeast(0L),
                            defaultWinRewardBcp = (win2pGp.toLongOrNull() ?: ludoSettings.defaultWinRewardBcp).coerceAtLeast(0L),
                            threePlayerWinRewardGp = (win3pGp.toLongOrNull() ?: ludoSettings.threePlayerWinRewardGp).coerceAtLeast(0L),
                            fourPlayerWinRewardGp = (win4pGp.toLongOrNull() ?: ludoSettings.fourPlayerWinRewardGp).coerceAtLeast(0L),
                            dailyStarterGamePoints = (starterGp.toLongOrNull() ?: ludoSettings.dailyStarterGamePoints).coerceIn(5L, 500L),
                            extraTurnOnSix = extraSix,
                            extraTurnOnCapture = extraCapture
                        )
                    )
                },
                containerColor = GamePointsTeal,
                contentColor = Color.White,
                skirtColor = GamePointsSkirt,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun rewardFeatureMeta(key: String): Pair<String, ImageVector> = when (key) {
    "daily_checkin" -> "Daily Check-In" to Icons.Filled.EventAvailable
    "scratch_card" -> "Scratch Card" to Icons.Filled.AutoAwesome
    "spin_wheel" -> "Spin Wheel" to Icons.Filled.Casino
    else -> key.replace("_", " ").replaceFirstChar { it.uppercase() } to Icons.Filled.Star
}

@Composable
fun AdminOpsSection(
    supportRequests: List<SupportRequest>,
    adminRoles: List<AdminRole>,
    onPublishAnnouncement: (String, String, String) -> Unit,
    onCreateCampaign: (String, String, String, Long, Long, Boolean) -> Unit,
    onReplySupport: (String, SupportStatus, String) -> Unit,
    onGrantAdminRole: (String, String, AdminRoleType) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        var annTitle by remember { mutableStateOf("") }
        var annBody by remember { mutableStateOf("") }
        var annPriority by remember { mutableStateOf("INFO") }

        Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Campaign, accent = MaterialTheme.colorScheme.primary, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Broadcast Announcement",
                    subtitle = "Push live notice banners across all student home feeds",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("INFO", "PROMO", "ALERT").forEach { p ->
                    Arena3dPillTab(
                        selected = annPriority == p,
                        label = p,
                        selectedColor = when (p) {
                            "ALERT" -> CoralDanger
                            "PROMO" -> GoldAccent
                            else -> MaterialTheme.colorScheme.primary
                        },
                        selectedSecondaryColor = when (p) {
                            "ALERT" -> CoralDanger
                            "PROMO" -> GoldAccent
                            else -> MaterialTheme.colorScheme.primary
                        },
                        onClick = { annPriority = p },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(value = annTitle, onValueChange = { annTitle = it }, label = "Title")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = annBody, onValueChange = { annBody = it }, label = "Message", singleLine = false, minLines = 2)
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Publish Announcement",
                icon = Icons.Filled.NotificationsActive,
                onClick = {
                    if (annTitle.isNotBlank() && annBody.isNotBlank()) {
                        onPublishAnnouncement(annTitle, annBody, annPriority)
                        annTitle = ""
                        annBody = ""
                    }
                },
                enabled = annTitle.isNotBlank() && annBody.isNotBlank(),
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        var campTitle by remember { mutableStateOf("") }
        var campSponsor by remember { mutableStateOf("") }
        var campReward by remember { mutableStateOf("50") }
        Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Star, accent = GoldAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Sponsored Campaign",
                    subtitle = "Create featured partner tasks and bonus pools",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(value = campTitle, onValueChange = { campTitle = it }, label = "Campaign Title")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(value = campSponsor, onValueChange = { campSponsor = it }, label = "Sponsor", modifier = Modifier.weight(1f))
                Arena3dTextField(
                    value = campReward,
                    onValueChange = { campReward = it },
                    label = "Reward BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Create Campaign",
                onClick = {
                    val reward = campReward.toLongOrNull() ?: 50L
                    if (campTitle.isNotBlank() && campSponsor.isNotBlank()) {
                        onCreateCampaign(campTitle, campSponsor, "Sponsored partner promotion", reward * 100L, reward, true)
                        campTitle = ""
                        campSponsor = ""
                    }
                },
                enabled = campTitle.isNotBlank() && campSponsor.isNotBlank(),
                containerColor = GoldAccent,
                contentColor = Color.White,
                skirtColor = GoldSkirt,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        SectionHeader(title = "Support Tickets (${supportRequests.size})", subtitle = "Respond to student queries and payout inquiries")
        if (supportRequests.isEmpty()) {
            EmptyStateCard(
                title = "No Support Tickets",
                message = "Student help desk requests will appear here as soon as they are submitted."
            )
        } else {
            supportRequests.take(15).forEach { req ->
                var replyText by remember(req.id) { mutableStateOf(req.adminReply) }
                Arena3dCard(accentColor = MaterialTheme.colorScheme.secondary, contentPadding = PaddingValues(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(req.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        StatusPill(req.status, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Text("${req.category} • User: ${req.userId.take(10)} • ${formatTimestamp(req.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text(req.message, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Arena3dTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        label = "Admin Reply",
                        singleLine = false,
                        minLines = 2
                    )
                    Spacer(Modifier.height(10.dp))
                    Tactile3dButton(
                        text = "Resolve & Reply",
                        onClick = { onReplySupport(req.id, SupportStatus.RESOLVED, replyText) },
                        height = 44.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        var newAdminUid by remember { mutableStateOf("") }
        var newAdminEmail by remember { mutableStateOf("") }
        var selectedRole by remember { mutableStateOf(AdminRoleType.MODERATOR) }
        Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.AdminPanelSettings, accent = IndigoAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Admin Role Management",
                    subtitle = "Active admins: ${adminRoles.count { it.active }}",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(value = newAdminUid, onValueChange = { newAdminUid = it }, label = "Target Firebase UID")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = newAdminEmail, onValueChange = { newAdminEmail = it }, label = "Target Google Email")
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AdminRoleType.entries) { r ->
                    Arena3dPillTab(
                        selected = selectedRole == r,
                        label = r.name,
                        selectedColor = IndigoAccent,
                        selectedSecondaryColor = IndigoAccent,
                        onClick = { selectedRole = r }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Grant Admin Role",
                onClick = {
                    if (newAdminUid.isNotBlank() && newAdminEmail.isNotBlank()) {
                        onGrantAdminRole(newAdminUid, newAdminEmail, selectedRole)
                        newAdminUid = ""
                        newAdminEmail = ""
                    }
                },
                enabled = newAdminUid.isNotBlank() && newAdminEmail.isNotBlank(),
                containerColor = IndigoAccent,
                contentColor = Color.White,
                skirtColor = IndigoSkirt,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
            if (adminRoles.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    adminRoles.forEach { role ->
                        Arena3dCard(
                            accentColor = IndigoAccent,
                            elevation = 2.dp,
                            cornerRadius = 14.dp,
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${role.email} (${role.userId.take(8)}...)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusPill(
                                    text = role.role,
                                    containerColor = IndigoAccent.copy(alpha = 0.14f),
                                    contentColor = IndigoAccent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
