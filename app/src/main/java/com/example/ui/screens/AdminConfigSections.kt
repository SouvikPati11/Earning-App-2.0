package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.AccentThemePreset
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

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(
                title = "Payment Methods, Rates & Fees",
                subtitle = "IMPS/Crypto rails default off until regional compliance checks pass"
            )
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
                Button(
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
                    modifier = Modifier.fillMaxWidth().testTag("admin_save_rail_button")
                ) { Text("Save ${current.method} Rail", fontWeight = FontWeight.Bold) }
            }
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
        // App-Wide Controls: Maintenance Mode, Theme Accent Presets & Feature Toggles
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

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(
                    title = "App Config, Maintenance & Accent Theme",
                    subtitle = "Global feature gates, maintenance notice & student brand theme"
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Maintenance Mode (Admins Bypass)", fontWeight = FontWeight.SemiBold)
                    Switch(checked = maintenanceMode, onCheckedChange = { maintenanceMode = it })
                }
                OutlinedTextField(
                    value = maintenanceMsg,
                    onValueChange = { maintenanceMsg = it },
                    label = { Text("Maintenance Banner Message") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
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

                Button(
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
                                ludoEnabled = ludoEn
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("admin_save_app_config_button")
                ) { Text("Save Global App Config", fontWeight = FontWeight.Bold) }
            }
        }

        // Daily Checkin / Scratch / Spin Config
        listOf("daily_checkin", "scratch_card", "spin_wheel").forEach { key ->
            val cfg = rewardConfigs[key] ?: RewardConfig(id = key, featureKey = key)
            var enabled by remember(cfg) { mutableStateOf(cfg.enabled) }
            var dailyLimit by remember(cfg) { mutableStateOf(cfg.dailyLimit.toString()) }
            var baseReward by remember(cfg) { mutableStateOf(cfg.baseRewardBcp.toString()) }
            var streakBonus by remember(cfg) { mutableStateOf(cfg.streakBonusBcp.toString()) }
            var withdrawable by remember(cfg) { mutableStateOf(cfg.withdrawableEligible) }

            val parsedScratch = remember(cfg.optionsJson) { RewardEngineLogic.parseScratchConfig(cfg.optionsJson) }
            var scratchPrizesText by remember(cfg) { mutableStateOf(parsedScratch.prizes.joinToString(", ")) }
            var revealBeforeClaim by remember(cfg) { mutableStateOf(parsedScratch.revealBeforeClaim) }
            var spinJsonText by remember(cfg) { mutableStateOf(cfg.optionsJson) }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(key.replace("_", " ").uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Switch(checked = enabled, onCheckedChange = { enabled = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dailyLimit,
                            onValueChange = { dailyLimit = it },
                            label = { Text("Daily Limit") },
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
                        if (key == "daily_checkin") {
                            OutlinedTextField(
                                value = streakBonus,
                                onValueChange = { streakBonus = it },
                                label = { Text("Streak +BCP") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (key == "scratch_card") {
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
                        OutlinedTextField(
                            value = spinJsonText,
                            onValueChange = { spinJsonText = it },
                            label = { Text("Spin Segments JSON (optional override)") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Withdrawable-eligible BCP", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = withdrawable, onCheckedChange = { withdrawable = it })
                    }

                    Button(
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
                                    baseRewardBcp = baseReward.toLongOrNull() ?: cfg.baseRewardBcp,
                                    streakBonusBcp = streakBonus.toLongOrNull() ?: cfg.streakBonusBcp,
                                    withdrawableEligible = withdrawable,
                                    optionsJson = updatedOptionsJson
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Update $key", fontWeight = FontWeight.SemiBold) }
                }
            }
        }

        // AdMob Controls
        var adsEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.adsEnabled) }
        var bannerEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.bannerEnabled) }
        var interstitialEnabled by remember(adMobSettings) { mutableStateOf(adMobSettings.interstitialEnabled) }
        var rewardedUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.rewardedUnitId) }
        var bannerUnit by remember(adMobSettings) { mutableStateOf(adMobSettings.bannerUnitId) }
        var adRewardBcp by remember(adMobSettings) { mutableStateOf(adMobSettings.rewardBcpPerAd.toString()) }
        var adLimit by remember(adMobSettings) { mutableStateOf(adMobSettings.dailyAdLimit.toString()) }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = "AdMob Controls", subtitle = "Rewarded Ad BCP is strictly locked non-cashable")
                AdminToggleRow("Enable Ads Globally", adsEnabled) { adsEnabled = it }
                AdminToggleRow("Banner / Interstitial Enabled", bannerEnabled && interstitialEnabled) {
                    bannerEnabled = it
                    interstitialEnabled = it
                }
                OutlinedTextField(
                    value = rewardedUnit,
                    onValueChange = { rewardedUnit = it },
                    label = { Text("Rewarded Ad Unit ID (blank = Google Test)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bannerUnit,
                    onValueChange = { bannerUnit = it },
                    label = { Text("Banner Ad Unit ID (blank = Google Test)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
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
                }
                Button(
                    onClick = {
                        onSaveAdMob(
                            adMobSettings.copy(
                                adsEnabled = adsEnabled,
                                bannerEnabled = bannerEnabled,
                                interstitialEnabled = interstitialEnabled,
                                rewardedUnitId = rewardedUnit.trim(),
                                bannerUnitId = bannerUnit.trim(),
                                rewardBcpPerAd = adRewardBcp.toLongOrNull() ?: adMobSettings.rewardBcpPerAd,
                                dailyAdLimit = adLimit.toLongOrNull() ?: adMobSettings.dailyAdLimit
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save AdMob Config", fontWeight = FontWeight.SemiBold) }
            }
        }

        // Ludo Settings
        var freePlay by remember(ludoSettings) { mutableStateOf(ludoSettings.freePlayEnabled) }
        var entryFees by remember(ludoSettings) { mutableStateOf(ludoSettings.entryFeesEnabled) }
        var defaultFee by remember(ludoSettings) { mutableStateOf(ludoSettings.defaultEntryFeeBcp.toString()) }
        var winReward by remember(ludoSettings) { mutableStateOf(ludoSettings.defaultWinRewardBcp.toString()) }
        var extraSix by remember(ludoSettings) { mutableStateOf(ludoSettings.extraTurnOnSix) }
        var extraCapture by remember(ludoSettings) { mutableStateOf(ludoSettings.extraTurnOnCapture) }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = "Ludo Arena Rules & Rewards")
                AdminToggleRow("Free-Play Mode Enabled", freePlay) { freePlay = it }
                AdminToggleRow("BCP Entry Fees Enabled", entryFees) { entryFees = it }
                AdminToggleRow("Extra Turn on 6 / Capture", extraSix && extraCapture) {
                    extraSix = it
                    extraCapture = it
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = defaultFee,
                        onValueChange = { defaultFee = it },
                        label = { Text("Default Entry BCP") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = winReward,
                        onValueChange = { winReward = it },
                        label = { Text("Win Reward BCP") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Button(
                    onClick = {
                        onSaveLudo(
                            ludoSettings.copy(
                                freePlayEnabled = freePlay,
                                entryFeesEnabled = entryFees,
                                defaultEntryFeeBcp = defaultFee.toLongOrNull() ?: ludoSettings.defaultEntryFeeBcp,
                                defaultWinRewardBcp = winReward.toLongOrNull() ?: ludoSettings.defaultWinRewardBcp,
                                extraTurnOnSix = extraSix,
                                extraTurnOnCapture = extraCapture
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save Ludo Rules", fontWeight = FontWeight.SemiBold) }
            }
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
        Text(label, style = MaterialTheme.typography.bodyMedium)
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

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = "Broadcast Announcement")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("INFO", "PROMO", "ALERT").forEach { p ->
                        FilterChip(selected = annPriority == p, onClick = { annPriority = p }, label = { Text(p) })
                    }
                }
                OutlinedTextField(value = annTitle, onValueChange = { annTitle = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = annBody, onValueChange = { annBody = it }, label = { Text("Message") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
                        if (annTitle.isNotBlank() && annBody.isNotBlank()) {
                            onPublishAnnouncement(annTitle, annBody, annPriority)
                            annTitle = ""
                            annBody = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Publish Announcement") }
            }
        }

        var campTitle by remember { mutableStateOf("") }
        var campSponsor by remember { mutableStateOf("") }
        var campReward by remember { mutableStateOf("50") }
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = "Sponsored Campaign")
                OutlinedTextField(value = campTitle, onValueChange = { campTitle = it }, label = { Text("Campaign Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                Button(
                    onClick = {
                        val reward = campReward.toLongOrNull() ?: 50L
                        if (campTitle.isNotBlank() && campSponsor.isNotBlank()) {
                            onCreateCampaign(campTitle, campSponsor, "Sponsored partner promotion", reward * 100L, reward, true)
                            campTitle = ""
                            campSponsor = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Create Campaign") }
            }
        }

        SectionHeader(title = "Support Tickets (${supportRequests.size})")
        supportRequests.take(15).forEach { req ->
            var replyText by remember(req.id) { mutableStateOf(req.adminReply) }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(req.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        StatusPill(req.status, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Text("${req.category} • User: ${req.userId.take(10)} • ${formatTimestamp(req.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(req.message, style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        label = { Text("Admin Reply") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onReplySupport(req.id, SupportStatus.RESOLVED, replyText) }, modifier = Modifier.weight(1f)) {
                            Text("Resolve & Reply")
                        }
                    }
                }
            }
        }

        var newAdminUid by remember { mutableStateOf("") }
        var newAdminEmail by remember { mutableStateOf("") }
        var selectedRole by remember { mutableStateOf(AdminRoleType.MODERATOR) }
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = "Admin Role Management", subtitle = "Active admins: ${adminRoles.count { it.active }}")
                OutlinedTextField(value = newAdminUid, onValueChange = { newAdminUid = it }, label = { Text("Target Firebase UID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = newAdminEmail, onValueChange = { newAdminEmail = it }, label = { Text("Target Google Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AdminRoleType.entries.forEach { r ->
                        FilterChip(selected = selectedRole == r, onClick = { selectedRole = r }, label = { Text(r.name) })
                    }
                }
                Button(
                    onClick = {
                        if (newAdminUid.isNotBlank() && newAdminEmail.isNotBlank()) {
                            onGrantAdminRole(newAdminUid, newAdminEmail, selectedRole)
                            newAdminUid = ""
                            newAdminEmail = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Grant Admin Role") }

                Spacer(Modifier.height(4.dp))
                adminRoles.forEach { role ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${role.email} (${role.userId.take(8)}...)", style = MaterialTheme.typography.bodyMedium)
                        Text(role.role, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
