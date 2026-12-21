package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.AdLoadState
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.DiamondContainerDark
import com.example.ui.theme.DiamondContainerLight
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.GoldSkirt

/**
 * Shared modern, premium Rewarded Ad claim popup used across Scratch Card,
 * Spin Wheel, Watch Ad, Skill/HTML Games, and Quiz.
 * Points are credited strictly after the full Rewarded Ad is verified.
 */
@Composable
fun RewardedAdClaimDialog(
    title: String,
    subtitle: String,
    rewardBcp: Long,
    rewardDiamonds: Long = 0L,
    availableBalanceBcp: Long? = null,
    description: String,
    icon: ImageVector = Icons.Filled.OndemandVideo,
    accentColor: Color = GoldDeepLight,
    primaryButtonText: String,
    primaryButtonTag: String,
    primaryButtonEnabled: Boolean = true,
    primaryButtonLoading: Boolean = false,
    primaryButtonColor: Color = GoldDeepLight,
    primaryButtonSkirt: Color = GoldSkirt,
    primaryButtonIcon: ImageVector? = Icons.Filled.OndemandVideo,
    secondaryButtonText: String? = "Skip",
    secondaryButtonTag: String? = null,
    secondaryButtonEnabled: Boolean = true,
    isCredited: Boolean = false,
    creditedText: String? = null,
    creditedTag: String? = null,
    adLoadState: AdLoadState? = null,
    adsReady: Boolean = true,
    requireAdStatus: Boolean = true,
    notice: String? = null,
    onPrimaryClick: () -> Unit,
    onSecondaryClick: (() -> Unit)? = null,
    onDismissRequest: () -> Unit
) {
    val headerAccent = if (isCredited) EmeraldPrimary else accentColor
    val effectiveSkirt = when {
        isCredited -> EmeraldSkirt
        primaryButtonColor == EmeraldPrimary -> EmeraldSkirt
        else -> primaryButtonSkirt
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 400.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(
                width = 1.dp,
                color = headerAccent.copy(alpha = 0.30f)
            )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Gradient Hero Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    headerAccent.copy(alpha = 0.22f),
                                    headerAccent.copy(alpha = 0.06f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            headerAccent,
                                            headerAccent.copy(alpha = 0.78f)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isCredited) Icons.Filled.CheckCircle else icon,
                                contentDescription = title,
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Text(
                            text = subtitle.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = headerAccent,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Reward Showcase & Body
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 22.dp, bottom = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (rewardBcp > 0L) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isCredited) {
                                EmeraldPrimary.copy(alpha = 0.14f)
                            } else {
                                GoldAccent.copy(alpha = 0.14f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isCredited) EmeraldPrimary.copy(alpha = 0.35f) else GoldAccent.copy(alpha = 0.40f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = if (isCredited) Icons.Filled.CheckCircle else Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = if (isCredited) EmeraldPrimary else GoldDeepLight,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "+${formatBcp(rewardBcp)} BCP",
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isCredited) EmeraldPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = if (isCredited) {
                                        creditedText ?: "CREDITED TO YOUR WALLET"
                                    } else {
                                        "Available Reward Points"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isCredited) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = if (creditedTag != null) Modifier.testTag(creditedTag) else Modifier
                                )
                            }
                        }
                    }

                    if (rewardDiamonds > 0L) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DiamondCyan.copy(alpha = 0.13f),
                            border = BorderStroke(1.dp, DiamondCyan.copy(alpha = 0.42f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "💎 +$rewardDiamonds Diamond${if (rewardDiamonds == 1L) "" else "s"}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = DiamondCyan
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isCredited) "Credited" else "Bonus • Tasks only",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // User's live wallet balance & Ad Readiness Row
                    if (availableBalanceBcp != null || (requireAdStatus && !isCredited)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (availableBalanceBcp != null) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AccountBalanceWallet,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Wallet: ${formatBcp(availableBalanceBcp)} BCP",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            if (requireAdStatus && !isCredited) {
                                val (dotColor, statusText) = when {
                                    !adsReady -> CoralDanger to "Ads Paused"
                                    adLoadState is AdLoadState.Ready -> EmeraldPrimary to "Ad Ready"
                                    adLoadState is AdLoadState.Loading -> GoldDeepLight to "Loading Ad"
                                    adLoadState is AdLoadState.Failed -> GoldDeepLight to "Tap to Retry"
                                    else -> MaterialTheme.colorScheme.primary to "Ready to Load"
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = dotColor.copy(alpha = 0.14f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        Text(
                                            text = statusText,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = dotColor
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    if (!isCredited && requireAdStatus && rewardBcp > 0L) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.40f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Credited only after full verified ad watch",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    if (!notice.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CoralDanger.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = notice,
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralDanger,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))

                    Tactile3dButton(
                        text = primaryButtonText,
                        icon = primaryButtonIcon,
                        enabled = primaryButtonEnabled,
                        isLoading = primaryButtonLoading,
                        onClick = onPrimaryClick,
                        containerColor = if (isCredited) EmeraldPrimary else primaryButtonColor,
                        skirtColor = effectiveSkirt,
                        height = 50.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(primaryButtonTag)
                    )

                    if (secondaryButtonText != null && onSecondaryClick != null) {
                        Arena3dSecondaryButton(
                            text = secondaryButtonText,
                            enabled = secondaryButtonEnabled,
                            onClick = onSecondaryClick,
                            height = 44.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .let { mod ->
                                    if (secondaryButtonTag != null) mod.testTag(secondaryButtonTag) else mod
                                }
                        )
                    }
                }
            }
        }
    }
}
