package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.CheckinConfigPayload
import com.example.data.model.RewardConfig
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.ScratchPrizeOption
import com.example.data.model.SpinSegment
import com.example.domain.RewardEngineLogic
import com.example.domain.SpinWheelPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs

private val SpinPaletteChoices = listOf(
    0xFF2563EB,
    0xFF059669,
    0xFF7C3AED,
    0xFFD97706,
    0xFF0EA5E9,
    0xFFE11D48,
    0xFF0D9488
)

@Composable
fun AdminRewardsConfigSection(
    rewardConfigs: Map<String, RewardConfig>,
    onSaveRewardConfig: (RewardConfig) -> Unit
) {
    val json = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Daily Check-in 7-Day Reward Config
        val checkinCfg = rewardConfigs["daily_checkin"] ?: RewardConfig(id = "daily_checkin", featureKey = "daily_checkin")
        val initialCheckin = remember(checkinCfg) {
            RewardEngineLogic.parseCheckinConfig(
                checkinCfg.optionsJson,
                checkinCfg.baseRewardBcp,
                checkinCfg.streakBonusBcp,
                checkinCfg.dailyBudgetBcp,
                json
            )
        }
        var ciEnabled by remember(checkinCfg) { mutableStateOf(checkinCfg.enabled) }
        var ciDailyCap by remember(checkinCfg) { mutableStateOf(checkinCfg.dailyLimit.toString()) }
        var ciRequireAd by remember(checkinCfg) { mutableStateOf(checkinCfg.requireRewardedAd) }
        var ciWithdrawable by remember(checkinCfg) { mutableStateOf(checkinCfg.withdrawableEligible) }
        var dayRewards by remember(checkinCfg) { mutableStateOf(initialCheckin.dailyRewards.map { it.toString() }) }

        Arena3dCard(accentColor = EmeraldPrimary, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.EventAvailable, accent = EmeraldPrimary, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Daily Check-In (7-Day Cycle)",
                    subtitle = "Configure exact Day 1 through Day 7 BCP Point rewards",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow("Daily Check-In Enabled", ciEnabled, { ciEnabled = it }, icon = Icons.Filled.PowerSettingsNew, accentColor = EmeraldPrimary)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (0..3).forEach { idx ->
                    Arena3dTextField(
                        value = dayRewards.getOrElse(idx) { "10" },
                        onValueChange = { v ->
                            val copy = dayRewards.toMutableList()
                            while (copy.size < 7) copy.add("10")
                            copy[idx] = v
                            dayRewards = copy
                        },
                        label = "Day ${idx + 1}",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (4..6).forEach { idx ->
                    Arena3dTextField(
                        value = dayRewards.getOrElse(idx) { "30" },
                        onValueChange = { v ->
                            val copy = dayRewards.toMutableList()
                            while (copy.size < 7) copy.add("30")
                            copy[idx] = v
                            dayRewards = copy
                        },
                        label = "Day ${idx + 1}",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Arena3dTextField(
                    value = ciDailyCap,
                    onValueChange = { ciDailyCap = it },
                    label = "Daily Cap",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow("Require Rewarded Ad to Check In", ciRequireAd, { ciRequireAd = it }, icon = Icons.Filled.PlayCircle, accentColor = EmeraldPrimary)
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow("Withdrawable-eligible BCP", ciWithdrawable, { ciWithdrawable = it }, icon = Icons.Filled.VerifiedUser, accentColor = EmeraldPrimary)
            Spacer(Modifier.height(12.dp))
            val parsedDays = dayRewards.map { (it.toLongOrNull() ?: 0L).coerceAtLeast(1L) }.take(7)
            Tactile3dButton(
                text = "Save 7-Day Check-In",
                onClick = {
                    val payload = CheckinConfigPayload(dailyRewards = parsedDays)
                    val maxReward = parsedDays.maxOrNull() ?: 50L
                    onSaveRewardConfig(
                        checkinCfg.copy(
                            id = "daily_checkin",
                            featureKey = "daily_checkin",
                            enabled = ciEnabled,
                            dailyLimit = (ciDailyCap.toLongOrNull() ?: 1L).coerceAtLeast(1L),
                            baseRewardBcp = parsedDays.firstOrNull() ?: 10L,
                            dailyBudgetBcp = maxOf(checkinCfg.dailyBudgetBcp, maxReward),
                            requireRewardedAd = ciRequireAd,
                            withdrawableEligible = ciWithdrawable,
                            optionsJson = json.encodeToString(payload)
                        )
                    )
                },
                containerColor = EmeraldPrimary,
                contentColor = Color.White,
                skirtColor = com.example.ui.theme.EmeraldSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_checkin_button")
            )
        }

        // 2. Scratch Card Weighted Prizes Editor
        val scratchCfg = rewardConfigs["scratch_card"] ?: RewardConfig(id = "scratch_card", featureKey = "scratch_card")
        val parsedScratch = remember(scratchCfg) { RewardEngineLogic.parseScratchConfig(scratchCfg.optionsJson, json) }
        val initialScratchOptions = remember(scratchCfg) { RewardEngineLogic.normalizedWeightedPrizes(parsedScratch) }

        var scEnabled by remember(scratchCfg) { mutableStateOf(scratchCfg.enabled) }
        var scDailyLimit by remember(scratchCfg) { mutableStateOf(scratchCfg.dailyLimit.toString()) }
        var scTotalLimit by remember(scratchCfg) { mutableStateOf(scratchCfg.perUserTotalLimit.toString()) }
        var scRequireAd by remember(scratchCfg) { mutableStateOf(scratchCfg.requireRewardedAd) }
        var scWithdrawable by remember(scratchCfg) { mutableStateOf(scratchCfg.withdrawableEligible) }
        var scRevealFirst by remember(scratchCfg) { mutableStateOf(parsedScratch.revealBeforeClaim) }
        var scOptions by remember(scratchCfg) { mutableStateOf(initialScratchOptions) }

        val scratchProbSum = scOptions.filter { it.enabled }.sumOf { it.probabilityPercent }
        val scratchValid = scOptions.any { it.enabled && it.rewardBcp > 0L } &&
            abs(scratchProbSum - 100.0) <= SpinWheelPolicy.PROBABILITY_TOLERANCE

        Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.AutoAwesome, accent = GoldAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Scratch Card Prizes & Odds",
                    subtitle = "Enabled odds sum: ${"%.1f".format(scratchProbSum)}% (must equal 100.0%)",
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    text = if (scratchValid) "100.0% OK" else "${"%.1f".format(scratchProbSum)}%",
                    containerColor = if (scratchValid) EmeraldPrimary.copy(alpha = 0.14f) else CoralDanger.copy(alpha = 0.14f),
                    contentColor = if (scratchValid) EmeraldPrimary else CoralDanger
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow("Scratch Card Enabled", scEnabled, { scEnabled = it }, icon = Icons.Filled.PowerSettingsNew, accentColor = GoldAccent)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = scDailyLimit,
                    onValueChange = { scDailyLimit = it },
                    label = "Daily Cap",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = scTotalLimit,
                    onValueChange = { scTotalLimit = it },
                    label = "Lifetime Cap (0=unlim)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Weighted Prize Options", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Arena3dCompactButton(
                    text = "Add Prize",
                    icon = Icons.Filled.Add,
                    filled = false,
                    containerColor = GoldAccent,
                    onClick = {
                        scOptions = scOptions + ScratchPrizeOption(
                            id = "sc_${scOptions.size + 1}",
                            rewardBcp = 15L,
                            probabilityPercent = 10.0,
                            enabled = true
                        )
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                scOptions.forEachIndexed { idx, opt ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Arena3dTextField(
                            value = opt.rewardBcp.toString(),
                            onValueChange = { v ->
                                val mutable = scOptions.toMutableList()
                                mutable[idx] = opt.copy(rewardBcp = (v.toLongOrNull() ?: 0L).coerceAtLeast(0L))
                                scOptions = mutable
                            },
                            label = "BCP",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        Arena3dTextField(
                            value = opt.probabilityPercent.toString(),
                            onValueChange = { v ->
                                val mutable = scOptions.toMutableList()
                                mutable[idx] = opt.copy(probabilityPercent = (v.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0))
                                scOptions = mutable
                            },
                            label = "Prob %",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        Arena3dCompactButton(
                            text = if (opt.enabled) "ON" else "OFF",
                            filled = opt.enabled,
                            containerColor = GoldAccent,
                            contentColor = Color.White,
                            onClick = {
                                val mutable = scOptions.toMutableList()
                                mutable[idx] = opt.copy(enabled = !opt.enabled)
                                scOptions = mutable
                            }
                        )
                        if (scOptions.size > 2) {
                            IconButton(
                                onClick = {
                                    val mutable = scOptions.toMutableList()
                                    mutable.removeAt(idx)
                                    scOptions = mutable
                                }
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove Prize", tint = CoralDanger)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow("Require Foil Scratch Before Claim", scRevealFirst, { scRevealFirst = it }, icon = Icons.Filled.TouchApp, accentColor = GoldAccent)
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow("Require Rewarded Ad Before Unlock", scRequireAd, { scRequireAd = it }, icon = Icons.Filled.PlayCircle, accentColor = GoldAccent)
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow("Withdrawable-eligible BCP", scWithdrawable, { scWithdrawable = it }, icon = Icons.Filled.VerifiedUser, accentColor = EmeraldPrimary)
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Scratch Card",
                enabled = scratchValid,
                onClick = {
                    val payload = ScratchConfigPayload(
                        prizes = scOptions.filter { it.enabled }.map { it.rewardBcp },
                        weightedPrizes = scOptions,
                        revealBeforeClaim = scRevealFirst
                    )
                    onSaveRewardConfig(
                        scratchCfg.copy(
                            id = "scratch_card",
                            featureKey = "scratch_card",
                            enabled = scEnabled,
                            dailyLimit = (scDailyLimit.toLongOrNull() ?: 2L).coerceAtLeast(1L),
                            perUserTotalLimit = (scTotalLimit.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                            requireRewardedAd = scRequireAd,
                            withdrawableEligible = scWithdrawable,
                            optionsJson = json.encodeToString(payload)
                        )
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_scratch_button")
            )
        }

        // 3. Spin Wheel Segment Editor (Strict 100.0% validation)
        val spinCfg = rewardConfigs["spin_wheel"] ?: RewardConfig(id = "spin_wheel", featureKey = "spin_wheel")
        val initialSegments = remember(spinCfg) {
            if (spinCfg.optionsJson.isNotBlank()) {
                try {
                    json.decodeFromString<List<SpinSegment>>(spinCfg.optionsJson).ifEmpty { SpinWheelPolicy.defaultSegments() }
                } catch (_: Exception) {
                    SpinWheelPolicy.defaultSegments()
                }
            } else SpinWheelPolicy.defaultSegments()
        }
        var spEnabled by remember(spinCfg) { mutableStateOf(spinCfg.enabled) }
        var spDailyLimit by remember(spinCfg) { mutableStateOf(spinCfg.dailyLimit.toString()) }
        var spTotalLimit by remember(spinCfg) { mutableStateOf(spinCfg.perUserTotalLimit.toString()) }
        var spRequireAd by remember(spinCfg) { mutableStateOf(spinCfg.requireRewardedAd) }
        var spWithdrawable by remember(spinCfg) { mutableStateOf(spinCfg.withdrawableEligible) }
        var segments by remember(spinCfg) { mutableStateOf(initialSegments) }

        val spinValidation = remember(segments) { SpinWheelPolicy.validateSegments(segments) }
        val spinTotalProb = segments.filter { it.enabled }.sumOf { it.probabilityPercent }

        Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Casino, accent = IndigoAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Spin Wheel Segments (100.0% Total)",
                    subtitle = spinValidation.exceptionOrNull()?.message ?: "All active wedge probabilities equal 100.0%",
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    text = "${"%.1f".format(spinTotalProb)}%",
                    containerColor = if (spinValidation.isSuccess) EmeraldPrimary.copy(alpha = 0.14f) else CoralDanger.copy(alpha = 0.14f),
                    contentColor = if (spinValidation.isSuccess) EmeraldPrimary else CoralDanger
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow("Spin Wheel Enabled", spEnabled, { spEnabled = it }, icon = Icons.Filled.PowerSettingsNew, accentColor = IndigoAccent)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = spDailyLimit,
                    onValueChange = { spDailyLimit = it },
                    label = "Daily Cap",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = spTotalLimit,
                    onValueChange = { spTotalLimit = it },
                    label = "Lifetime Cap (0=unlim)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Wheel Wedges (${segments.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Arena3dCompactButton(
                    text = "Add Wedge",
                    icon = Icons.Filled.Add,
                    filled = false,
                    containerColor = IndigoAccent,
                    onClick = {
                        val nextColor = SpinPaletteChoices[segments.size % SpinPaletteChoices.size]
                        segments = segments + SpinSegment(
                            id = "seg_${segments.size + 1}",
                            label = "20 BCP",
                            rewardBcp = 20L,
                            probabilityPercent = 0.0,
                            enabled = true,
                            colorHex = nextColor
                        )
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                segments.forEachIndexed { idx, seg ->
                    Arena3dCard(
                        accentColor = Color(seg.colorHex),
                        elevation = 2.dp,
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Arena3dTextField(
                                value = seg.label,
                                onValueChange = { txt ->
                                    val mutable = segments.toMutableList()
                                    mutable[idx] = seg.copy(label = txt)
                                    segments = mutable
                                },
                                label = "Label",
                                modifier = Modifier.weight(1.2f)
                            )
                            Arena3dTextField(
                                value = seg.rewardBcp.toString(),
                                onValueChange = { txt ->
                                    val v = (txt.toLongOrNull() ?: 0L).coerceAtLeast(0L)
                                    val mutable = segments.toMutableList()
                                    mutable[idx] = seg.copy(rewardBcp = v)
                                    segments = mutable
                                },
                                label = "BCP",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(0.8f)
                            )
                            Arena3dTextField(
                                value = seg.probabilityPercent.toString(),
                                onValueChange = { txt ->
                                    val v = (txt.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                                    val mutable = segments.toMutableList()
                                    mutable[idx] = seg.copy(probabilityPercent = v)
                                    segments = mutable
                                },
                                label = "Prob %",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(0.9f)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                                itemsIndexed(SpinPaletteChoices) { _, hex ->
                                    val selected = seg.colorHex == hex
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(Color(hex))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.5f),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                val mutable = segments.toMutableList()
                                                mutable[idx] = seg.copy(colorHex = hex)
                                                segments = mutable
                                            }
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Arena3dCompactButton(
                                    text = if (seg.enabled) "ON" else "OFF",
                                    filled = seg.enabled,
                                    containerColor = Color(seg.colorHex),
                                    contentColor = Color.White,
                                    onClick = {
                                        val mutable = segments.toMutableList()
                                        mutable[idx] = seg.copy(enabled = !seg.enabled)
                                        segments = mutable
                                    }
                                )
                                if (segments.size > 2) {
                                    IconButton(
                                        onClick = {
                                            val mutable = segments.toMutableList()
                                            mutable.removeAt(idx)
                                            segments = mutable
                                        }
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete Segment", tint = CoralDanger)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow("Require Rewarded Ad Before Spin", spRequireAd, { spRequireAd = it }, icon = Icons.Filled.PlayCircle, accentColor = IndigoAccent)
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow("Withdrawable-eligible BCP", spWithdrawable, { spWithdrawable = it }, icon = Icons.Filled.VerifiedUser, accentColor = EmeraldPrimary)
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Spin Wheel",
                enabled = spinValidation.isSuccess,
                onClick = {
                    onSaveRewardConfig(
                        spinCfg.copy(
                            id = "spin_wheel",
                            featureKey = "spin_wheel",
                            enabled = spEnabled,
                            dailyLimit = (spDailyLimit.toLongOrNull() ?: 3L).coerceAtLeast(1L),
                            perUserTotalLimit = (spTotalLimit.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                            requireRewardedAd = spRequireAd,
                            withdrawableEligible = spWithdrawable,
                            optionsJson = json.encodeToString(segments)
                        )
                    )
                },
                containerColor = IndigoAccent,
                contentColor = Color.White,
                skirtColor = com.example.ui.theme.IndigoSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_spin_button")
            )
        }
    }
}
