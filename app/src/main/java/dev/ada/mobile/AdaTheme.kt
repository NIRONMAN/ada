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
    primary = Color(0xFF9E4218),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF0E9E1),
    onPrimaryContainer = Color(0xFF1F1B18),
    secondary = Color(0xFF6B6159),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE6DD),
    onSecondaryContainer = Color(0xFF241E1A),
    tertiary = Color(0xFF175B38),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDF0E4),
    onTertiaryContainer = Color(0xFF12462B),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFCEAE8),
    onErrorContainer = Color(0xFF5F1410),
    background = Color(0xFFFAF6F2),
    onBackground = Color(0xFF1C1917),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1917),
    surfaceVariant = Color(0xFFF1ECE6),
    onSurfaceVariant = Color(0xFF5C554F),
    surfaceTint = Color(0xFF9E4218),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFEBE5DE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F2EC),
    surfaceContainer = Color(0xFFF1ECE5),
    surfaceContainerHigh = Color(0xFFEAE4DC),
    surfaceContainerHighest = Color(0xFFE3DCD3),
    outline = Color(0xFF7D746D),
    outlineVariant = Color(0xFFDFD7CE),
)

private val AdaDarkColors = darkColorScheme(
    primary = Color(0xFFE58C5A),
    onPrimary = Color(0xFF211209),
    primaryContainer = Color(0xFF292623),
    onPrimaryContainer = Color(0xFFF4EFEA),
    secondary = Color(0xFFB8AEA5),
    onSecondary = Color(0xFF1D1A18),
    secondaryContainer = Color(0xFF2C2926),
    onSecondaryContainer = Color(0xFFF4EFEA),
    tertiary = Color(0xFF8FD1AE),
    onTertiary = Color(0xFF0E3320),
    tertiaryContainer = Color(0xFF183A28),
    onTertiaryContainer = Color(0xFFC5ECD6),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF5C1512),
    errorContainer = Color(0xFF471916),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF111010),
    onBackground = Color(0xFFF4EFEA),
    surface = Color(0xFF1B1A19),
    onSurface = Color(0xFFF4EFEA),
    surfaceVariant = Color(0xFF252321),
    onSurfaceVariant = Color(0xFFB8B0A8),
    surfaceTint = Color(0xFFE58C5A),
    surfaceBright = Color(0xFF2D2B29),
    surfaceDim = Color(0xFF111010),
    surfaceContainerLowest = Color(0xFF0C0B0B),
    surfaceContainerLow = Color(0xFF171615),
    surfaceContainer = Color(0xFF1E1D1C),
    surfaceContainerHigh = Color(0xFF262422),
    surfaceContainerHighest = Color(0xFF2F2C2A),
    outline = Color(0xFF766F68),
    outlineVariant = Color(0xFF312E2B),
)

internal val AdaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
internal fun AdaTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) AdaDarkColors else AdaLightColors,
        typography = AdaTypography,
        shapes = AdaShapes,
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
        SystemBarStyle.light(TRANSPARENT, 0xFF1C1917.toInt())
    }
    enableEdgeToEdge(statusBarStyle = statusBar, navigationBarStyle = navigationBar)
}
