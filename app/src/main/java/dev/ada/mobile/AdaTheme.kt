package dev.ada.mobile

import android.graphics.Color.TRANSPARENT
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal enum class AdaAppearance(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

private val AdaLightColors = lightColorScheme(
    primary = Color(0xFF60266E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEEDAF2),
    onPrimaryContainer = Color(0xFF32133B),
    secondary = Color(0xFF844A27),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDFCB),
    onSecondaryContainer = Color(0xFF391A07),
    tertiary = Color(0xFF175B38),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDEF3E6),
    onTertiaryContainer = Color(0xFF175B38),
    background = Color(0xFFFFFAF7),
    onBackground = Color(0xFF2A1928),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF2A1928),
    surfaceVariant = Color(0xFFF5EDF3),
    onSurfaceVariant = Color(0xFF594651),
    surfaceTint = Color(0xFF60266E),
    outline = Color(0xFF86717E),
    outlineVariant = Color(0xFFD9C5D1),
)

private val AdaDarkColors = darkColorScheme(
    primary = Color(0xFFE3B8F0),
    onPrimary = Color(0xFF3E114D),
    primaryContainer = Color(0xFF502459),
    onPrimaryContainer = Color(0xFFF4D9F9),
    secondary = Color(0xFFF4B894),
    onSecondary = Color(0xFF4D260E),
    secondaryContainer = Color(0xFF65391F),
    onSecondaryContainer = Color(0xFFFFDFCB),
    tertiary = Color(0xFFA7DABB),
    onTertiary = Color(0xFF103824),
    tertiaryContainer = Color(0xFF214D37),
    onTertiaryContainer = Color(0xFFBDECCF),
    background = Color(0xFF1D1420),
    onBackground = Color(0xFFF3E8EF),
    surface = Color(0xFF281D2B),
    onSurface = Color(0xFFF3E8EF),
    surfaceVariant = Color(0xFF392C3B),
    onSurfaceVariant = Color(0xFFDBC9D6),
    surfaceTint = Color(0xFFE3B8F0),
    surfaceBright = Color(0xFF423346),
    surfaceDim = Color(0xFF211723),
    surfaceContainerLowest = Color(0xFF160F18),
    surfaceContainerLow = Color(0xFF241A27),
    surfaceContainer = Color(0xFF2C202F),
    surfaceContainerHigh = Color(0xFF352837),
    surfaceContainerHighest = Color(0xFF3D3040),
    outline = Color(0xFFA793A3),
    outlineVariant = Color(0xFF615061),
)

@Composable
internal fun AdaTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) AdaDarkColors else AdaLightColors,
        typography = AdaTypography,
        content = content,
    )
}

internal fun ComponentActivity.applyAdaSystemBars(darkTheme: Boolean) {
    val statusBar = if (darkTheme) {
        SystemBarStyle.dark(TRANSPARENT)
    } else {
        SystemBarStyle.light(TRANSPARENT, TRANSPARENT)
    }
    val navigationBar = if (darkTheme) {
        SystemBarStyle.dark(TRANSPARENT)
    } else {
        SystemBarStyle.light(TRANSPARENT, 0xFF280132.toInt())
    }
    enableEdgeToEdge(statusBarStyle = statusBar, navigationBarStyle = navigationBar)
}
