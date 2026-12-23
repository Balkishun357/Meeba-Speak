package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = LagoonPrimary,
    onPrimary = LagoonOnPrimary,
    primaryContainer = LagoonPrimaryContainer,
    onPrimaryContainer = LagoonOnPrimaryContainer,
    secondary = MangoSecondary,
    onSecondary = MangoOnSecondary,
    secondaryContainer = MangoSecondaryContainer,
    onSecondaryContainer = MangoOnSecondaryContainer,
    tertiary = SkyTertiary,
    onTertiary = SkyOnTertiary,
    tertiaryContainer = SkyTertiaryContainer,
    onTertiaryContainer = SkyOnTertiaryContainer,
    background = SunlitCreamBackground,
    onBackground = SoftCocoaInk,
    surface = SunlitSurface,
    onSurface = SoftCocoaInk,
    surfaceVariant = SoftSandSurfaceVariant,
    onSurfaceVariant = MutedInkOnSurfaceVariant,
    outline = SoftOutline,
    outlineVariant = SoftOutlineVariant,
    surfaceContainerLowest = SurfaceLowestLight,
    surfaceContainerLow = SurfaceLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceHighLight,
    surfaceContainerHighest = SurfaceHighestLight,
    error = BerryError,
    onError = BerryOnError,
    errorContainer = BerryErrorContainer,
    onErrorContainer = BerryOnErrorContainer
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkLagoonPrimary,
    onPrimary = DarkLagoonOnPrimary,
    primaryContainer = DarkLagoonPrimaryContainer,
    onPrimaryContainer = DarkLagoonOnPrimaryContainer,
    secondary = DarkMangoSecondary,
    onSecondary = DarkMangoOnSecondary,
    secondaryContainer = DarkMangoSecondaryContainer,
    onSecondaryContainer = DarkMangoOnSecondaryContainer,
    tertiary = DarkSkyTertiary,
    onTertiary = DarkSkyOnTertiary,
    tertiaryContainer = DarkSkyTertiaryContainer,
    onTertiaryContainer = DarkSkyOnTertiaryContainer,
    background = WarmNightBackground,
    onBackground = WarmNightOnBackground,
    surface = WarmNightBackground,
    onSurface = WarmNightOnBackground,
    surfaceVariant = WarmNightSurfaceVariant,
    onSurfaceVariant = WarmNightOnSurfaceVariant,
    outline = WarmNightOutline,
    outlineVariant = WarmNightOutlineVariant,
    surfaceContainerLowest = SurfaceLowestDark,
    surfaceContainerLow = SurfaceLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceHighDark,
    surfaceContainerHighest = SurfaceHighestDark,
    error = DarkBerryError,
    onError = DarkBerryOnError,
    errorContainer = DarkBerryErrorContainer,
    onErrorContainer = DarkBerryOnErrorContainer
)

val MeebaShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

/**
 * Defaults to the bright, sunlit child-friendly light theme so illustrations
 * blend warmly instead of sitting on a dark screen.
 */
@Composable
fun MeebaSpeakTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MeebaTypography,
        shapes = MeebaShapes,
        content = content
    )
}
