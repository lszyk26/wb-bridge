package com.wbbridge.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// 纸、墨、朱：只有这三个颜色。强调色只给“当前账号”和主操作，其余全部是墨与纸。
private val Paper = Color(0xFFF4F1EA)
private val Ink = Color(0xFF12100E)
private val Vermilion = Color(0xFFD8402A)

private val Light = lightColorScheme(
    primary = Vermilion,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF7DED8),
    onPrimaryContainer = Color(0xFF4A130B),
    secondary = Ink,
    onSecondary = Paper,
    background = Paper,
    onBackground = Ink,
    surface = Color(0xFFFBF9F4),
    onSurface = Ink,
    surfaceVariant = Color(0xFFEDE8DE),
    onSurfaceVariant = Color(0xFF6B645C),
    outline = Color(0xFFB9B1A4),
    outlineVariant = Color(0xFFD9D3C7),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF6B52),
    onPrimary = Color(0xFF3B0A02),
    primaryContainer = Color(0xFF5A160B),
    onPrimaryContainer = Color(0xFFFFDAD3),
    secondary = Color(0xFFF2EEE6),
    onSecondary = Color(0xFF1A1714),
    background = Color(0xFF12100E),
    onBackground = Color(0xFFF2EEE6),
    surface = Color(0xFF181512),
    onSurface = Color(0xFFF2EEE6),
    surfaceVariant = Color(0xFF24201B),
    onSurfaceVariant = Color(0xFFA79F94),
    outline = Color(0xFF6E665C),
    outlineVariant = Color(0xFF2C2721),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

private val WbTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-1.1).sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 23.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.6).sp,
    ),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, letterSpacing = 0.1.sp),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.5.sp,
    ),
)

// 直角一点，容器就不像模板卡片。
private val WbShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun WbTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = WbTypography,
        shapes = WbShapes,
        content = content,
    )
}
