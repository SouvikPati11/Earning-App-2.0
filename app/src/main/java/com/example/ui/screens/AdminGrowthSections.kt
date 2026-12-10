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
    val poolSum = (totalEligibleBcp + totalNonCashableBcp + totalPendingReservedBcp).coerceAtLeast(1L)
    val eligibleFrac = totalEligibleBcp.toFloat() / poolSum.toFloat()
    val nonCashFrac = totalNonCashableBcp.toFloat() / poolSum.toFloat()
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
                    text = "Unified BCP Wallet & Pool Isolation",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$totalReferrals verified invites • $activeContestsCount live Game contests",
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
            val eligibleW = size.width * eligibleFrac
            val nonCashW = size.width * nonCashFrac
            val pendingW = (size.width - eligibleW - nonCashW).coerceAtLeast(0f)

            if (eligibleW > 0f) {
                drawRect(color = EmeraldBright, topLeft = Offset.Zero, size = Size(eligibleW, size.height))
            }
            if (nonCashW > 0f) {
                drawRect(color = GoldAccent, topLeft = Offset(eligibleW, 0f), size = Size(nonCashW, size.height))
            }
            if (pendingW > 0f && totalPendingReservedBcp > 0L) {
                drawRect(color = GamePointsTeal, topLeft = Offset(eligibleW + nonCashW, 0f), size = Size(pendingW, size.height))
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            EconomyLegendDot("Withdrawable", "${formatBcp(totalEligibleBcp)} BCP", EmeraldBright)
            EconomyLegendDot("Ad & Bonus", "${formatBcp(totalNonCashableBcp)} BCP", GoldAccent)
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
        var referrerBonusText by remember(referralSettings) { mutableStateOf(referralSettings.referrerRewardBcp.toString()) }
        var refereeBonusText by remember(referralSettings) { mutableStateOf(referralSettings.refereeRewardBcp.toString()) }
        var maxRefText by remember(referralSettings) { mutableStateOf(referralSettings.maxReferralsPerUser.toString()) }
        var refWithdrawable by remember(referralSettings) { mutableStateOf(referralSettings.rewardWithdrawableEligible) }
        var ruleNote by remember(referralSettings) { mutableStateOf(referralSettings.eligibilityRuleNote) }
        var levelRules by remember(referralSettings) {
            mutableStateOf(
                referralSettings.levels.ifEmpty { ReferralSettingsPayload.defaultLevels() }
                    .sortedBy { it.level }
            )
        }

        Arena3dCard(accentColor = GamePointsTeal, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.CardGiftcard, accent = GamePointsTeal, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Multi-Level Referral Settings",
                    subtitle = "Configure Level 1, 2, 3+ rewards, referee bonus, and anti-fraud caps",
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
                title = "Multi-Level Commission Tree",
                subtitle = "Pays upline ancestors Level 1 -> Level ${levelRules.size}",
                icon = Icons.Filled.Hub,
                accentColor = GamePointsTeal,
                checked = multiLevelEnabled,
                onCheckedChange = { multiLevelEnabled = it }
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = referrerBonusText,
                    onValueChange = { referrerBonusText = it },
                    label = "Fallback L1 BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = refereeBonusText,
                    onValueChange = { refereeBonusText = it },
                    label = "Friend Bonus BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = maxRefText,
                    onValueChange = { maxRefText = it },
                    label = "Max/User",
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
                Text(
                    text = "Commission Tiers",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Arena3dCompactButton(
                    text = "Add Level",
                    icon = Icons.Filled.Add,
                    filled = false,
                    containerColor = GamePointsTeal,
                    onClick = {
                        val nextLvl = (levelRules.maxOfOrNull { it.level } ?: 0) + 1
                        if (nextLvl <= 6) {
                            levelRules = levelRules + ReferralLevelRule(level = nextLvl, rewardBcp = 5L, enabled = true)
                        }
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                levelRules.forEachIndexed { idx, rule ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = "L${rule.level}",
                            containerColor = GamePointsTeal.copy(alpha = 0.14f),
                            contentColor = GamePointsTeal
                        )
                        Arena3dTextField(
                            value = rule.rewardBcp.toString(),
                            onValueChange = { txt ->
                                val v = txt.toLongOrNull() ?: 0L
                                val mutable = levelRules.toMutableList()
                                mutable[idx] = rule.copy(rewardBcp = v.coerceAtLeast(0L))
                                levelRules = mutable
                            },
                            label = "Level ${rule.level} Reward (BCP)",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        Arena3dCompactButton(
                            text = if (rule.enabled) "ON" else "OFF",
                            filled = rule.enabled,
                            containerColor = GamePointsTeal,
                            contentColor = Color.White,
                            onClick = {
                                val mutable = levelRules.toMutableList()
                                mutable[idx] = rule.copy(enabled = !rule.enabled)
                                levelRules = mutable
                            }
                        )
                        if (levelRules.size > 1) {
                            IconButton(
                                onClick = {
                                    val mutable = levelRules.toMutableList()
                                    mutable.removeAt(idx)
                                    levelRules = mutable.mapIndexed { i, item -> item.copy(level = i + 1) }
                                }
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove Level", tint = CoralDanger)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow(
                title = "Withdrawable-eligible Referral Bonus",
                icon = Icons.Filled.VerifiedUser,
                accentColor = GamePointsTeal,
                checked = refWithdrawable,
                onCheckedChange = { refWithdrawable = it }
            )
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
                    val l1Reward = levelRules.firstOrNull { it.level == 1 }?.rewardBcp
                        ?: (referrerBonusText.toLongOrNull() ?: referralSettings.referrerRewardBcp)
                    onSaveReferralSettings(
                        ReferralSettingsPayload(
                            enabled = refEnabled,
                            referrerRewardBcp = (referrerBonusText.toLongOrNull() ?: l1Reward).coerceAtLeast(0L),
                            refereeRewardBcp = (refereeBonusText.toLongOrNull() ?: referralSettings.refereeRewardBcp).coerceAtLeast(0L),
                            rewardWithdrawableEligible = refWithdrawable,
                            maxReferralsPerUser = (maxRefText.toLongOrNull() ?: referralSettings.maxReferralsPerUser).coerceAtLeast(0L),
                            multiLevelEnabled = multiLevelEnabled,
                            levels = levelRules.mapIndexed { idx, r -> r.copy(level = idx + 1) },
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
