package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AuthCardBorderLight
import com.example.ui.theme.AuthDarkSkyMid
import com.example.ui.theme.AuthDarkSkyTop
import com.example.ui.theme.AuthGoldBright
import com.example.ui.theme.AuthHeroGlowTint
import com.example.ui.theme.AuthRoyalBlue
import com.example.ui.theme.AuthRoyalBlueBright
import com.example.ui.theme.AuthRoyalBlueDeep
import com.example.ui.theme.AuthSkyMid
import com.example.ui.theme.AuthSkyTop
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.VaultHistoryTint
import com.example.ui.theme.VaultSubtleBlue
import com.example.ui.theme.WalletNavyEnd
import com.example.ui.theme.WalletNavyMid
import com.example.ui.theme.WalletNavyStart

/**
 * Adaptive luminous sky atmosphere matching the Login Screen visual identity across all
 * User and Admin screens in both Daylight Fintech (Light) and Dark themes.
 */
@Composable
fun Arena3dAtmosphericBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val skyColors = if (isDark) {
        listOf(
            AuthDarkSkyTop,
            AuthDarkSkyMid,
            MaterialTheme.colorScheme.background
        )
    } else {
        listOf(
            AuthSkyTop.copy(alpha = 0.72f),
            AuthSkyMid.copy(alpha = 0.85f),
            MaterialTheme.colorScheme.background
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = skyColors))
    ) {
        // Soft ambient top-right glow orb for depth
        Box(
            modifier = Modifier
                .size(260.dp)
                .align(Alignment.TopEnd)
                .offset(x = 64.dp, y = (-40).dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            if (isDark) AuthRoyalBlueBright.copy(alpha = 0.14f) else AuthHeroGlowTint.copy(alpha = 0.45f),
                            Color.Transparent
                        )
                    )
                )
        )
        content()
    }
}

/**
 * Royal-blue-to-indigo 3D hero banner header for User & Admin sub-screens with specular gloss orb,
 * golden accent rim, 3D icon pedestal, and optional status pill / trailing action.
 */
@Composable
fun Arena3dPageHeroHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeText: String? = null,
    badgeColor: Color = GoldAccent,
    accentGlow: Color = EmeraldBright,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable RowScope.() -> Unit)? = null
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 12.dp,
                shape = shape,
                ambientColor = WalletNavyMid.copy(alpha = 0.32f),
                spotColor = AuthRoyalBlueBright.copy(alpha = 0.28f)
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(WalletNavyStart, WalletNavyMid, WalletNavyEnd)
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.45f),
                        AuthGoldBright.copy(alpha = 0.55f),
                        Color.White.copy(alpha = 0.14f)
                    )
                ),
                shape = shape
            )
    ) {
        Box(
            modifier = Modifier
                .size(140.dp)
                .align(Alignment.TopEnd)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accentGlow.copy(alpha = 0.22f),
                            Color.Transparent
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .shadow(6.dp, RoundedCornerShape(15.dp), ambientColor = badgeColor.copy(alpha = 0.35f))
                            .clip(RoundedCornerShape(15.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.24f),
                                        Color.White.copy(alpha = 0.08f)
                                    )
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(15.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultHistoryTint.copy(alpha = 0.88f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!badgeText.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    StatusPill(
                        text = badgeText,
                        containerColor = badgeColor.copy(alpha = 0.22f),
                        contentColor = Color.White
                    )
                }
                if (trailingContent != null) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        content = trailingContent
                    )
                }
            }
        }
    }
}

/**
 * Tactile 3D-layered surface card with soft drop shadow, specular top-left bevel highlight,
 * and subtle surface depth sheen. Works seamlessly in both Light (Daylight Fintech) and Dark mode.
 */
