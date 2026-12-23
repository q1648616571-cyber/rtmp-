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
import com.example.data.ThemeMode

private val StudioDarkColorScheme = darkColorScheme(
    primary = SignalTeal,
    onPrimary = Color(0xFF041F20),
    primaryContainer = SignalTealContainer,
    onPrimaryContainer = SignalTealOnContainer,
    secondary = LiveCoral,
    onSecondary = Color.White,
    secondaryContainer = LiveCoralContainer,
    onSecondaryContainer = Color(0xFFFFD8DC),
    tertiary = StatusOnlineGreen,
    onTertiary = Color(0xFF042415),
    background = StudioBgDark,
    onBackground = StudioTextPrimaryDark,
    surface = StudioSurfaceDark,
    onSurface = StudioTextPrimaryDark,
    surfaceVariant = StudioSurfaceHighDark,
    onSurfaceVariant = StudioTextSecondaryDark,
    surfaceContainerLowest = StudioBgDark,
    surfaceContainerLow = StudioSurfaceDark,
    surfaceContainer = StudioSurfaceHighDark,
    surfaceContainerHigh = StudioSurfaceHighestDark,
    surfaceContainerHighest = Color(0xFF2D384D),
    outline = StudioOutlineDark,
    outlineVariant = Color(0xFF202838),
    error = StatusOfflineRed,
    onError = Color(0xFF3A0710),
    errorContainer = StatusOfflineBg,
    onErrorContainer = Color(0xFFFFD8DC)
)

private val StudioLightColorScheme = lightColorScheme(
    primary = SignalTealLightPrimary,
    onPrimary = Color.White,
    primaryContainer = SignalTealLightContainer,
    onPrimaryContainer = SignalTealLightOnContainer,
    secondary = Color(0xFFD93849),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE4E7),
    onSecondaryContainer = Color(0xFF5C0B15),
    tertiary = Color(0xFF0D8B52),
    onTertiary = Color.White,
    background = StudioBgLight,
    onBackground = StudioTextPrimaryLight,
    surface = StudioSurfaceLight,
    onSurface = StudioTextPrimaryLight,
    surfaceVariant = StudioSurfaceHighLight,
    onSurfaceVariant = StudioTextSecondaryLight,
    surfaceContainerLowest = StudioSurfaceLight,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = StudioSurfaceHighLight,
    surfaceContainerHigh = StudioSurfaceHighestLight,
    surfaceContainerHighest = Color(0xFFD5DFEB),
    outline = StudioOutlineLight,
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LiveStreamCatcherTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
