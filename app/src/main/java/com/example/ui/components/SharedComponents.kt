package com.example.ui.components

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowOutward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.BcpWallet
import com.example.ui.theme.AuthGoldBright
import com.example.ui.theme.AuthGoldRich
import com.example.ui.theme.AuthGoldWarm
import com.example.ui.theme.AuthRoyalBlue
import com.example.ui.theme.AuthRoyalBlueBright
import com.example.ui.theme.AuthRoyalBlueDeep
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.PressedEmeraldInk
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.VaultHistoryTint
import com.example.ui.theme.VaultMintGlow
import com.example.ui.theme.VaultSubtleBlue
import com.example.ui.theme.WalletNavyEnd
import com.example.ui.theme.WalletNavyMid
import com.example.ui.theme.WalletNavyStart
import com.google.firebase.Timestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale

fun formatTimestamp(ts: Timestamp?): String {
    if (ts == null) return "Just now"
    return SimpleDateFormat("dd MMM, HH:mm", Locale.US).format(ts.toDate())
}

fun formatBcp(value: Long): String =
    NumberFormat.getIntegerInstance(Locale.US).format(value)

fun formatCommissionPercent(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else String.format(Locale.US, "%.1f", value)

fun formatTransactionSource(source: String): String = when (source.uppercase(Locale.US)) {
    "DAILY_CHECKIN" -> "Daily Check-In"
    "SCRATCH_CARD" -> "Scratch Card"
    "SPIN_WHEEL" -> "Spin Wheel"
    "TASK_REWARD" -> "Task Reward"
    "ADMOB_REWARD" -> "AdMob Video Reward"
    "UNITY_AD_REWARD" -> "Unity Video Reward"
    "META_AD_REWARD" -> "Meta Video Reward"
    "WINNER_AD_BONUS" -> "Winner Ad Bonus"
    "WITHDRAWAL" -> "Withdrawal"
    "LUDO_MATCH" -> "Ludo Contest"
    "REFERRAL_BONUS" -> "Referral Reward"
    "ADMIN_ADJUSTMENT" -> "Admin Adjustment"
    "CAMPAIGN" -> "Campaign Reward"
    "REMOVE_ADS" -> "Ad-Free Unlock"
    "GAME_POINTS_BONUS" -> "Game Bonus"
    else -> source.lowercase(Locale.US)
        .split('_')
        .filter { it.isNotBlank() }
        .joinToString(" ") { it.replaceFirstChar { ch -> ch.uppercaseChar() } }
        .ifBlank { "Wallet Activity" }
}

private val AD_NETWORK_MASK_REGEX = Regex(
    pattern = "\\b(google\\s+admob|admob|unity\\s+ads?|meta\\s+audience\\s+network|facebook\\s+ads?|facebook|meta)\\b",
    option = RegexOption.IGNORE_CASE
)

fun formatUserTransactionSource(source: String): String = when (source.uppercase(Locale.US)) {
    "ADMOB_REWARD", "UNITY_AD_REWARD", "META_AD_REWARD" -> "Ad Reward"
    "WINNER_AD_BONUS" -> "Bonus Ad Reward"
    else -> formatTransactionSource(source)
}

fun sanitizeUserTransactionDescription(description: String, source: String): String {
    val raw = description.trim()
    if (raw.isBlank()) return formatUserTransactionSource(source)
    val stripped = AD_NETWORK_MASK_REGEX.replace(raw, "")
        .replace(Regex("\\(\\s*\\)"), "")
        .replace(Regex("\\s{2,}"), " ")
        .replace(Regex("\\s+([•-])\\s*([•-])\\s+"), " $1 ")
        .trim()
    return stripped.ifBlank { formatUserTransactionSource(source) }
}

fun formatStatusLabel(status: String): String =
    status.lowercase(Locale.US)
        .split('_')
        .filter { it.isNotBlank() }
        .joinToString(" ") { it.replaceFirstChar { ch -> ch.uppercaseChar() } }
        .ifBlank { status }

/**
 * Compact BCP Reward logo mark + wordmark for the AppBar & Onboarding.
 */
@Composable
fun BcpArenaCompactBrandMark(
    modifier: Modifier = Modifier,
    showSubtitle: Boolean = false
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val bcpInk = if (isDark) Color.White else AuthRoyalBlueDeep

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_art),
            contentDescription = "BCP Reward Logo",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(9.dp))
        )
        Spacer(Modifier.width(7.dp))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "BCP",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic,
                    fontSize = 18.sp,
                    lineHeight = 20.sp,
                    letterSpacing = (-0.5).sp,
                    color = bcpInk
                )
                Spacer(Modifier.width(5.dp))
                Box(
                    modifier = Modifier
                        .rotate(-3f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Brush.horizontalGradient(listOf(AuthRoyalBlueBright, AuthRoyalBlue)))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Reward",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontStyle = FontStyle.Italic,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        color = Color.White
                    )
                }
            }
            if (showSubtitle) {
                Text(
                    text = "Student Rewards Platform",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun BcpWalletHeroCard(
    wallet: BcpWallet,
    onEarnClick: () -> Unit,
    onWithdrawClick: () -> Unit,
    onHistoryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val motionEnabled = rememberMotionEnabled()
    val animatedTotal by animateIntAsState(
        targetValue = wallet.totalBalance.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
        animationSpec = tween(durationMillis = if (motionEnabled) 600 else 0),
        label = "wallet_balance_count"
    )
    val displayTotal = if (wallet.totalBalance > Int.MAX_VALUE) {
        formatBcp(wallet.totalBalance)
    } else {
        formatBcp(animatedTotal.toLong())
    }

    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(WalletNavyStart, WalletNavyMid, WalletNavyEnd)
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountBalanceWallet,
                            contentDescription = "BCP Wallet",
                            tint = EmeraldBright,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "BCP WALLET",
                            style = MaterialTheme.typography.labelMedium,
                            color = VaultSubtleBlue
                        )
                        Text(
                            text = "Available Balance",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onHistoryClick != null) {
                        IconButton(
                            onClick = onHistoryClick,
                            modifier = Modifier.testTag("hero_history_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = "Transaction History",
                                tint = VaultHistoryTint
                            )
                        }
                    }
                    StatusPill(
                        text = "BCP POINTS",
                        containerColor = EmeraldBright.copy(alpha = 0.22f),
                        contentColor = VaultMintGlow
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = displayTotal,
                    style = MaterialTheme.typography.displayLarge,
                    color = Color.White,
                    modifier = Modifier.testTag("wallet_total_balance")
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "BCP Points",
                    style = MaterialTheme.typography.titleMedium,
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 7.dp)
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Tactile3dButton(
                    text = "Earn BCP",
                    icon = Icons.Filled.Bolt,
                    onClick = onEarnClick,
                    containerColor = EmeraldBright,
                    contentColor = PressedEmeraldInk,
                    skirtColor = EmeraldSkirt,
                    height = 46.dp,
                    cornerRadius = 14.dp,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hero_earn_button")
                )
                Arena3dSecondaryButton(
                    text = "Withdraw",
                    icon = Icons.Filled.ArrowOutward,
                    onClick = onWithdrawClick,
                    accentColor = Color.White,
                    containerColor = WalletNavyMid,
                    contentColor = Color.White,
                    cornerRadius = 14.dp,
                    height = 46.dp,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hero_withdraw_button")
                )
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (actionText != null && onActionClick != null) {
            Spacer(Modifier.width(8.dp))
            Arena3dCompactButton(
                text = actionText,
                onClick = onActionClick,
                filled = false,
                containerColor = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun StudentTipBanner(
    title: String,
    tip: String,
    modifier: Modifier = Modifier
) {
    Arena3dCard(
        modifier = modifier,
        cornerRadius = 20.dp,
        elevation = 4.dp,
        accentColor = MaterialTheme.colorScheme.primary,
        containerColor = MaterialTheme.colorScheme.surface,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Arena3dIconBadge(
                icon = Icons.Filled.Lightbulb,
                accent = AuthGoldRich,
                contentDescription = "Student Tip",
                size = 40.dp,
                iconSize = 20.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = tip,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    message: String,
    showArtwork: Boolean = false
) {
    Arena3dCard(
        cornerRadius = 22.dp,
        elevation = 5.dp,
        accentColor = MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (showArtwork) {
                Image(
                    painter = painterResource(id = R.drawable.img_empty_wallet),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.height(14.dp))
            } else {
                Arena3dIconBadge(
                    icon = Icons.Filled.Inbox,
                    accent = MaterialTheme.colorScheme.primary,
                    size = 48.dp,
                    iconSize = 24.dp
                )
                Spacer(Modifier.height(12.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
