package com.fitcast.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val CreamBg = Color(0xFFF7F5F2)
val SurfaceWhite = Color(0xFFFFFFFF)
val SoftStone = Color(0xFFEEEAE3)
val HairlineBorder = Color(0xFFE5DFD6)
val Ink = Color(0xFF181715)
val InkMuted = Color(0xFF6B635B)
val InkSubtle = Color(0xFF948B82)
val Terracotta = Color(0xFFC86D44)
val TerracottaSoft = Color(0xFFF5E6DD)
val SageOk = Color(0xFF4F6F52)
val SageSoft = Color(0xFFE6EFE6)
val AmberWarn = Color(0xFFA66B1F)
val AmberSoft = Color(0xFFFAEFDC)

private val FitCastColorScheme = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    secondary = Terracotta,
    onSecondary = Color.White,
    tertiary = SageOk,
    background = CreamBg,
    onBackground = Ink,
    surface = SurfaceWhite,
    onSurface = Ink,
    surfaceVariant = SoftStone,
    onSurfaceVariant = InkMuted,
    outline = HairlineBorder
)

val FitCastTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 21.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.7.sp
    )
)

val FitCastShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FitCastTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FitCastColorScheme,
        typography = FitCastTypography,
        shapes = FitCastShapes,
        content = content
    )
}
