package dev.ada.mobile

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val AdaSerif = FontFamily(Font(R.font.liberation_serif_regular))
private val AdaSans = FontFamily.SansSerif

private val defaults = Typography()

internal val AdaTypography = Typography(
    displayLarge = defaults.displayLarge.copy(fontFamily = AdaSerif),
    displayMedium = defaults.displayMedium.copy(fontFamily = AdaSerif),
    displaySmall = TextStyle(
        fontFamily = AdaSerif,
        fontSize = 42.sp,
        lineHeight = 48.sp,
        letterSpacing = (-1.5).sp,
    ),
    headlineLarge = defaults.headlineLarge.copy(fontFamily = AdaSerif),
    headlineMedium = defaults.headlineMedium.copy(fontFamily = AdaSerif),
    headlineSmall = TextStyle(fontFamily = AdaSerif, fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = AdaSans, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 28.sp),
    titleMedium = defaults.titleMedium.copy(fontFamily = AdaSans, fontWeight = FontWeight.Medium),
    titleSmall = defaults.titleSmall.copy(fontFamily = AdaSans, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontFamily = AdaSans, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = AdaSans, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = defaults.bodySmall.copy(fontFamily = AdaSans),
    labelLarge = TextStyle(fontFamily = AdaSans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = defaults.labelMedium.copy(fontFamily = AdaSans),
    labelSmall = defaults.labelSmall.copy(fontFamily = AdaSans),
)
