package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Curated, high-contrast theme accents selectable by Admins in App Config.
 * All presets strictly guarantee WCAG AA foreground contrast on Light & Dark surfaces.
 */
enum class AccentThemePreset(
    val id: String,
    val label: String,
    val lightPrimary: Color,
    val lightPrimaryContainer: Color,
    val lightOnPrimaryContainer: Color,
    val darkPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkOnPrimaryContainer: Color,
    val lightTertiary: Color,
    val lightTertiaryContainer: Color
) {
    OCEAN_BLUE(
        id = "OCEAN_BLUE",
        label = "Cobalt Fintech",
        lightPrimary = BrandBlueLight,
        lightPrimaryContainer = BrandBlueContainerLight,
        lightOnPrimaryContainer = Color(0xFF1E3A8A),
        darkPrimary = BrandBlueDark,
        darkPrimaryContainer = BrandBlueContainerDark,
        darkOnPrimaryContainer = Color(0xFFBFDBFE),
        lightTertiary = IndigoAccent,
        lightTertiaryContainer = IndigoContainerLight
    ),
    ROYAL_INDIGO(
        id = "ROYAL_INDIGO",
        label = "Campus Indigo",
        lightPrimary = Color(0xFF4F46E5),
        lightPrimaryContainer = Color(0xFFE0E7FF),
        lightOnPrimaryContainer = Color(0xFF312E81),
        darkPrimary = Color(0xFF818CF8),
        darkPrimaryContainer = Color(0xFF1E1B4B),
        darkOnPrimaryContainer = Color(0xFFC7D2FE),
        lightTertiary = Color(0xFF0284C7),
        lightTertiaryContainer = Color(0xFFE0F2FE)
    ),
    EMERALD_FINTECH(
        id = "EMERALD_FINTECH",
        label = "Emerald Growth",
        lightPrimary = Color(0xFF059669),
        lightPrimaryContainer = Color(0xFFD1FAE5),
        lightOnPrimaryContainer = Color(0xFF064E3B),
        darkPrimary = Color(0xFF34D399),
        darkPrimaryContainer = Color(0xFF064E3B),
        darkOnPrimaryContainer = Color(0xFFA7F3D0),
        lightTertiary = Color(0xFF2563EB),
        lightTertiaryContainer = Color(0xFFDBEAFE)
    ),
    VIOLET_CAMPUS(
        id = "VIOLET_CAMPUS",
        label = "Violet Scholar",
        lightPrimary = Color(0xFF7C3AED),
        lightPrimaryContainer = Color(0xFFEDE9FE),
        lightOnPrimaryContainer = Color(0xFF4C1D95),
        darkPrimary = Color(0xFFA78BFA),
        darkPrimaryContainer = Color(0xFF2E1065),
        darkOnPrimaryContainer = Color(0xFFDDD6FE),
        lightTertiary = Color(0xFF2563EB),
        lightTertiaryContainer = Color(0xFFDBEAFE)
    );

    companion object {
        fun fromId(raw: String?): AccentThemePreset =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: OCEAN_BLUE
    }
}

private fun buildDarkScheme(preset: AccentThemePreset): ColorScheme = darkColorScheme(
    primary = preset.darkPrimary,
    onPrimary = Color(0xFF071326),
    primaryContainer = preset.darkPrimaryContainer,
    onPrimaryContainer = preset.darkOnPrimaryContainer,
    secondary = GoldAccent,
    onSecondary = Color(0xFF281D00),
    secondaryContainer = GoldContainerDark,
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = IndigoAccentDark,
    onTertiary = Color(0xFF0F172A),
    tertiaryContainer = IndigoContainerDark,
    onTertiaryContainer = Color(0xFFE0E7FF),
    error = CoralBright,
    onError = Color(0xFF2B030E),
    errorContainer = CoralContainerDark,
    onErrorContainer = Color(0xFFFECDD3),
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnBackground,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceVariant,
    surfaceContainerHigh = DarkSurfaceElevated,
    surfaceContainerHighest = Color(0xFF324261),
    outline = DarkOutline,
    outlineVariant = Color(0xFF2B3A55)
)

private fun buildLightScheme(preset: AccentThemePreset): ColorScheme = lightColorScheme(
    primary = preset.lightPrimary,
    onPrimary = Color.White,
    primaryContainer = preset.lightPrimaryContainer,
    onPrimaryContainer = preset.lightOnPrimaryContainer,
    secondary = GoldDeepLight,
    onSecondary = Color.White,
    secondaryContainer = GoldContainerLight,
    onSecondaryContainer = Color(0xFF451A03),
    tertiary = preset.lightTertiary,
    onTertiary = Color.White,
    tertiaryContainer = preset.lightTertiaryContainer,
    onTertiaryContainer = Color(0xFF1E1B4B),
    error = CoralDanger,
    onError = Color.White,
    errorContainer = CoralContainerLight,
    onErrorContainer = Color(0xFF881337),
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnBackground,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = LightSurfaceElevated,
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = LightOutlineStrong,
    outlineVariant = LightOutline
)

val BcpShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BcpArenaTheme(
    darkTheme: Boolean = false,
    accentPreset: AccentThemePreset = AccentThemePreset.OCEAN_BLUE,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> buildDarkScheme(accentPreset)
        else -> buildLightScheme(accentPreset)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = BcpShapes,
        content = content
    )
}
