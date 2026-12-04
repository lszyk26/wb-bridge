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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// 不用 Material 的默认调色板：那套紫灰蓝容器色是“模板感”的主要来源。
// 这里用墨绿作唯一强调色，底色是偏暖的纸白，分割线代替卡片阴影。
private val Paper = Color(0xFFFBFAF7)
private val Ink = Color(0xFF14181A)
private val Muted = Color(0xFF5F6866)
private val Line = Color(0xFFE9E5DE)
private val Brand = Color(0xFF0F766E)

private val Light = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEDE9),
    onPrimaryContainer = Color(0xFF073B36),
    secondary = Color(0xFF44524F),
    onSecondary = Color.White,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF1EEE8),
    onSurfaceVariant = Muted,
    outline = Color(0xFFD5D1C9),
    outlineVariant = Line,
    error = Color(0xFFB3261E),
    onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF66D2C2),
    onPrimary = Color(0xFF002B26),
    primaryContainer = Color(0xFF10463F),
    onPrimaryContainer = Color(0xFFB7EBE2),
    secondary = Color(0xFFB4CCC6),
    onSecondary = Color(0xFF1F332F),
    background = Color(0xFF101412),
    onBackground = Color(0xFFE8ECE8),
    surface = Color(0xFF101412),
    onSurface = Color(0xFFE8ECE8),
    surfaceVariant = Color(0xFF1B211E),
    onSurfaceVariant = Color(0xFF9AA6A1),
    outline = Color(0xFF3A443F),
    outlineVariant = Color(0xFF232B27),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

private val WbTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 25.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.4.sp,
    ),
)

private val WbShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(26.dp),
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
