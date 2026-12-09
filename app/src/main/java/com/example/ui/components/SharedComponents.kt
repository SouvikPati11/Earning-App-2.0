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
import androidx.compose.ui.viewinterop.AndroidView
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
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GamePointsTealBright
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccentDark
import com.example.ui.theme.PressedEmeraldInk
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.VaultHistoryTint
import com.example.ui.theme.VaultMintGlow
import com.example.ui.theme.VaultSubtleBlue
import com.example.ui.theme.VaultTextLight
import com.example.ui.theme.WalletNavyEnd
import com.example.ui.theme.WalletNavyMid
import com.example.ui.theme.WalletNavyStart
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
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

/**
 * Compact 3D BCP Arena graduation-cap + star + tilted Arena pill logo for the AppBar & Onboarding.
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
        Box(
            modifier = Modifier.size(34.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val swoosh = Path().apply {
                    moveTo(w * 0.14f, h * 0.44f)
                    cubicTo(w * 0.04f, h * 0.72f, w * 0.24f, h * 0.96f, w * 0.68f, h * 0.86f)
                    cubicTo(w * 0.42f, h * 0.86f, w * 0.22f, h * 0.68f, w * 0.28f, h * 0.48f)
                    close()
                }
                drawPath(
                    path = swoosh,
                    brush = Brush.linearGradient(colors = listOf(AuthGoldBright, AuthGoldRich, AuthGoldWarm))
                )
                val capTop = Path().apply {
                    moveTo(w * 0.12f, h * 0.28f)
                    lineTo(w * 0.56f, h * 0.08f)
                    lineTo(w * 0.90f, h * 0.24f)
                    lineTo(w * 0.46f, h * 0.44f)
                    close()
                }
                drawPath(
                    path = capTop,
                    brush = Brush.linearGradient(colors = listOf(AuthRoyalBlueBright, AuthRoyalBlueDeep))
                )
                val capBase = Path().apply {
                    moveTo(w * 0.30f, h * 0.36f)
                    lineTo(w * 0.46f, h * 0.43f)
                    lineTo(w * 0.72f, h * 0.31f)
                    lineTo(w * 0.72f, h * 0.46f)
                    cubicTo(w * 0.58f, h * 0.55f, w * 0.40f, h * 0.53f, w * 0.30f, h * 0.45f)
                    close()
                }
                drawPath(path = capBase, color = AuthRoyalBlueDeep)
                drawLine(
                    color = AuthGoldBright,
                    start = Offset(w * 0.24f, h * 0.31f),
                    end = Offset(w * 0.24f, h * 0.52f),
                    strokeWidth = w * 0.055f,
                    cap = StrokeCap.Round
                )
                val starCenter = Offset(w * 0.54f, h * 0.58f)
                val outerR = w * 0.23f
                val innerR = w * 0.10f
                val starPath = Path()
                for (i in 0 until 10) {
                    val angleRad = Math.toRadians((-90 + i * 36).toDouble())
                    val r = if (i % 2 == 0) outerR else innerR
                    val x = starCenter.x + (r * Math.cos(angleRad)).toFloat()
                    val y = starCenter.y + (r * Math.sin(angleRad)).toFloat()
                    if (i == 0) starPath.moveTo(x, y) else starPath.lineTo(x, y)
                }
                starPath.close()
                drawPath(
                    path = starPath,
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, AuthGoldBright, AuthGoldRich),
                        center = Offset(starCenter.x - outerR * 0.25f, starCenter.y - outerR * 0.25f),
                        radius = outerR * 1.4f
                    )
                )
            }
        }
        Spacer(Modifier.width(5.dp))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "BCP",
                    fontFamily = SpaceGroteskFontFamily,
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
                        .shadow(4.dp, RoundedCornerShape(999.dp), ambientColor = AuthRoyalBlue.copy(alpha = 0.35f))
                        .clip(RoundedCornerShape(999.dp))
                        .background(Brush.horizontalGradient(listOf(AuthRoyalBlueBright, AuthRoyalBlue)))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Arena",
                        fontFamily = SpaceGroteskFontFamily,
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

    val shape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = WalletNavyMid.copy(alpha = 0.35f),
                spotColor = EmeraldBright.copy(alpha = 0.25f)
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(WalletNavyStart, WalletNavyMid, WalletNavyEnd)
                )
            )
            .border(
                width = 1.25.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.42f),
                        EmeraldBright.copy(alpha = 0.45f),
                        Color.White.copy(alpha = 0.14f)
                    )
                ),
                shape = shape
            )
    ) {
        // Subtle 3D vault specular reflection orb in top-right
        Box(
            modifier = Modifier
                .size(160.dp)
                .align(Alignment.TopEnd)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.14f),
                            Color.Transparent
                        )
                    )
                )
        )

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
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.22f),
                                        Color.White.copy(alpha = 0.08f)
                                    )
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(14.dp)),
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
                            text = "BCP 3D VAULT",
                            style = MaterialTheme.typography.labelMedium,
                            color = VaultSubtleBlue
                        )
                        Text(
                            text = "Auditable Student Ledger",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f)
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
                        text = "VERIFIED",
                        containerColor = EmeraldBright.copy(alpha = 0.22f),
                        contentColor = VaultMintGlow
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = displayTotal,
                        style = MaterialTheme.typography.displayLarge,
                        color = Color.White,
                        modifier = Modifier.testTag("wallet_total_balance")
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "BCP",
                        style = MaterialTheme.typography.titleLarge,
                        color = GoldAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }

                // Clearly separated Ludo Contest Game Points badge
                Surface(
                    color = GamePointsTeal.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.border(
                        1.dp,
                        GamePointsTealBright.copy(alpha = 0.48f),
                        RoundedCornerShape(14.dp)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = "CONTEST POINTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = GamePointsTealBright
                        )
                        Text(
                            text = "${formatBcp(wallet.gamePointsBalance)} GP",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("wallet_game_points_balance")
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WalletMetricChip(
                    label = "Withdrawable",
                    value = "${formatBcp(wallet.eligibleBalance)} BCP",
                    accent = EmeraldBright,
                    modifier = Modifier.weight(1f)
                )
                WalletMetricChip(
                    label = "In-App Bonus",
                    value = "${formatBcp(wallet.nonCashableBalance)} BCP",
                    accent = GoldAccent,
                    modifier = Modifier.weight(1f)
                )
                WalletMetricChip(
                    label = "Reserved",
                    value = "${formatBcp(wallet.pendingReserved)} BCP",
                    accent = IndigoAccentDark,
                    modifier = Modifier.weight(1f)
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
                    containerColor = Color.White.copy(alpha = 0.14f),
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
private fun WalletMetricChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.White.copy(alpha = 0.10f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = VaultTextLight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
        modifier = modifier.border(
            width = 0.85.dp,
            color = contentColor.copy(alpha = 0.25f),
            shape = RoundedCornerShape(999.dp)
        )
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
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.verticalGradient(listOf(AuthRoyalBlueBright, AuthGoldBright))
                    )
            )
            Spacer(Modifier.width(10.dp))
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

@Composable
fun AdMobBannerBar(
    unitId: String,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return
    Arena3dCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        elevation = 3.dp,
        accentColor = MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 6.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    AdView(ctx).apply {
                        setAdSize(AdSize.BANNER)
                        adUnitId = unitId
                        loadAd(AdRequest.Builder().build())
                    }
                }
            )
        }
    }
}
