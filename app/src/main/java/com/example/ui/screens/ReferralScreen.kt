package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CmsPageConfig
import com.example.data.model.ReferralRecord
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.UserProfile
import com.example.domain.ReferralPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatCommissionPercent
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.PressedEmeraldInk
import com.example.ui.theme.VaultTextLight
import com.example.ui.theme.WalletNavyStart

@Composable
fun ReferralScreen(
    profile: UserProfile?,
    cmsPage: CmsPageConfig = CmsPageConfig(),
    referralSettings: ReferralSettingsPayload,
    referralsEnabled: Boolean,
    myReferrals: List<ReferralRecord>,
    myReferralPayouts: List<ReferralRecord> = emptyList(),
    inFlightActions: Set<String>,
    onRedeemCode: (String, () -> Unit) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var friendCode by remember { mutableStateOf("") }
    val myCode = remember(profile?.referralCode, profile?.userId) {
        val raw = profile?.referralCode?.takeIf { it.isNotBlank() }
            ?: profile?.userId?.let { ReferralPolicy.defaultCodeForUser(it) }.orEmpty()
        raw.takeIf { ReferralPolicy.isValidCode(it) } ?: "--"
    }
    val hasValidCode = ReferralPolicy.isValidCode(myCode)
    val isRedeeming = "redeem_referral" in inFlightActions
    val alreadyReferred = !profile?.referredBy.isNullOrBlank()
    val enabledLevels = remember(referralSettings) {
        referralSettings.levels.filter { it.enabled && (it.rewardBcp > 0L || it.commissionPercent > 0.0) }.sortedBy { it.level }
    }
    val combinedLedger = remember(myReferrals, myReferralPayouts) {
        (myReferrals + myReferralPayouts)
            .distinctBy { it.id.ifBlank { "${it.referredUserId}_${it.level}_${it.referralCode}" } }
            .sortedByDescending { it.createdAt?.seconds ?: 0L }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Showcase
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(26.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_referral_3d_hero_1796726235578),
                    contentDescription = "Referral Showcase",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, WalletNavyStart.copy(alpha = 0.88f))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = if (referralsEnabled && referralSettings.enabled) "PROGRAM ACTIVE" else "PAUSED",
                            containerColor = EmeraldBright.copy(alpha = 0.9f),
                            contentColor = PressedEmeraldInk
                        )
                        StatusPill(
                            text = "${maxOf(profile?.referralCount ?: 0L, myReferrals.size.toLong())} / ${referralSettings.maxReferralsPerUser} INVITED",
                            containerColor = Color.Black.copy(alpha = 0.55f),
                            contentColor = Color.White
                        )
                    }
                    Column {
                        Text(
                            text = cmsPage.heading.ifBlank { "Invite Students. Earn Together." },
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = cmsPage.description.ifBlank {
                                "You get +${referralSettings.referrerRewardBcp} BCP • Friend gets +${referralSettings.refereeRewardBcp} BCP on signup code claim"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = VaultTextLight
                        )
                    }
                }
            }
        }

        // Multi-Level Reward Tiers Card
        if (referralSettings.multiLevelEnabled && enabledLevels.isNotEmpty()) {
            item {
                Arena3dCard(
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Arena3dIconBadge(
                            icon = Icons.Filled.AccountTree,
                            accent = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Multi-Level Referral Tiers", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Earn across your campus network when invited friends bring others",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(enabledLevels, key = { it.level }) { rule ->
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "Level ${rule.level}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = buildString {
                                            append("+${rule.rewardBcp} BCP")
                                            if (rule.commissionPercent > 0.0) {
                                                append(" + ${formatCommissionPercent(rule.commissionPercent)}%")
                                            }
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                    if (referralSettings.eligibilityRuleNote.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = referralSettings.eligibilityRuleNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // My Invite Code Card
        item {
            Arena3dCard(accentColor = MaterialTheme.colorScheme.primary) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Arena3dIconBadge(
                        icon = Icons.Filled.CardGiftcard,
                        accent = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Your Invite Code", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Share with friends to earn BCP Points",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                ) {
                    Text(
                        text = myCode,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(vertical = 14.dp)
                            .fillMaxWidth()
                            .testTag("my_referral_code_text"),
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Arena3dSecondaryButton(
                        text = "Copy Code",
                        icon = Icons.Filled.ContentCopy,
                        onClick = {
                            if (hasValidCode) {
                                clipboard.setText(AnnotatedString(myCode))
                                onShowMessage("Referral code $myCode copied!")
                            } else {
                                onShowMessage("Your referral code is still loading. Please try again.")
                            }
                        },
                        enabled = hasValidCode,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("copy_referral_code_button")
                    )
                    if (cmsPage.buttonVisible) {
                        Tactile3dButton(
                            text = cmsPage.buttonLabel.ifBlank { "Share Invite" },
                            icon = Icons.Filled.Share,
                            onClick = {
                                val validatedUrl = if (hasValidCode) {
                                    ReferralPolicy.buildPlayStoreReferralUrl(myCode)
                                } else null
                                if (hasValidCode && (validatedUrl == null || !ReferralPolicy.isValidPlayStoreShareUrl(validatedUrl))) {
                                    onShowMessage("Unable to generate a valid referral link. Please retry.")
                                    return@Tactile3dButton
                                }
                                val shareText = ReferralPolicy.buildReferralShareMessage(
                                    rawCode = if (hasValidCode) myCode else "",
                                    refereeRewardBcp = referralSettings.refereeRewardBcp
                                )
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share BCP Reward Invite"))
                            },
                            enabled = hasValidCode,
                            containerColor = MaterialTheme.colorScheme.primary,
                            skirtColor = BrandBlueSkirt,
                            height = 46.dp,
                            cornerRadius = 14.dp,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_referral_button")
                        )
                    }
                }
            }
        }

        // Redeem Friend's Code Card
        item {
            Arena3dCard(accentColor = EmeraldPrimary) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Arena3dIconBadge(
                        icon = if (alreadyReferred) Icons.Filled.CheckCircle else Icons.Filled.GroupAdd,
                        accent = EmeraldPrimary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (alreadyReferred) "Invite Code Claimed" else "Have a Friend's Code?",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (alreadyReferred) {
                                "Referred by code ${profile?.referredByCode ?: "--"} • One claim per account"
                            } else {
                                "Enter once to unlock +${referralSettings.refereeRewardBcp} BCP Points"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!alreadyReferred) {
                    Spacer(Modifier.height(14.dp))
                    Arena3dTextField(
                        value = friendCode,
                        onValueChange = { friendCode = it.uppercase().filter { ch -> ch.isLetterOrDigit() || ch == '-' } },
                        label = "Enter Referral Code (e.g., A1B2C3D4)",
                        modifier = Modifier.testTag("referral_code_input")
                    )
                    Spacer(Modifier.height(12.dp))
                    Tactile3dButton(
                        text = if (isRedeeming) "Verifying Code..." else "Apply Invite Code (+${referralSettings.refereeRewardBcp} BCP)",
                        onClick = {
                            onRedeemCode(friendCode) { friendCode = "" }
                        },
                        enabled = referralsEnabled && referralSettings.enabled && friendCode.trim().length >= 4 && !isRedeeming,
                        isLoading = isRedeeming,
                        containerColor = EmeraldPrimary,
                        skirtColor = EmeraldSkirt,
                        height = 48.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("apply_referral_button")
                    )
                }
            }
        }

        // Anti-Fraud Disclosure
        item {
            Arena3dCard(
                cornerRadius = 20.dp,
                elevation = 4.dp,
                accentColor = GoldAccent,
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.52f),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Arena3dIconBadge(
                        icon = Icons.Filled.Shield,
                        accent = GoldAccent,
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Anti-Fraud Guard: Self-referrals, circular swaps, and duplicate claims are blocked automatically by backend rules.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // Referral Ledger
        item {
            SectionHeader(
                title = "Referral History",
                subtitle = "Bonuses credited to your BCP Wallet"
            )
        }

        if (combinedLedger.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Referrals Yet",
                    message = "Share code $myCode with friends to earn bonuses."
                )
            }
        } else {
            items(combinedLedger, key = { it.id.ifBlank { "${it.referredUserId}_${it.level}" } }) { rec ->
                Arena3dCard(
                    cornerRadius = 18.dp,
                    elevation = 3.dp,
                    accentColor = EmeraldPrimary,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StatusPill(
                                    text = "L${rec.level.coerceAtLeast(1L)}",
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = rec.referredUserName.ifBlank { "Student Player" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Code: ${rec.referralCode} • ${formatTimestamp(rec.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            text = if (rec.status == "CREDITED") "+${rec.referrerRewardBcp} BCP" else "SETTLING...",
                            containerColor = if (rec.status == "CREDITED") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = if (rec.status == "CREDITED") MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }
    }
}
