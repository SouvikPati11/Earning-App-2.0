package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.PowerSettingsNew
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.ReferralLevelRule
import com.example.data.model.ReferralRecord
import com.example.data.model.ReferralSettingsPayload
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.GamePointsSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent

@Composable
fun AdminEconomyOverviewCanvasCard(
    totalEligibleBcp: Long,
    totalNonCashableBcp: Long,
    totalPendingReservedBcp: Long,
    totalReferrals: Int,
    activeContestsCount: Int
) {
    val availableBcp = totalEligibleBcp + totalNonCashableBcp
    val poolSum = (availableBcp + totalPendingReservedBcp).coerceAtLeast(1L)
    val availableFrac = availableBcp.toFloat() / poolSum.toFloat()
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Arena3dCard(
        accentColor = MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(
                icon = Icons.Filled.Insights,
                accent = MaterialTheme.colorScheme.primary,
                contentDescription = "Economy Analytics"
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Unified BCP Wallet Overview",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$totalReferrals invites • $activeContestsCount active contests",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RoundedCornerShape(999.dp))
        ) {
            drawRect(color = trackColor, size = size)
            val availableW = size.width * availableFrac
            val pendingW = (size.width - availableW).coerceAtLeast(0f)

            if (availableW > 0f) {
                drawRect(color = EmeraldBright, topLeft = Offset.Zero, size = Size(availableW, size.height))
            }
            if (pendingW > 0f && totalPendingReservedBcp > 0L) {
                drawRect(color = GamePointsTeal, topLeft = Offset(availableW, 0f), size = Size(pendingW, size.height))
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            EconomyLegendDot("Circulating BCP", "${formatBcp(availableBcp)} BCP", EmeraldBright)
            EconomyLegendDot("Pending Hold", "${formatBcp(totalPendingReservedBcp)} BCP", GamePointsTeal)
        }
    }
}

