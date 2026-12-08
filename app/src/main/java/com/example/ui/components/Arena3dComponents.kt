package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent

/**
 * Tactile 3D-layered surface card with soft drop shadow, specular top-left bevel highlight,
 * and subtle surface depth sheen. Works seamlessly in both Light (Daylight Fintech) and Dark mode.
 */
@Composable
fun Arena3dCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    elevation: Dp = 6.dp,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val motionEnabled = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (onClick != null && enabled && motionEnabled && pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "arena_3d_card_scale"
    )
    val shape = RoundedCornerShape(cornerRadius)
    val baseModifier = modifier
        .fillMaxWidth()
        .shadow(
            elevation = if (pressed && onClick != null) 2.dp else elevation,
            shape = shape,
            ambientColor = accentColor.copy(alpha = 0.16f),
            spotColor = accentColor.copy(alpha = 0.20f)
        )
        .clip(shape)
        .background(
            Brush.verticalGradient(
                colors = listOf(
                    containerColor,
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f).compositeOverSafe(containerColor)
                )
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.65f),
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.85f),
                    accentColor.copy(alpha = 0.16f)
                )
            ),
            shape = shape
        )
        .let { m ->
            if (onClick != null) {
                m.clickable(
                    interactionSource = interaction,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                )
            } else m
        }

    Box(
        modifier = baseModifier.let { m ->
            if (scale != 1f) {
                m.then(Modifier.pressableScale(interaction, enabled = enabled && onClick != null, motionEnabled = motionEnabled))
            } else m
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

private fun Color.compositeOverSafe(background: Color): Color {
    val a = this.alpha
    return Color(
        red = this.red * a + background.red * (1f - a),
        green = this.green * a + background.green * (1f - a),
        blue = this.blue * a + background.blue * (1f - a),
        alpha = 1f
    )
}

/**
 * Physical extruded 3D tactile CTA button with an underside skirt that compresses on press.
 */
@Composable
fun Tactile3dButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    skirtColor: Color = BrandBlueSkirt,
    cornerRadius: Dp = 16.dp,
    height: Dp = 52.dp
) {
    val motionEnabled = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val depth = 4.dp
    val pressOffset by animateDpAsState(
        targetValue = if (enabled && !isLoading && pressed) depth else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "tactile_press_offset"
    )
    val effectiveContainer = if (enabled) containerColor else MaterialTheme.colorScheme.surfaceVariant
    val effectiveContent = if (enabled) contentColor else MaterialTheme.colorScheme.onSurfaceVariant
    val effectiveSkirt = if (enabled) skirtColor else MaterialTheme.colorScheme.outline
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .height(height + depth)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled && !isLoading,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        // 3D Base Skirt
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .align(Alignment.BottomCenter)
                .clip(shape)
                .background(effectiveSkirt)
        )
        // Top Pressable Cap
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .offset(y = if (motionEnabled) pressOffset else 0.dp)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            effectiveContainer,
                            effectiveContainer.copy(alpha = 0.92f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (enabled) 0.42f else 0.1f),
                            Color.Transparent
                        )
                    ),
                    shape = shape
                ),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.2.dp,
                        color = effectiveContent
                    )
                    Spacer(Modifier.width(8.dp))
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = effectiveContent,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = effectiveContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Glossy 3D icon pedestal with soft inner specular highlight and shadow.
 */
@Composable
fun Arena3dIconBadge(
    icon: ImageVector,
    accent: Color,
    contentDescription: String? = null,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .shadow(4.dp, RoundedCornerShape(14.dp), ambientColor = accent.copy(alpha = 0.25f))
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.22f),
                        accent.copy(alpha = 0.08f)
                    )
                )
            )
            .border(
                1.dp,
                Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.65f), accent.copy(alpha = 0.28f))
                ),
                RoundedCornerShape(14.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = accent,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Compact 3D Game Points badge clearly isolating Non-Cashable Contest Points from BCP.
 */
@Composable
fun GamePointsPill(
    gamePoints: Long,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(999.dp)
    Surface(
        color = GamePointsTeal.copy(alpha = 0.14f),
        shape = shape,
        modifier = modifier
            .border(1.dp, GamePointsTeal.copy(alpha = 0.35f), shape)
            .clip(shape)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(GamePointsTeal)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "${formatBcp(gamePoints)} GP",
                style = MaterialTheme.typography.labelMedium,
                color = GamePointsTeal,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

/**
 * Custom Canvas radial ring gauge showing progress or split proportions smoothly.
 */
@Composable
fun ArenaRadialRingCanvas(
    progress: Float,
    centerLabel: String,
    centerSubLabel: String? = null,
    primaryColor: Color = EmeraldBright,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    size: Dp = 84.dp,
    strokeWidth: Dp = 9.dp,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (clamped > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(primaryColor, GoldAccent, primaryColor)),
                    startAngle = -90f,
                    sweepAngle = 360f * clamped,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!centerSubLabel.isNullOrBlank()) {
                Text(
                    text = centerSubLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Custom Canvas split bar for Withdrawable vs Non-Cashable BCP ratio.
 */
@Composable
fun WalletSplitGaugeBar(
    eligibleBalance: Long,
    nonCashableBalance: Long,
    modifier: Modifier = Modifier
) {
    val total = (eligibleBalance + nonCashableBalance).coerceAtLeast(1L)
    val eligibleRatio = (eligibleBalance.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val primary = EmeraldBright
    val secondary = GoldAccent
    val track = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(999.dp))
        ) {
            drawRect(color = track, size = this.size)
            val eligibleWidth = this.size.width * eligibleRatio
            if (eligibleWidth > 0f) {
                drawRect(
                    color = primary,
                    topLeft = Offset.Zero,
                    size = Size(eligibleWidth, this.size.height)
                )
            }
            if (nonCashableBalance > 0L) {
                drawRect(
                    color = secondary,
                    topLeft = Offset(eligibleWidth, 0f),
                    size = Size(this.size.width - eligibleWidth, this.size.height)
                )
            }
        }
    }
}

@Composable
fun ArenaOverlayChipBox(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.46f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        content = content
    )
}
