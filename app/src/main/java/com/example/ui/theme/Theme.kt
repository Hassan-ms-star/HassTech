package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = Emerald400,
    onPrimary = Emerald950,
    primaryContainer = Emerald900,
    onPrimaryContainer = Emerald300,
    secondary = Ivory200,
    onSecondary = Obsidian900,
    secondaryContainer = Obsidian750,
    onSecondaryContainer = Ivory50,
    tertiary = Amber400,
    onTertiary = Obsidian950,
    tertiaryContainer = Amber900,
    onTertiaryContainer = Amber100,
    error = Coral400,
    onError = Obsidian950,
    errorContainer = Coral900,
    onErrorContainer = Coral100,
    background = Obsidian950,
    onBackground = Ivory50,
    surface = Obsidian900,
    onSurface = Ivory50,
    surfaceVariant = Obsidian800,
    onSurfaceVariant = Slate400,
    surfaceContainerLowest = Obsidian950,
    surfaceContainerLow = Obsidian850,
    surfaceContainer = Obsidian800,
    surfaceContainerHigh = Obsidian750,
    surfaceContainerHighest = Obsidian700,
    outline = Obsidian600,
    outlineVariant = Obsidian700,
    inverseSurface = Ivory50,
    inverseOnSurface = Obsidian950,
    inversePrimary = Emerald700,
)

private val LightColorScheme = lightColorScheme(
    primary = Emerald700,
    onPrimary = PureWhite,
    primaryContainer = Emerald100,
    onPrimaryContainer = Emerald950,
    secondary = Ink700,
    onSecondary = PureWhite,
    secondaryContainer = Alabaster200,
    onSecondaryContainer = Ink950,
    tertiary = Amber800,
    onTertiary = PureWhite,
    tertiaryContainer = Amber100,
    onTertiaryContainer = Obsidian950,
    error = Coral800,
    onError = PureWhite,
    errorContainer = Coral100,
    onErrorContainer = Coral900,
    background = Alabaster50,
    onBackground = Ink950,
    surface = Alabaster50,
    onSurface = Ink950,
    surfaceVariant = Alabaster200,
    onSurfaceVariant = Ink700,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = PureWhite,
    surfaceContainer = Alabaster100,
    surfaceContainerHigh = Alabaster200,
    surfaceContainerHighest = Alabaster300,
    outline = Ink500,
    outlineVariant = Alabaster300,
    inverseSurface = Obsidian900,
    inverseOnSurface = Ivory50,
    inversePrimary = Emerald400,
)

@Immutable
data class StudioColors(
    val cameraBackdrop: Color = Obsidian950,
    val cameraHudSurface: Color = Color(0xCC0F171A),
    val cameraHudBorder: Color = Color(0x33F3F6F5),
    val cameraHudContent: Color = Ivory50,
    val cameraHudMuted: Color = Slate400,
    val verifiedAccent: Color = Emerald400,
    val cautionAccent: Color = Amber400,
    val dangerAccent: Color = Coral400,
    val scrimDark: Color = Color(0x990A0F12),
)

private val DefaultStudioColors = StudioColors()

val LocalStudioColors = staticCompositionLocalOf { DefaultStudioColors }

val TallyCamShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun TallyCamTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    CompositionLocalProvider(LocalStudioColors provides DefaultStudioColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TallyCamTypography,
            shapes = TallyCamShapes,
            content = content,
        )
    }
}
