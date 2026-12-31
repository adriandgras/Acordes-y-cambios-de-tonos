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

private val DarkColorScheme = darkColorScheme(
    primary = AmberGoldBright,
    onPrimary = StageOnPrimary,
    primaryContainer = AmberContainerDark,
    onPrimaryContainer = AmberContainerLight,
    secondary = SanctuaryIndigoSoft,
    onSecondary = StageBackground,
    secondaryContainer = IndigoContainerDark,
    onSecondaryContainer = IndigoContainerLight,
    tertiary = TerracottaBright,
    onTertiary = StageBackground,
    tertiaryContainer = TerracottaContainerDark,
    onTertiaryContainer = TerracottaContainerLight,
    background = StageBackground,
    onBackground = IvoryText,
    surface = StageBackground,
    onSurface = IvoryText,
    surfaceVariant = StageSurfaceHigh,
    onSurfaceVariant = IvoryMuted,
    surfaceContainerLowest = StageBackground,
    surfaceContainerLow = StageSurfaceLow,
    surfaceContainer = StageSurface,
    surfaceContainerHigh = StageSurfaceHigh,
    surfaceContainerHighest = StageSurfaceHighest,
    outline = OutlineStage,
    outlineVariant = OutlineVariantStage,
    error = ErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

private val LightColorScheme = lightColorScheme(
    primary = AmberGold,
    onPrimary = Color.White,
    primaryContainer = AmberContainerLight,
    onPrimaryContainer = Color(0xFF3E2200),
    secondary = SanctuaryIndigo,
    onSecondary = Color.White,
    secondaryContainer = IndigoContainerLight,
    onSecondaryContainer = SanctuaryIndigo,
    tertiary = TerracottaAccent,
    onTertiary = Color.White,
    tertiaryContainer = TerracottaContainerLight,
    onTertiaryContainer = Color(0xFF411207),
    background = ParchmentBackground,
    onBackground = InkPrimary,
    surface = ParchmentBackground,
    onSurface = InkPrimary,
    surfaceVariant = ParchmentSurface,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = ParchmentLowest,
    surfaceContainerLow = ParchmentSurfaceLow,
    surfaceContainer = ParchmentSurface,
    surfaceContainerHigh = ParchmentSurfaceHigh,
    surfaceContainerHighest = ParchmentSurfaceHighest,
    outline = OutlineWarm,
    outlineVariant = OutlineVariantWarm,
    error = ErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * Resolves a semantic M3 container/content color pair for a tag's color index (0..5),
 * keeping every color tied to MaterialTheme tokens (works seamlessly with dynamic color).
 */
@Composable
fun tagColorsForIndex(colorIndex: Long): Pair<Color, Color> {
    val cs: ColorScheme = MaterialTheme.colorScheme
    return when ((colorIndex % 6L).toInt()) {
        0 -> cs.primaryContainer to cs.onPrimaryContainer
        1 -> cs.secondaryContainer to cs.onSecondaryContainer
        2 -> cs.tertiaryContainer to cs.onTertiaryContainer
        3 -> cs.surfaceContainerHighest to cs.primary
        4 -> cs.surfaceContainerHigh to cs.secondary
        else -> cs.surfaceContainerHigh to cs.tertiary
    }
}

@Composable
fun AcordesAlabanzaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
