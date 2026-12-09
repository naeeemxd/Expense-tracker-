package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val FolioLightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = OnEmeraldPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = OnEmeraldContainer,
    secondary = AmberSecondary,
    onSecondary = OnAmberSecondary,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = OnAmberContainer,
    tertiary = TerracottaTertiary,
    onTertiary = OnTerracottaTertiary,
    tertiaryContainer = TerracottaContainer,
    onTertiaryContainer = OnTerracottaContainer,
    background = AlabasterBackground,
    onBackground = InkOnBackground,
    surface = CreamSurface,
    onSurface = InkOnBackground,
    surfaceVariant = WarmSandContainer,
    onSurfaceVariant = MutedSageText,
    surfaceContainerLowest = CardSurfaceLight,
    surfaceContainerLow = CreamSurface,
    surfaceContainer = WarmSandContainer,
    surfaceContainerHigh = SoftStoneContainer,
    surfaceContainerHighest = SoftStoneContainer,
    outline = WarmBorderLight,
    outlineVariant = WarmBorderLight.copy(alpha = 0.6f),
    error = TerracottaTertiary,
    onError = OnTerracottaTertiary,
    errorContainer = TerracottaContainer,
    onErrorContainer = OnTerracottaContainer
)

private val FolioDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = OnEmeraldPrimaryDark,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = OnEmeraldContainerDark,
    secondary = AmberSecondaryDark,
    onSecondary = OnAmberSecondaryDark,
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = OnAmberContainerDark,
    tertiary = TerracottaTertiaryDark,
    onTertiary = OnTerracottaTertiaryDark,
    tertiaryContainer = TerracottaContainerDark,
    onTertiaryContainer = OnTerracottaContainerDark,
    background = ObsidianBackground,
    onBackground = IvoryOnBackground,
    surface = ObsidianSurface,
    onSurface = IvoryOnBackground,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = MutedSageTextDark,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianCardHigh,
    surfaceContainerHighest = ObsidianCardHigh,
    outline = SubtleBorderDark,
    outlineVariant = SubtleBorderDark.copy(alpha = 0.6f),
    error = TerracottaTertiaryDark,
    onError = OnTerracottaTertiaryDark,
    errorContainer = TerracottaContainerDark,
    onErrorContainer = OnTerracottaContainerDark
)

val FolioShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FolioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) FolioDarkColorScheme else FolioLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FolioTypography,
        shapes = FolioShapes,
        content = content
    )
}
