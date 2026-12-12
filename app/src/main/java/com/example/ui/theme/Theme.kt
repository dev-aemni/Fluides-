package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val FluidesDarkColorScheme = darkColorScheme(
    primary = CyanElectric,
    onPrimary = Color(0xFF04252E),
    primaryContainer = CyanContainer,
    onPrimaryContainer = OnCyanContainer,
    secondary = AmberRocket,
    onSecondary = Color(0xFF2B1700),
    secondaryContainer = AmberContainer,
    onSecondaryContainer = OnAmberContainer,
    tertiary = MoltenCoral,
    onTertiary = Color(0xFF3B0610),
    tertiaryContainer = MoltenContainer,
    onTertiaryContainer = OnMoltenContainer,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1D2433),
    error = MoltenRed,
    onError = Color.White,
    errorContainer = MoltenContainer,
    onErrorContainer = OnMoltenContainer
)

private val FluidesWelcomeDarkColorScheme = darkColorScheme(
    primary = WelcomeOrangePrimary,
    onPrimary = Color(0xFF140700),
    primaryContainer = WelcomeOrangeContainer,
    onPrimaryContainer = OnWelcomeOrangeContainer,
    secondary = WelcomeAmberAccent,
    onSecondary = Color(0xFF1E1100),
    secondaryContainer = WelcomeAmberFill,
    onSecondaryContainer = WelcomeAmberText,
    tertiary = WelcomeOrangeLight,
    onTertiary = Color(0xFF1E0B00),
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1D212D),
    error = MoltenRed,
    onError = Color.White,
    errorContainer = MoltenContainer,
    onErrorContainer = OnMoltenContainer
)

private val FluidesLightColorScheme = lightColorScheme(
    primary = LabCyanPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFFAFE),
    onPrimaryContainer = Color(0xFF083344),
    secondary = LabAmberSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF451A03),
    tertiary = LabCoralError,
    onTertiary = Color.White,
    background = LabLightBg,
    onBackground = Color(0xFF0F172A),
    surface = LabLightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = LabLightSurfaceHigh,
    onSurfaceVariant = Color(0xFF475569),
    outline = LabLightBorder,
    error = LabCoralError,
    onError = Color.White
)

private val FluidesShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun FluidesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> FluidesDarkColorScheme
        else -> FluidesLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FluidesTypography,
        shapes = FluidesShapes,
        content = content
    )
}

@Composable
fun FluidesWelcomeTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FluidesWelcomeDarkColorScheme,
        typography = FluidesTypography,
        shapes = FluidesShapes,
        content = content
    )
}
