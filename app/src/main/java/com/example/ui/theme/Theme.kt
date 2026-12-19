package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Terracotta,
    onPrimary = Color.White,
    primaryContainer = TerracottaSoftBg,
    onPrimaryContainer = TerracottaOnSoft,
    secondary = SageGreen,
    onSecondary = Color.White,
    secondaryContainer = SageTint,
    onSecondaryContainer = SageDark,
    tertiary = OchreGold,
    onTertiary = HeadingInk,
    background = ParchmentBg,
    onBackground = EspressoInk,
    surface = CardWhite,
    onSurface = EspressoInk,
    surfaceVariant = SidebarSurface,
    onSurfaceVariant = SecondaryInk,
    surfaceContainerLowest = CardWhite,
    surfaceContainerLow = ParchmentBg,
    surfaceContainer = SidebarSurface,
    surfaceContainerHigh = HeroBeige,
    surfaceContainerHighest = BulkBarBg,
    outline = BorderWarm,
    outlineVariant = BorderLight,
    error = DangerRed,
    onError = Color.White,
    errorContainer = WarningBg,
    onErrorContainer = DangerRed
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFE0836E),
    onPrimary = Color(0xFF2B120C),
    primaryContainer = Color(0xFF5D2A1F),
    onPrimaryContainer = TerracottaSoftBg,
    secondary = Color(0xFF98B49F),
    onSecondary = Color(0xFF192B1E),
    secondaryContainer = Color(0xFF2B3F31),
    onSecondaryContainer = SageTint,
    tertiary = SunGold,
    onTertiary = HeadingInk,
    background = DarkSurface,
    onBackground = DarkOnSurface,
    surface = DarkCard,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkMuted,
    outline = DarkOutline,
    outlineVariant = Color(0xFF352E27),
    error = Color(0xFFE68373),
    onError = Color(0xFF3B120B)
)

val ColorNestShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun ColorNestTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = ColorNestTypography,
        shapes = ColorNestShapes,
        content = content
    )
}
