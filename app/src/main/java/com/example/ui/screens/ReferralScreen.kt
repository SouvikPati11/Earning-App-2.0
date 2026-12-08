package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ReferralRecord
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.UserProfile
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.WalletNavyStart

@Composable
fun ReferralScreen(
    profile: UserProfile?,
    referralSettings: ReferralSettingsPayload,
    referralsEnabled: Boolean,
    myReferrals: List<ReferralRecord>,
    inFlightActions: Set<String>,
    onRedeemCode: (String, () -> Unit) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var friendCode by remember { mutableStateOf("") }
    val myCode = profile?.referralCode?.ifBlank { "BCP-${profile.userId.take(6).uppercase()}" } ?: "--"
    val isRedeeming = "redeem_referral" in inFlightActions
    val alreadyReferred = !profile?.referredBy.isNullOrBlank()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 3D Hero Showcase
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .shadow(12.dp, RoundedCornerShape(26.dp))
                    .clip(RoundedCornerShape(26.dp))
                    .border(
                        1.dp,
                        Color.White.copy(alpha = 0.35f),
                        RoundedCornerShape(26.dp)
                    )
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_referral_3d_hero_1796726235578),
                    contentDescription = "Referral 3D Showcase",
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
                            contentColor = Color(0xFF022C22)
                        )
                        StatusPill(
                            text = "${profile?.referralCount ?: myReferrals.size} / ${referralSettings.maxReferralsPerUser} INVITED",
                            containerColor = Color.Black.copy(alpha = 0.55f),
                            contentColor = Color.White
                        )
                    }
                    Column {
                        Text(
                            text = "Invite Students. Earn Together.",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "You get +${referralSettings.referrerRewardBcp} BCP • Friend gets +${referralSettings.refereeRewardBcp} BCP on signup code claim",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFE2E8F0)
                        )
                    }
                }
            }
        }

        // My Invite Code 3D Card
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
                            text = "Share with classmates to build your bonus pool",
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
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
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
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(myCode))
                            onShowMessage("Referral code $myCode copied!")
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("copy_referral_code_button")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Code", fontWeight = FontWeight.SemiBold)
                    }
                    Tactile3dButton(
                        text = "Share Invite",
                        icon = Icons.Filled.Share,
                        onClick = {
                            val shareText = "Join me on BCP Arena! Enter my invite code $myCode after Google Sign-In to claim +${referralSettings.refereeRewardBcp} bonus BCP."
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share BCP Arena Invite"))
                        },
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

        // Redeem Friend's Code 3D Card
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
                                "Enter once to unlock +${referralSettings.refereeRewardBcp} In-App BCP"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!alreadyReferred) {
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = friendCode,
                        onValueChange = { friendCode = it.uppercase().filter { ch -> ch.isLetterOrDigit() || ch == '-' } },
                        label = { Text("Enter Referral Code (e.g., A1B2C3D4)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("referral_code_input")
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
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, GoldAccent.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Anti-Fraud Guard: Self-referrals, circular swaps, and duplicate claims are automatically blocked by Firebase security rules. Referral bonuses credit In-App Bonus BCP.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // Invited Friends Ledger
        item {
            SectionHeader(
                title = "Your Referral Ledger",
                subtitle = "Verified friends who claimed your invite code"
            )
        }

        if (myReferrals.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Invited Friends Yet",
                    message = "Share your code $myCode with campus friends. As soon as they apply it, your bonus is credited automatically!"
                )
            }
        } else {
            items(myReferrals, key = { it.id }) { rec ->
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
                            Text(
                                text = rec.referredUserName.ifBlank { "Student Player" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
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
