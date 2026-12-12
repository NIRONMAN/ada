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
    primary = Color(0xFF3452AF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF162D6D),
    secondary = Color(0xFF535D77),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6EAFA),
    onSecondaryContainer = Color(0xFF253352),
    tertiary = Color(0xFF874621),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE4CC),
    onTertiaryContainer = Color(0xFF683617),
    background = Color(0xFFF7F8FC),
    onBackground = Color(0xFF172139),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF172139),
    surfaceVariant = Color(0xFFE9ECF6),
    onSurfaceVariant = Color(0xFF515D75),
    surfaceTint = Color(0xFF3452AF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F3FA),
    surfaceContainer = Color(0xFFEBEFF8),
    surfaceContainerHigh = Color(0xFFE3E8F4),
    surfaceContainerHighest = Color(0xFFDCE2F1),
    outline = Color(0xFF707A91),
    outlineVariant = Color(0xFFD9DFED),
)

private val AdaDarkColors = darkColorScheme(
    primary = Color(0xFFAEC3FF),
    onPrimary = Color(0xFF102758),
    primaryContainer = Color(0xFF2B4384),
    onPrimaryContainer = Color(0xFFDFE7FF),
    secondary = Color(0xFFBFCBE9),
    onSecondary = Color(0xFF21314E),
    secondaryContainer = Color(0xFF344361),
    onSecondaryContainer = Color(0xFFDEE7FF),
    tertiary = Color(0xFFFFBC89),
    onTertiary = Color(0xFF482308),
    tertiaryContainer = Color(0xFF63391B),
    onTertiaryContainer = Color(0xFFFFE4CA),
    background = Color(0xFF101524),
    onBackground = Color(0xFFEEF1FF),
    surface = Color(0xFF1B2235),
    onSurface = Color(0xFFEEF1FF),
    surfaceVariant = Color(0xFF283249),
    onSurfaceVariant = Color(0xFFC0C9DE),
    surfaceTint = Color(0xFFAEC3FF),
    surfaceBright = Color(0xFF364058),
    surfaceDim = Color(0xFF0F1421),
    surfaceContainerLowest = Color(0xFF0A101D),
    surfaceContainerLow = Color(0xFF181E30),
    surfaceContainer = Color(0xFF202B41),
    surfaceContainerHigh = Color(0xFF2B354D),
    surfaceContainerHighest = Color(0xFF354059),
    outline = Color(0xFF9AA8C4),
    outlineVariant = Color(0xFF3B4761),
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
        SystemBarStyle.light(TRANSPARENT, 0xFF1B3062.toInt())
    }
    enableEdgeToEdge(statusBarStyle = statusBar, navigationBarStyle = navigationBar)
}
