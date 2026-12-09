package com.convocraft.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = TealPrimary,
    onPrimary = Color.White,
    primaryContainer = TealPrimaryContainer,
    onPrimaryContainer = TealOnPrimaryContainer,
    secondary = GoldAccent,
    onSecondary = Ink,
    secondaryContainer = GoldAccentContainer,
    onSecondaryContainer = Ink,
    tertiary = RoseAccent,
    onTertiary = Color.White,
    tertiaryContainer = RoseContainer,
    onTertiaryContainer = Ink,
    background = Paper,
    onBackground = Ink,
    surface = SurfaceLight,
    onSurface = Ink,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = InkMuted,
    outline = Color(0xFFB8C8C4),
    outlineVariant = Color(0xFFD6E2DE),
    error = ErrorRed,
    onError = Color.White,
    errorContainer = ErrorContainer,
    onErrorContainer = Color(0xFF5C1A1A),
)

private val DarkColors = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = Color(0xFF072A27),
    primaryContainer = TealPrimaryContainerDark,
    onPrimaryContainer = TealOnPrimaryContainerDark,
    secondary = GoldAccent,
    onSecondary = Color(0xFF2A1F10),
    secondaryContainer = Color(0xFF4A3A22),
    onSecondaryContainer = Color(0xFFF7ECD8),
    tertiary = Color(0xFFE8A0AA),
    onTertiary = Color(0xFF3D121A),
    tertiaryContainer = Color(0xFF5A2A33),
    onTertiaryContainer = RoseContainer,
    background = Night,
    onBackground = NightText,
    surface = NightSurface,
    onSurface = NightText,
    surfaceVariant = NightSurfaceVariant,
    onSurfaceVariant = NightMuted,
    outline = Color(0xFF5A6E6C),
    outlineVariant = Color(0xFF3A4C4A),
    error = Color(0xFFF2A6A6),
    onError = Color(0xFF4A1010),
    errorContainer = Color(0xFF5A2020),
    onErrorContainer = Color(0xFFF9DADA),
)

@Composable
fun ConvoCraftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ConvoCraftTypography,
        content = content,
    )
}
