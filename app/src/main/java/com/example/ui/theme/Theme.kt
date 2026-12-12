package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ShiinaDarkColorScheme =
  darkColorScheme(
    primary = EmeraldCore,
    onPrimary = ObsidianBlack,
    primaryContainer = ColorTokens.PrimaryContainer,
    onPrimaryContainer = EmeraldGlow,
    secondary = CyberCyan,
    onSecondary = ObsidianBlack,
    secondaryContainer = ColorTokens.SecondaryContainer,
    onSecondaryContainer = CyberCyan,
    tertiary = AmberSignal,
    onTertiary = ObsidianBlack,
    background = ObsidianBlack,
    onBackground = TextPrimary,
    surface = CarbonSurface,
    onSurface = TextPrimary,
    surfaceVariant = GraphiteCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLow = CarbonSurface,
    surfaceContainer = GraphiteCard,
    surfaceContainerHigh = ElevatedBezel,
    outline = GunmetalBorder,
    error = CrimsonAlert,
    onError = TextPrimary,
  )

private object ColorTokens {
  val PrimaryContainer = androidx.compose.ui.graphics.Color(0xFF0A2E23)
  val SecondaryContainer = androidx.compose.ui.graphics.Color(0xFF082936)
}

val ShiinaShapes =
  Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

@Composable
fun ShiinaGamepadTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = ShiinaDarkColorScheme,
    typography = ShiinaTypography,
    shapes = ShiinaShapes,
    content = content,
  )
}
