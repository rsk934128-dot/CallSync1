package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val StudioColorScheme =
  darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = MidnightNavy,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldBright,
    secondary = CyanSecondary,
    onSecondary = MidnightNavy,
    secondaryContainer = CyanContainer,
    onSecondaryContainer = TextPrimary,
    tertiary = AmberWarning,
    onTertiary = MidnightNavy,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = TextPrimary,
    background = MidnightNavy,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateCard,
    surfaceContainerHigh = SlateElevated,
    outline = SlateBorder,
    error = CoralError,
    onError = TextPrimary,
    errorContainer = CoralContainer,
    onErrorContainer = TextPrimary,
  )

private val StudioShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

@Composable
fun CallSyncTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = StudioColorScheme,
    typography = AppTypography,
    shapes = StudioShapes,
    content = content,
  )
}
