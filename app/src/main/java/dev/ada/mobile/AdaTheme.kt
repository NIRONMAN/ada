package dev.ada.mobile

import android.graphics.Color.TRANSPARENT
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal enum class AdaAppearance(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

private val AdaLightColors = lightColorScheme(
    primary = Color(0xFF493B76),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8E0FC),
    onPrimaryContainer = Color(0xFF251B48),
    secondary = Color(0xFF5E586C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE5F2),
    onSecondaryContainer = Color(0xFF312C3B),
    tertiary = Color(0xFF175B38),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDEF3E6),
    onTertiaryContainer = Color(0xFF175B38),
    background = Color(0xFFF8F6FB),
    onBackground = Color(0xFF231F2C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF231F2C),
    surfaceVariant = Color(0xFFF0EBF4),
    onSurfaceVariant = Color(0xFF514A5E),
    surfaceTint = Color(0xFF493B76),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F0F8),
    surfaceContainer = Color(0xFFEFE9F4),
    surfaceContainerHigh = Color(0xFFE9E2F0),
    surfaceContainerHighest = Color(0xFFE3DAEA),
    outline = Color(0xFF776E83),
    outlineVariant = Color(0xFFD9D1E1),
)

private val AdaDarkColors = darkColorScheme(
    primary = Color(0xFFCDBEFF),
    onPrimary = Color(0xFF312556),
    primaryContainer = Color(0xFF433564),
    onPrimaryContainer = Color(0xFFEBE1FF),
    secondary = Color(0xFFE1D4ED),
    onSecondary = Color(0xFF3B3246),
    secondaryContainer = Color(0xFF4D435D),
    onSecondaryContainer = Color(0xFFEDE5F2),
    tertiary = Color(0xFFA7DABB),
    onTertiary = Color(0xFF103824),
    tertiaryContainer = Color(0xFF214D37),
    onTertiaryContainer = Color(0xFFBDECCF),
    background = Color(0xFF1A1720),
    onBackground = Color(0xFFF1EAF6),
    surface = Color(0xFF24202C),
    onSurface = Color(0xFFF1EAF6),
    surfaceVariant = Color(0xFF363040),
    onSurfaceVariant = Color(0xFFCEC2D9),
    surfaceTint = Color(0xFFCDBEFF),
    surfaceBright = Color(0xFF40384A),
    surfaceDim = Color(0xFF201A2A),
    surfaceContainerLowest = Color(0xFF15111C),
    surfaceContainerLow = Color(0xFF211B2A),
    surfaceContainer = Color(0xFF2B2435),
    surfaceContainerHigh = Color(0xFF342B40),
    surfaceContainerHighest = Color(0xFF3D324B),
    outline = Color(0xFFA59AB3),
    outlineVariant = Color(0xFF5C526A),
)

@Composable
internal fun AdaTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) AdaDarkColors else AdaLightColors,
        typography = AdaTypography,
        shapes = Shapes(
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(22.dp),
        ),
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