@Composable
private fun EconomyLegendDot(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

private data class EditableReferralLevel(
    val level: Int,
    val rewardText: String,
    val commissionText: String,
    val enabled: Boolean
)

@Composable
fun AdminReferralMultiLevelSection(
    referralSettings: ReferralSettingsPayload,
    allReferrals: List<ReferralRecord>,
    allReferralPayouts: List<ReferralRecord>,
    onSaveReferralSettings: (ReferralSettingsPayload) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        var refEnabled by remember(referralSettings) { mutableStateOf(referralSettings.enabled) }
        var multiLevelEnabled by remember(referralSettings) { mutableStateOf(referralSettings.multiLevelEnabled) }
        var refereeBonusText by remember(referralSettings) { mutableStateOf(referralSettings.refereeRewardBcp.toString()) }
        var maxRefText by remember(referralSettings) { mutableStateOf(referralSettings.maxReferralsPerUser.toString()) }
        var ruleNote by remember(referralSettings) { mutableStateOf(referralSettings.eligibilityRuleNote) }
        var levelRows by remember(referralSettings) {
            val base = referralSettings.levels.ifEmpty { ReferralSettingsPayload.defaultLevels() }
                .sortedBy { it.level }
            mutableStateOf(
                base.map { rule ->
                    EditableReferralLevel(
                        level = rule.level,
                        rewardText = rule.rewardBcp.toString(),
                        commissionText = if (rule.commissionPercent % 1.0 == 0.0) {
                            rule.commissionPercent.toLong().toString()
                        } else {
                            rule.commissionPercent.toString()
                        },
                        enabled = rule.enabled
                    )
                }
            )
        }

        Arena3dCard(accentColor = GamePointsTeal, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.CardGiftcard, accent = GamePointsTeal, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Multi-Level Referral Settings",
                    subtitle = "First-time bonus + per-level BCP & % commission",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow(
                title = "Referral Program Enabled",
                icon = Icons.Filled.PowerSettingsNew,
                accentColor = GamePointsTeal,
                checked = refEnabled,
                onCheckedChange = { refEnabled = it }
            )
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow(
                title = "Multi-Level Rewards & Commission",
                subtitle = "Pays upline Levels 1–${levelRows.size}",
                icon = Icons.Filled.Hub,
                accentColor = GamePointsTeal,
                checked = multiLevelEnabled,
                onCheckedChange = { multiLevelEnabled = it }
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = refereeBonusText,
                    onValueChange = { refereeBonusText = it },
                    label = "First-Time Referral Bonus (BCP)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1.4f)
                )
                Arena3dTextField(
                    value = maxRefText,
                    onValueChange = { maxRefText = it },
                    label = "Max/User",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Referral Levels (BCP + Commission %)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Arena3dCompactButton(
                    text = "Add Level",
                    icon = Icons.Filled.Add,
                    filled = false,
                    containerColor = GamePointsTeal,
                    onClick = {
                        val nextLvl = levelRows.size + 1
                        if (nextLvl <= 10) {
                            levelRows = levelRows + EditableReferralLevel(
                                level = nextLvl,
                                rewardText = "5",
                                commissionText = "1",
                                enabled = true
                            )
                        }
                    },
                    modifier = Modifier.testTag("admin_add_referral_level_button")
                )
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                levelRows.forEachIndexed { idx, row ->
                    Arena3dCard(
                        accentColor = if (row.enabled) GamePointsTeal else MaterialTheme.colorScheme.outline,
                        cornerRadius = 14.dp,
                        elevation = 0.dp,
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = "Level ${row.level}",
                                containerColor = GamePointsTeal.copy(alpha = 0.14f),
                                contentColor = GamePointsTeal
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Arena3dCompactButton(
                                    text = if (row.enabled) "ON" else "OFF",
                                    filled = row.enabled,
                                    containerColor = GamePointsTeal,
                                    contentColor = Color.White,
                                    onClick = {
                                        val mutable = levelRows.toMutableList()
                                        mutable[idx] = row.copy(enabled = !row.enabled)
                                        levelRows = mutable
                                    }
                                )
                                if (levelRows.size > 1) {
                                    IconButton(
                                        onClick = {
                                            val mutable = levelRows.toMutableList()
                                            mutable.removeAt(idx)
                                            levelRows = mutable.mapIndexed { i, item -> item.copy(level = i + 1) }
                                        }
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete Level", tint = CoralDanger)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Arena3dTextField(
                                value = row.rewardText,
                                onValueChange = { txt ->
                                    val mutable = levelRows.toMutableList()
                                    mutable[idx] = row.copy(rewardText = txt)
                                    levelRows = mutable
                                },
                                label = "Reward (BCP)",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            Arena3dTextField(
                                value = row.commissionText,
                                onValueChange = { txt ->
                                    val mutable = levelRows.toMutableList()
                                    mutable[idx] = row.copy(commissionText = txt)
                                    levelRows = mutable
                                },
                                label = "Commission %",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Arena3dTextField(
                value = ruleNote,
                onValueChange = { ruleNote = it },
                label = "Eligibility Rule Note",
                singleLine = false,
                minLines = 2
            )
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Referral Program",
                onClick = {
                    val savedLevels = levelRows.mapIndexed { idx, row ->
                        ReferralLevelRule(
                            level = idx + 1,
                            rewardBcp = (row.rewardText.toLongOrNull() ?: 0L).coerceIn(0L, 100_000L),
                            enabled = row.enabled,
                            commissionPercent = (row.commissionText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 50.0)
                        )
                    }
                    val l1Reward = savedLevels.firstOrNull { it.level == 1 }?.rewardBcp
                        ?: referralSettings.referrerRewardBcp
                    onSaveReferralSettings(
                        ReferralSettingsPayload(
                            enabled = refEnabled,
                            referrerRewardBcp = l1Reward.coerceAtLeast(0L),
                            refereeRewardBcp = (refereeBonusText.toLongOrNull() ?: referralSettings.refereeRewardBcp).coerceAtLeast(0L),
                            rewardWithdrawableEligible = true,
                            maxReferralsPerUser = (maxRefText.toLongOrNull() ?: referralSettings.maxReferralsPerUser).coerceAtLeast(0L),
                            multiLevelEnabled = multiLevelEnabled,
                            levels = savedLevels,
                            eligibilityRuleNote = ruleNote.trim().ifBlank { referralSettings.eligibilityRuleNote }
                        )
                    )
                },
                containerColor = GamePointsTeal,
                contentColor = Color.White,
                skirtColor = GamePointsSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_referral_button")
            )
        }

        val combinedAudit = remember(allReferrals, allReferralPayouts) {
            (allReferralPayouts + allReferrals).sortedByDescending { it.createdAt?.seconds ?: 0L }
        }
        SectionHeader(
            title = "Referral & Commission Audit (${combinedAudit.size})",
            subtitle = "Verified direct and multi-level payouts"
        )
        if (combinedAudit.isEmpty()) {
            EmptyStateCard(
                title = "No Referral Redemptions",
                message = "Verified student invite claims and multi-level commissions will appear here."
            )
        } else {
            combinedAudit.take(18).forEach { rec ->
                Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "L${rec.level.coerceAtLeast(1L)} • Code ${rec.referralCode} -> ${rec.referredUserName.ifBlank { rec.referredUserId.take(10) }}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Referrer: ${rec.referrerUserId.take(10)} (+${rec.referrerRewardBcp} BCP) • Referee: +${rec.refereeRewardBcp} BCP • ${formatTimestamp(rec.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            text = rec.status,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}
