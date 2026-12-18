package com.colornest.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = CoralClayDark,
    onPrimary = CharcoalInk,
    primaryContainer = TerracottaWashDark,
    onPrimaryContainer = PaleBlushDark,
    secondary = MutedSageDark,
    onSecondary = CharcoalInk,
    secondaryContainer = ForestWashDark,
    onSecondaryContainer = PaleSageDark,
    tertiary = SoftOchreDark,
    onTertiary = CharcoalInk,
    tertiaryContainer = AmberWashDark,
    onTertiaryContainer = PaleCreamDark,
    background = InkNight,
    onBackground = WarmParchmentText,
    surface = CharcoalRag,
    onSurface = WarmParchmentText,
    surfaceVariant = WarmSlateDark,
    onSurfaceVariant = MutedAshText,
    outline = MutedAshText,
    outlineVariant = SubtleInkBorder
)

private val LightColorScheme = lightColorScheme(
    primary = TerracottaPrimary,
    onPrimary = Color.White,
    primaryContainer = BlushContainer,
    onPrimaryContainer = DeepTerracotta,
    secondary = SageSecondary,
    onSecondary = Color.White,
    secondaryContainer = EucalyptusContainer,
    onSecondaryContainer = DeepForest,
    tertiary = OchreTertiary,
    onTertiary = Color.White,
    tertiaryContainer = ButtercreamContainer,
    onTertiaryContainer = DeepOchre,
    background = IvoryPaper,
    onBackground = CharcoalInk,
    surface = SketchpadCream,
    onSurface = CharcoalInk,
    surfaceVariant = SoftLinen,
    onSurfaceVariant = WarmGraphite,
    outline = WarmGraphite,
    outlineVariant = HairlineSketch
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
