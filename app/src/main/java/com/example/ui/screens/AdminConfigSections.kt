package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.AccentThemePreset
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.GamePointsSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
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
        SectionHeader(
            title = "Payment Methods, Rates & Fees",
            subtitle = "IMPS/Crypto rails default off until regional compliance checks pass"
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            items(rules.indices.toList()) { idx ->
                val rule = rules[idx]
                FilterChip(
                    selected = idx == selectedIdx,
                    onClick = { selectedIdx = idx },
                    label = { Text(rule.method) }
                )
            }
        }
        if (current != null) {
            var enabled by remember(selectedIdx, current) { mutableStateOf(current.enabled) }
            var rateText by remember(selectedIdx, current) { mutableStateOf(current.exchangeRatePerBcp.toString()) }
            var feeText by remember(selectedIdx, current) { mutableStateOf(current.feePercent.toString()) }
            var minText by remember(selectedIdx, current) { mutableStateOf(current.minBcp.toString()) }
            var maxText by remember(selectedIdx, current) { mutableStateOf(current.maxBcp.toString()) }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(current.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(current.complianceNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = enabled, onCheckedChange = { enabled = it })
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    label = { Text("${current.currencyCode}/BCP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = feeText,
                    onValueChange = { feeText = it },
                    label = { Text("Fee %") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = minText,
                    onValueChange = { minText = it },
                    label = { Text("Min BCP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = maxText,
                    onValueChange = { maxText = it },
                    label = { Text("Max BCP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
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
            SectionHeader(
                title = "App Config, Maintenance & Accent Theme",
                subtitle = "Global feature gates, maintenance notice & student brand theme"
            )
            Spacer(Modifier.height(6.dp))
            AdminToggleRow("Maintenance Mode (Admins Bypass)", maintenanceMode) { maintenanceMode = it }
            OutlinedTextField(
                value = maintenanceMsg,
                onValueChange = { maintenanceMsg = it },
                label = { Text("Maintenance Banner Message") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Text("Accent Theme Preset", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AccentThemePreset.entries) { preset ->
                    FilterChip(
                        selected = accentPreset == preset.id,
                        onClick = { accentPreset = preset.id },
                        label = { Text(preset.label) }
                    )
                }
            }
            AdminToggleRow("Daily Check-In Enabled", checkinEn) { checkinEn = it }
            AdminToggleRow("Scratch Card Enabled", scratchEn) { scratchEn = it }
            AdminToggleRow("Spin Wheel Enabled", spinEn) { spinEn = it }
            AdminToggleRow("Tasks Enabled", tasksEn) { tasksEn = it }
            AdminToggleRow("Rewarded Ads Enabled", adsEn) { adsEn = it }
            AdminToggleRow("Withdrawals Enabled", withdrawalsEn) { withdrawalsEn = it }
            AdminToggleRow("Online Ludo Rooms Enabled", ludoEn) { ludoEn = it }
            AdminToggleRow("Referral Program Enabled", referralsEn) { referralsEn = it }

            Spacer(Modifier.height(8.dp))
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(key.replace("_", " ").uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dailyLimit,
                        onValueChange = { dailyLimit = it },
                        label = { Text("Daily Cap") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = totalLimit,
                        onValueChange = { totalLimit = it },
                        label = { Text("Lifetime Cap") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = baseReward,
                        onValueChange = { baseReward = it },
                        label = { Text("Base BCP") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (key == "daily_checkin") {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = streakBonus,
                        onValueChange = { streakBonus = it },
                        label = { Text("7-Day Streak Bonus (+BCP/day)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (key == "scratch_card") {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = scratchPrizesText,
                        onValueChange = { scratchPrizesText = it },
                        label = { Text("Scratch Prize Pool (comma-separated BCP)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    AdminToggleRow("Require Foil Scratch Before Claim", revealBeforeClaim) { revealBeforeClaim = it }
                }

                if (key == "spin_wheel") {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = spinJsonText,
                        onValueChange = { spinJsonText = it },
                        label = { Text("Spin Segments JSON (optional override)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AdminToggleRow("Require Rewarded Ad Before Unlock", requireAd) { requireAd = it }
                AdminToggleRow("Withdrawable-eligible BCP", withdrawable) { withdrawable = it }

                Spacer(Modifier.height(8.dp))
                Tactile3dButton(
                    text = "Update $key",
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
                    height = 44.dp,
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
            SectionHeader(title = "AdMob Placements & Caps", subtitle = "Rewarded Ad BCP is strictly locked non-cashable")
            Spacer(Modifier.height(6.dp))
            AdminToggleRow("Enable Ads Globally", adsEnabled) { adsEnabled = it }
            AdminToggleRow("Home Screen Banner Enabled", homeBannerEnabled) { homeBannerEnabled = it }
            AdminToggleRow("Earn Screen Banner Enabled", earnBannerEnabled) { earnBannerEnabled = it }
            AdminToggleRow("Post-Match Ludo Interstitial Enabled", ludoInterstitialEnabled) { ludoInterstitialEnabled = it }
            OutlinedTextField(
                value = rewardedUnit,
                onValueChange = { rewardedUnit = it },
                label = { Text("Rewarded Ad Unit ID (blank = Google Test)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = bannerUnit,
                onValueChange = { bannerUnit = it },
                label = { Text("Banner Ad Unit ID (blank = Google Test)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = adRewardBcp,
                    onValueChange = { adRewardBcp = it },
                    label = { Text("BCP / Ad") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = adLimit,
                    onValueChange = { adLimit = it },
                    label = { Text("Daily Cap") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = adTotalLimit,
                    onValueChange = { adTotalLimit = it },
                    label = { Text("Lifetime Cap") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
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
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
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
            SectionHeader(
                title = "Ludo Contest & Game Points Rules",
                subtitle = "Strict non-cashable contest points — never convertible to real cash"
            )
            Spacer(Modifier.height(6.dp))
            AdminToggleRow("Contest Mode (GP Entry -> GP Prize)", contestMode) { contestMode = it }
            AdminToggleRow("Free-Play Mode Enabled", freePlay) { freePlay = it }
            AdminToggleRow("GP Entry Fees Enabled", entryFees) { entryFees = it }
            AdminToggleRow("2P / 3P / 4P Modes Enabled", p2Enabled && p3Enabled && p4Enabled) {
                p2Enabled = true
                p3Enabled = it
                p4Enabled = it
            }
            AdminToggleRow("Extra Turn on 6 / Capture", extraSix && extraCapture) {
                extraSix = it
                extraCapture = it
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = defaultFeeGp,
                    onValueChange = { defaultFeeGp = it },
                    label = { Text("Entry GP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = starterGp,
                    onValueChange = { starterGp = it },
                    label = { Text("Starter GP/Day") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = win2pGp,
                    onValueChange = { win2pGp = it },
                    label = { Text("2P Prize GP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = win3pGp,
                    onValueChange = { win3pGp = it },
                    label = { Text("3P Prize GP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = win4pGp,
                    onValueChange = { win4pGp = it },
                    label = { Text("4P Prize GP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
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

@Composable
private fun AdminToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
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
            SectionHeader(title = "Broadcast Announcement")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("INFO", "PROMO", "ALERT").forEach { p ->
                    FilterChip(selected = annPriority == p, onClick = { annPriority = p }, label = { Text(p) })
                }
            }
            OutlinedTextField(value = annTitle, onValueChange = { annTitle = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = annBody, onValueChange = { annBody = it }, label = { Text("Message") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Tactile3dButton(
                text = "Publish Announcement",
                onClick = {
                    if (annTitle.isNotBlank() && annBody.isNotBlank()) {
                        onPublishAnnouncement(annTitle, annBody, annPriority)
                        annTitle = ""
                        annBody = ""
                    }
                },
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        var campTitle by remember { mutableStateOf("") }
        var campSponsor by remember { mutableStateOf("") }
        var campReward by remember { mutableStateOf("50") }
        Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(16.dp)) {
            SectionHeader(title = "Sponsored Campaign")
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = campTitle, onValueChange = { campTitle = it }, label = { Text("Campaign Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = campSponsor, onValueChange = { campSponsor = it }, label = { Text("Sponsor") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(
                    value = campReward,
                    onValueChange = { campReward = it },
                    label = { Text("Reward BCP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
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
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        SectionHeader(title = "Support Tickets (${supportRequests.size})")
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
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    label = { Text("Admin Reply") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Tactile3dButton(
                    text = "Resolve & Reply",
                    onClick = { onReplySupport(req.id, SupportStatus.RESOLVED, replyText) },
                    height = 44.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        var newAdminUid by remember { mutableStateOf("") }
        var newAdminEmail by remember { mutableStateOf("") }
        var selectedRole by remember { mutableStateOf(AdminRoleType.MODERATOR) }
        Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
            SectionHeader(title = "Admin Role Management", subtitle = "Active admins: ${adminRoles.count { it.active }}")
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = newAdminUid, onValueChange = { newAdminUid = it }, label = { Text("Target Firebase UID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = newAdminEmail, onValueChange = { newAdminEmail = it }, label = { Text("Target Google Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AdminRoleType.entries.forEach { r ->
                    FilterChip(selected = selectedRole == r, onClick = { selectedRole = r }, label = { Text(r.name) })
                }
            }
            Spacer(Modifier.height(8.dp))
            Tactile3dButton(
                text = "Grant Admin Role",
                onClick = {
                    if (newAdminUid.isNotBlank() && newAdminEmail.isNotBlank()) {
                        onGrantAdminRole(newAdminUid, newAdminEmail, selectedRole)
                        newAdminUid = ""
                        newAdminEmail = ""
                    }
                },
                height = 44.dp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            adminRoles.forEach { role ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${role.email} (${role.userId.take(8)}...)", style = MaterialTheme.typography.bodyMedium)
                    Text(role.role, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
