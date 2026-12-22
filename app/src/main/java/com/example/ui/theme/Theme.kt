package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val GhostOtpColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = OnEmerald,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldPrimary,
    secondary = VermilionAccent,
    onSecondary = OnVermilion,
    secondaryContainer = VermilionContainer,
    onSecondaryContainer = VermilionAccent,
    tertiary = AmberWarning,
    onTertiary = ObsidianBg,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberWarning,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SurfaceLevel1,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceLevel2,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SurfaceLevel1,
    surfaceContainer = SurfaceLevel2,
    surfaceContainerHigh = SurfaceLevel3,
    surfaceContainerHighest = SurfaceLevel3,
    outline = BorderStrong,
    outlineVariant = BorderSubtle,
    error = ErrorCrimson,
    onError = ObsidianBg,
    errorContainer = ErrorContainer,
    onErrorContainer = ErrorCrimson
)

private val GhostOtpShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun GhostOtpTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GhostOtpColorScheme,
        typography = GhostOtpTypography,
        shapes = GhostOtpShapes,
        content = content
    )
}
