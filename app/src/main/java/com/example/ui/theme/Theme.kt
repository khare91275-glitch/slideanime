package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioAmber,
    onPrimary = StudioNavy950,
    primaryContainer = StudioAmberContainer,
    onPrimaryContainer = StudioAmber,
    secondary = StudioEmerald,
    onSecondary = StudioNavy950,
    secondaryContainer = StudioEmeraldContainer,
    onSecondaryContainer = StudioEmerald,
    tertiary = StudioSky,
    onTertiary = StudioNavy950,
    error = StudioRose,
    onError = StudioSlate100,
    errorContainer = StudioRoseContainer,
    onErrorContainer = StudioRose,
    background = StudioNavy950,
    onBackground = StudioSlate100,
    surface = StudioNavy900,
    onSurface = StudioSlate100,
    surfaceVariant = StudioNavy850,
    onSurfaceVariant = StudioSlate400,
    surfaceContainerLowest = StudioNavy950,
    surfaceContainerLow = StudioNavy900,
    surfaceContainer = StudioNavy850,
    surfaceContainerHigh = StudioNavy800,
    surfaceContainerHighest = StudioNavy700,
    outline = StudioNavy700,
    outlineVariant = StudioNavy800
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = StudioDarkColorScheme,
        typography = Typography,
        shapes = StudioShapes,
        content = content
    )
}
