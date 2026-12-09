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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PowerSettingsNew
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.ReferralRecord
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.RemoveAdsSettingsPayload
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.GamePointsSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.IndigoSkirt

@Composable
fun AdminEconomyOverviewCanvasCard(
    totalEligibleBcp: Long,
    totalNonCashableBcp: Long,
    totalGamePoints: Long,
    totalReferrals: Int,
    adFreeUsersCount: Int
) {
    val poolSum = (totalEligibleBcp + totalNonCashableBcp + totalGamePoints).coerceAtLeast(1L)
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
                    text = "Economy & Pool Isolation",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$totalReferrals verified invites • $adFreeUsersCount Ad-Free accounts",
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
            val gpW = (size.width - eligibleW - nonCashW).coerceAtLeast(0f)

            if (eligibleW > 0f) {
                drawRect(color = EmeraldBright, topLeft = Offset.Zero, size = Size(eligibleW, size.height))
            }
            if (nonCashW > 0f) {
                drawRect(color = GoldAccent, topLeft = Offset(eligibleW, 0f), size = Size(nonCashW, size.height))
            }
            if (gpW > 0f && totalGamePoints > 0L) {
                drawRect(color = GamePointsTeal, topLeft = Offset(eligibleW + nonCashW, 0f), size = Size(gpW, size.height))
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            EconomyLegendDot("Withdrawable", "${formatBcp(totalEligibleBcp)} BCP", EmeraldBright)
            EconomyLegendDot("Ad/Bonus", "${formatBcp(totalNonCashableBcp)} BCP", GoldAccent)
            EconomyLegendDot("Contest Pool", "${formatBcp(totalGamePoints)} GP", GamePointsTeal)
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
fun AdminRemoveAdsAndReferralSection(
    removeAdsSettings: RemoveAdsSettingsPayload,
    referralSettings: ReferralSettingsPayload,
    allReferrals: List<ReferralRecord>,
    onSaveRemoveAdsSettings: (RemoveAdsSettingsPayload) -> Unit,
    onSaveReferralSettings: (ReferralSettingsPayload) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Remove Ads Settings Card
        var removeEnabled by remember(removeAdsSettings) { mutableStateOf(removeAdsSettings.enabled) }
        var allowSelfUnlock by remember(removeAdsSettings) { mutableStateOf(removeAdsSettings.allowSelfUnlockWithBcp) }
        var unlockCostText by remember(removeAdsSettings) { mutableStateOf(removeAdsSettings.unlockCostBcp.toString()) }
        var descText by remember(removeAdsSettings) { mutableStateOf(removeAdsSettings.featureDescription) }

        Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Block, accent = IndigoAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Remove Ads Experience",
                    subtitle = "Suppresses passive Banner & Interstitial ads while preserving Rewarded Videos",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow(
                title = "Remove Ads Feature Enabled",
                icon = Icons.Filled.PowerSettingsNew,
                accentColor = IndigoAccent,
                checked = removeEnabled,
                onCheckedChange = { removeEnabled = it }
            )
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow(
                title = "Allow Student Unlock with BCP",
                icon = Icons.Filled.LockOpen,
                accentColor = IndigoAccent,
                checked = allowSelfUnlock,
                onCheckedChange = { allowSelfUnlock = it }
            )
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(
                value = unlockCostText,
                onValueChange = { unlockCostText = it },
                label = "Unlock Cost (BCP)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(
                value = descText,
                onValueChange = { descText = it },
                label = "Feature Description",
                singleLine = false,
                minLines = 2
            )
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Remove Ads Rules",
                onClick = {
                    onSaveRemoveAdsSettings(
                        RemoveAdsSettingsPayload(
                            enabled = removeEnabled,
                            unlockCostBcp = (unlockCostText.toLongOrNull() ?: removeAdsSettings.unlockCostBcp).coerceAtLeast(10L),
                            allowSelfUnlockWithBcp = allowSelfUnlock,
                            featureDescription = descText.trim().ifBlank { removeAdsSettings.featureDescription }
                        )
                    )
                },
                containerColor = IndigoAccent,
                contentColor = Color.White,
                skirtColor = IndigoSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_remove_ads_button")
            )
        }

        // Referral Settings Card
        var refEnabled by remember(referralSettings) { mutableStateOf(referralSettings.enabled) }
        var referrerBonusText by remember(referralSettings) { mutableStateOf(referralSettings.referrerRewardBcp.toString()) }
        var refereeBonusText by remember(referralSettings) { mutableStateOf(referralSettings.refereeRewardBcp.toString()) }
        var maxRefText by remember(referralSettings) { mutableStateOf(referralSettings.maxReferralsPerUser.toString()) }
        var refWithdrawable by remember(referralSettings) { mutableStateOf(referralSettings.rewardWithdrawableEligible) }

        Arena3dCard(accentColor = GamePointsTeal, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.CardGiftcard, accent = GamePointsTeal, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Referral Program & Anti-Fraud Caps",
                    subtitle = "Server & client reject self-referrals, duplicates, and capped accounts",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow(
                title = "Referral Claims Enabled",
                icon = Icons.Filled.PowerSettingsNew,
                accentColor = GamePointsTeal,
                checked = refEnabled,
                onCheckedChange = { refEnabled = it }
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = referrerBonusText,
                    onValueChange = { referrerBonusText = it },
                    label = "Referrer BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = refereeBonusText,
                    onValueChange = { refereeBonusText = it },
                    label = "Friend BCP",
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
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow(
                title = "Withdrawable-eligible Referral Bonus",
                icon = Icons.Filled.VerifiedUser,
                accentColor = GamePointsTeal,
                checked = refWithdrawable,
                onCheckedChange = { refWithdrawable = it }
            )
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Referral Config",
                onClick = {
                    onSaveReferralSettings(
                        ReferralSettingsPayload(
                            enabled = refEnabled,
                            referrerRewardBcp = (referrerBonusText.toLongOrNull() ?: referralSettings.referrerRewardBcp).coerceAtLeast(1L),
                            refereeRewardBcp = (refereeBonusText.toLongOrNull() ?: referralSettings.refereeRewardBcp).coerceAtLeast(1L),
                            rewardWithdrawableEligible = refWithdrawable,
                            maxReferralsPerUser = (maxRefText.toLongOrNull() ?: referralSettings.maxReferralsPerUser).coerceAtLeast(0L)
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

        // Referral Audit Ledger
        SectionHeader(
            title = "Referral Audit Ledger (${allReferrals.size})",
            subtitle = "Latest verified campus invite redemptions"
        )
        if (allReferrals.isEmpty()) {
            EmptyStateCard(
                title = "No Referral Redemptions",
                message = "Verified campus invite claims will appear here automatically."
            )
        } else {
            allReferrals.take(15).forEach { rec ->
                Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Code ${rec.referralCode} -> ${rec.referredUserName.ifBlank { rec.referredUserId.take(10) }}",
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
