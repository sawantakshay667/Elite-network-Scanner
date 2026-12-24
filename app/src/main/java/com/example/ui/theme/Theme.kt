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
    primary = CyanPrimary,
    onPrimary = NavyVoid,
    primaryContainer = CyanContainer,
    onPrimaryContainer = CyanBright,
    secondary = BlueSecondary,
    onSecondary = Color.White,
    secondaryContainer = BlueContainer,
    onSecondaryContainer = BlueBright,
    tertiary = StatusOnline,
    onTertiary = NavyVoid,
    tertiaryContainer = StatusOnlineBg,
    onTertiaryContainer = StatusOnline,
    background = NavyBackground,
    onBackground = TextPrimaryDark,
    surface = NavySurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = NavySurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = NavyVoid,
    surfaceContainerLow = NavySurface,
    surfaceContainer = NavySurfaceContainer,
    surfaceContainerHigh = NavySurfaceElevated,
    surfaceContainerHighest = NavySurfaceHigh,
    outline = NavyBorder,
    outlineVariant = NavyBorderBright,
    error = StatusOffline,
    onError = Color.White,
    errorContainer = StatusOfflineBg,
    onErrorContainer = StatusOffline,
)

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightPrimary,
    secondary = LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightSecondary,
    tertiary = Color(0xFF047857),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF065F46),
    background = LightBackground,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceContainer,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceElevated,
    surfaceContainerHighest = Color(0xFFCFDCEB),
    outline = LightBorder,
    outlineVariant = Color(0xFFAABED6),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
)

@Immutable
data class SemanticColors(
    val online: Color,
    val onlineBg: Color,
    val warning: Color,
    val warningBg: Color,
    val offline: Color,
    val offlineBg: Color,
    val info: Color,
    val infoBg: Color,
    val accentCyan: Color,
    val accentBlue: Color,
    val isDark: Boolean,
)

private val DarkSemanticColors = SemanticColors(
    online = StatusOnline,
    onlineBg = StatusOnlineBg,
    warning = StatusWarning,
    warningBg = StatusWarningBg,
    offline = StatusOffline,
    offlineBg = StatusOfflineBg,
    info = StatusInfo,
    infoBg = StatusInfoBg,
    accentCyan = CyanPrimary,
    accentBlue = BlueSecondary,
    isDark = true,
)

private val LightSemanticColors = SemanticColors(
    online = Color(0xFF059669),
    onlineBg = Color(0xFFD1FAE5),
    warning = Color(0xFFD97706),
    warningBg = Color(0xFFFEF3C7),
    offline = Color(0xFFDC2626),
    offlineBg = Color(0xFFFEE2E2),
    info = Color(0xFF0284C7),
    infoBg = Color(0xFFE0F2FE),
    accentCyan = LightPrimary,
    accentBlue = LightSecondary,
    isDark = false,
)

val LocalSemanticColors = staticCompositionLocalOf { DarkSemanticColors }

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun EliteScannerTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
