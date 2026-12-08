package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val PulseEqDarkColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = OnAccentCyan,
    primaryContainer = AccentCyanContainer,
    onPrimaryContainer = AccentCyan,
    secondary = AccentBassRed,
    onSecondary = OnAccentBassRed,
    secondaryContainer = AccentBassRedContainer,
    onSecondaryContainer = AccentBassRed,
    tertiary = WarningAmber,
    onTertiary = BackgroundCharcoal,
    tertiaryContainer = WarningAmberContainer,
    onTertiaryContainer = WarningAmber,
    background = BackgroundCharcoal,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCardHigh,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = SurfaceWell,
    surfaceContainerLow = BackgroundCharcoal,
    surfaceContainer = SurfaceCard,
    surfaceContainerHigh = SurfaceCardHigh,
    outline = SurfaceBorder,
    outlineVariant = SurfaceBorderSubtle
)

private val PulseEqShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PulseEqTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PulseEqDarkColorScheme,
        typography = PulseEqTypography,
        shapes = PulseEqShapes,
        content = content
    )
}