@Composable
fun Arena3dCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    elevation: Dp = 8.dp,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val motionEnabled = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (onClick != null && enabled && motionEnabled && pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "arena_3d_card_scale"
    )
    val shape = RoundedCornerShape(cornerRadius)
    val bottomTint = if (isDark) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.26f).compositeOverSafe(containerColor)
    } else {
        VaultSubtleBlue.copy(alpha = 0.14f).compositeOverSafe(containerColor)
    }
    val borderLightHighlight = if (isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.85f)
    val borderOutlineColor = if (isDark) MaterialTheme.colorScheme.outline.copy(alpha = 0.9f) else AuthCardBorderLight

    val baseModifier = modifier
        .fillMaxWidth()
        .shadow(
            elevation = if (pressed && onClick != null) 2.dp else elevation,
            shape = shape,
            ambientColor = accentColor.copy(alpha = 0.18f),
            spotColor = accentColor.copy(alpha = 0.24f)
        )
        .clip(shape)
        .background(
            Brush.verticalGradient(
                colors = listOf(containerColor, bottomTint)
            )
        )
        .border(
            width = 1.1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    borderLightHighlight,
                    borderOutlineColor,
                    accentColor.copy(alpha = 0.22f)
                )
            ),
            shape = shape
        )
        .let { m ->
            if (onClick != null) {
                m.clickable(
                    interactionSource = interaction,
                    indication = ripple(),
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
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val effectiveContainer = if (enabled) {
        containerColor
    } else {
        if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceVariant
    }
    val effectiveContent = if (enabled) {
        contentColor
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val effectiveSkirt = if (enabled) {
        skirtColor
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.72f)
    }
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
        // Base Skirt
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
                            effectiveContainer.copy(alpha = 0.94f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (enabled) 0.42f else 0.14f),
                            Color.Transparent
                        )
                    ),
                    shape = shape
                ),
            contentAlignment = Alignment.Center
        ) {
            CompositionLocalProvider(LocalContentColor provides effectiveContent) {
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
}

/**
 * Beveled 3D secondary button replacing flat OutlinedButton across User & Admin screens.
 */
@Composable
fun Arena3dSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = accentColor,
    cornerRadius: Dp = 15.dp,
    height: Dp = 46.dp
) {
    val motionEnabled = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val depth = 2.5.dp
    val pressOffset by animateDpAsState(
        targetValue = if (enabled && pressed) depth else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "secondary_3d_press"
    )
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedAccent = if (isDark && accentColor.luminance() < 0.25f) {
        MaterialTheme.colorScheme.primary
    } else {
        accentColor
    }
    val resolvedContainer = if (containerColor == MaterialTheme.colorScheme.surface && isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        containerColor
    }
    val effectiveContent = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        contentColor == accentColor -> resolvedAccent
        isDark && contentColor.luminance() < 0.25f && resolvedContainer.luminance() < 0.3f -> Color.White
        else -> contentColor
    }
    val skirtBg = if (enabled) resolvedAccent.copy(alpha = 0.28f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .height(height + depth)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .align(Alignment.BottomCenter)
                .clip(shape)
                .background(skirtBg)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .offset(y = if (motionEnabled) pressOffset else 0.dp)
                .clip(shape)
                .background(resolvedContainer)
                .border(
                    width = 1.15.dp,
                    color = if (enabled) resolvedAccent.copy(alpha = 0.52f) else MaterialTheme.colorScheme.outline,
                    shape = shape
                ),
            contentAlignment = Alignment.Center
        ) {
            CompositionLocalProvider(LocalContentColor provides effectiveContent) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 14.dp)
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = effectiveContent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = effectiveContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Compact tactile button for dense action rows (Lobby, Admin controls, card actions).
 */
@Composable
fun Arena3dCompactButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = true,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = if (filled) MaterialTheme.colorScheme.onPrimary else containerColor
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val motionEnabled = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    val resolvedTint = if (!filled && isDark && containerColor.luminance() < 0.25f) {
        MaterialTheme.colorScheme.primary
    } else {
        containerColor
    }
    val bg = when {
        !enabled -> if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceVariant
        filled -> containerColor
        else -> resolvedTint.copy(alpha = if (isDark) 0.20f else 0.12f)
    }
    val border = when {
        !enabled -> MaterialTheme.colorScheme.outline
        filled -> Color.White.copy(alpha = 0.34f)
        else -> resolvedTint.copy(alpha = 0.48f)
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        !filled && contentColor == containerColor -> resolvedTint
        else -> contentColor
    }

    Surface(
        shape = shape,
        color = Color.Transparent,
        shadowElevation = if (filled && enabled) 4.dp else 1.dp,
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .heightIn(min = 40.dp)
            .pressableScale(interaction, enabled = enabled, motionEnabled = motionEnabled)
            .clip(shape)
            .background(
                if (filled && enabled) {
                    Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0.90f)))
                } else {
                    Brush.verticalGradient(listOf(bg, bg))
                }
            )
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Glossy 3D pill tab / selector replacing flat M3 FilterChips across User & Admin screens.
 */
