package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CopperPrimary,
    onPrimary = CopperOnPrimary,
    primaryContainer = CopperContainer,
    onPrimaryContainer = CopperOnContainer,
    secondary = NeuralTeal,
    onSecondary = NeuralTealOn,
    secondaryContainer = NeuralTealContainer,
    onSecondaryContainer = NeuralTealOnContainer,
    tertiary = SageEmerald,
    onTertiary = Color(0xFF042115),
    tertiaryContainer = SageEmeraldContainer,
    onTertiaryContainer = SageEmeraldOnContainer,
    background = SlateBg,
    onBackground = IvoryInk,
    surface = SlateSurface,
    onSurface = IvoryInk,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = IvoryInkMuted,
    surfaceContainerLowest = Color(0xFF090C11),
    surfaceContainerLow = Color(0xFF11161D),
    surfaceContainer = SlateSurface,
    surfaceContainerHigh = SlateSurfaceVariant,
    surfaceContainerHighest = SlateSurfaceHigh,
    outline = SlateOutline,
    outlineVariant = SlateOutlineSubtle,
    error = CoralError,
    onError = Color(0xFF3E0A06),
    errorContainer = CoralErrorContainer,
    onErrorContainer = CoralOnErrorContainer
)

private val LightColorScheme = lightColorScheme(
    primary = BronzePrimary,
    onPrimary = BronzeOnPrimary,
    primaryContainer = BronzeContainer,
    onPrimaryContainer = BronzeOnContainer,
    secondary = SlateTeal,
    onSecondary = SlateTealOn,
    secondaryContainer = SlateTealContainer,
    onSecondaryContainer = SlateTealOnContainer,
    tertiary = Color(0xFF1E7E52),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC5F2DA),
    onTertiaryContainer = Color(0xFF022B18),
    background = ParchmentBg,
    onBackground = ArchivalInk,
    surface = ParchmentSurface,
    onSurface = ArchivalInk,
    surfaceVariant = ParchmentSurfaceVariant,
    onSurfaceVariant = ArchivalInkMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAF7F2),
    surfaceContainer = Color(0xFFF3EFE8),
    surfaceContainerHigh = ParchmentSurfaceVariant,
    surfaceContainerHighest = ParchmentSurfaceHigh,
    outline = ParchmentOutline,
    outlineVariant = Color(0xFFE0D8CA),
    error = LightError,
    onError = Color.White,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer
)

val SecondBrainShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SecondBrainTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = SecondBrainTypography,
        shapes = SecondBrainShapes,
        content = content
    )
}
