package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemePreference {
    SYSTEM, LIGHT, DARK
}

private val PrivoraDarkColorScheme = darkColorScheme(
    primary = PrivoraBrightCyan,
    onPrimary = Color(0xFF001933),
    primaryContainer = Color(0xFF0B3B75),
    onPrimaryContainer = Color(0xFFD6EAFF),
    secondary = PrivoraElectricBlue,
    onSecondary = Color.White,
    secondaryContainer = PrivoraNavySurfaceHighest,
    onSecondaryContainer = PrivoraTextLight,
    tertiary = PrivoraVerifiedGreen,
    onTertiary = Color(0xFF002116),
    background = PrivoraNavyBg,
    onBackground = PrivoraTextLight,
    surface = PrivoraNavySurface,
    onSurface = PrivoraTextLight,
    surfaceVariant = PrivoraNavySurfaceHigh,
    onSurfaceVariant = PrivoraTextLightMuted,
    surfaceContainerLow = PrivoraNavySurface,
    surfaceContainer = PrivoraNavySurfaceHigh,
    surfaceContainerHigh = PrivoraNavySurfaceHighest,
    outline = PrivoraNavyOutline,
    outlineVariant = Color(0xFF1D335B),
    error = PrivoraDangerRed,
    onError = Color.White
)

private val PrivoraLightColorScheme = lightColorScheme(
    primary = PrivoraElectricBlue,
    onPrimary = Color.White,
    primaryContainer = PrivoraSkyContainer,
    onPrimaryContainer = PrivoraOnSkyContainer,
    secondary = PrivoraDeepBlue,
    onSecondary = Color.White,
    secondaryContainer = PrivoraLightSurfaceVariant,
    onSecondaryContainer = PrivoraTextDark,
    tertiary = PrivoraVerifiedGreen,
    onTertiary = Color.White,
    background = PrivoraLightBg,
    onBackground = PrivoraTextDark,
    surface = PrivoraLightSurface,
    onSurface = PrivoraTextDark,
    surfaceVariant = PrivoraLightSurfaceVariant,
    onSurfaceVariant = PrivoraTextDarkMuted,
    surfaceContainerLow = Color(0xFFF9FBFF),
    surfaceContainer = PrivoraLightSurface,
    surfaceContainerHigh = PrivoraLightSurfaceVariant,
    outline = PrivoraLightOutline,
    outlineVariant = Color(0xFFDDE7F5),
    error = PrivoraDangerRed,
    onError = Color.White
)

val PrivoraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PrivoraTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val colorScheme = if (darkTheme) PrivoraDarkColorScheme else PrivoraLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PrivoraTypography,
        shapes = PrivoraShapes,
        content = content
    )
}