@Composable
fun Arena3dPillTab(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selectedColor: Color = AuthRoyalBlue,
    selectedSecondaryColor: Color = AuthRoyalBlueBright
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val motionEnabled = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(999.dp)

    val containerBrush = if (selected) {
        Brush.horizontalGradient(listOf(selectedSecondaryColor, selectedColor))
    } else {
        val bg = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f) else Color.White
        Brush.verticalGradient(listOf(bg, bg))
    }
    val borderBrush = if (selected) {
        Brush.horizontalGradient(
            listOf(
                Color.White.copy(alpha = 0.50f),
                AuthGoldBright.copy(alpha = 0.65f),
                Color.White.copy(alpha = 0.40f)
            )
        )
    } else {
        val outline = if (isDark) MaterialTheme.colorScheme.outline else AuthCardBorderLight
        Brush.horizontalGradient(listOf(outline, outline))
    }
    val fg = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .shadow(
                elevation = if (selected) 7.dp else 2.dp,
                shape = shape,
                ambientColor = if (selected) selectedColor.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.08f)
            )
            .pressableScale(interaction, enabled = true, motionEnabled = motionEnabled)
            .clip(shape)
            .background(containerBrush)
            .border(1.1.dp, borderBrush, shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = if (selected) Color.White else selectedColor),
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 15.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Polished rounded 3D-styled input field matching the BCP Arena design language.
 */
@Composable
fun Arena3dTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    enabled: Boolean = true,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    supportingText: @Composable (() -> Unit)? = null
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val container = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = leadingIcon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        },
        singleLine = singleLine,
        minLines = minLines,
        enabled = enabled,
        isError = isError,
        keyboardOptions = keyboardOptions,
        supportingText = supportingText,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            disabledContainerColor = container.copy(alpha = 0.55f),
            focusedLabelColor = MaterialTheme.colorScheme.primary,
            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
            cursorColor = MaterialTheme.colorScheme.primary,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline
        ),
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * Clean 3D surface row for boolean settings & feature flags across User & Admin panels.
 */
@Composable
fun Arena3dToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true,
    switchModifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val shape = RoundedCornerShape(16.dp)
    val activeAccent = if (checked) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = if (isDark) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.44f),
        shape = shape,
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) accentColor.copy(alpha = 0.38f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (icon != null) {
                    Arena3dIconBadge(
                        icon = icon,
                        accent = activeAccent,
                        size = 38.dp,
                        iconSize = 19.dp
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = accentColor,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline
                ),
                modifier = switchModifier
            )
        }
    }
}

/**
 * Unified 3D modal dialog replacing plain M3 AlertDialogs across Auth, User, and Admin panels.
 */
@Composable
fun Arena3dDialog(
    title: String,
    onDismissRequest: () -> Unit,
    icon: ImageVector? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    subtitle: String? = null,
    confirmContent: (@Composable RowScope.() -> Unit)? = null,
    dismissContent: (@Composable RowScope.() -> Unit)? = null,
    bodyContent: @Composable ColumnScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val shape = RoundedCornerShape(28.dp)
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 18.dp,
                border = BorderStroke(
                    width = 1.2.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            if (isDark) Color.White.copy(alpha = 0.24f) else Color.White,
                            accentColor.copy(alpha = 0.35f),
                            AuthCardBorderLight
                        )
                    )
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .heightIn(max = 640.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Subtle 3D top royal-blue + gold accent strip
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(AuthRoyalBlueBright, accentColor, AuthGoldBright)
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (icon != null) {
                                Arena3dIconBadge(
                                    icon = icon,
                                    accent = accentColor,
                                    size = 42.dp,
                                    iconSize = 21.dp
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (!subtitle.isNullOrBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
                        Spacer(Modifier.height(14.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            content = bodyContent
                        )

                        if (confirmContent != null || dismissContent != null) {
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (dismissContent != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        content = dismissContent
                                    )
                                }
                                if (confirmContent != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        content = confirmContent
                                    )
                                }
                            }
                        }
                    }
                }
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
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val resolvedAccent = if (isDark && accent.luminance() < 0.25f) {
        MaterialTheme.colorScheme.primary
    } else {
        accent
    }
    Box(
        modifier = modifier
            .size(size)
            .shadow(4.dp, RoundedCornerShape(14.dp), ambientColor = resolvedAccent.copy(alpha = 0.25f))
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        resolvedAccent.copy(alpha = if (isDark) 0.28f else 0.20f),
                        resolvedAccent.copy(alpha = if (isDark) 0.14f else 0.08f)
                    )
                )
            )
            .border(
                1.dp,
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isDark) 0.25f else 0.65f),
                        resolvedAccent.copy(alpha = 0.36f)
                    )
                ),
                RoundedCornerShape(14.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = resolvedAccent,
            modifier = Modifier.size(iconSize)
        )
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
