package com.devforge.ide.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object DevForgeColors {
    val Background = Color(0xFF111318)
    val SecondaryBackground = Color(0xFF191D24)
    val Panel = Color(0xFF202630)
    val Accent = Color(0xFF4F8CFF)
    val Success = Color(0xFF35C98B)
    val Warning = Color(0xFFF4B942)
    val Error = Color(0xFFF06464)
    val PrimaryText = Color(0xFFF4F6FA)
    val SecondaryText = Color(0xFF9BA5B4)
}

/** Semantic colors Material 3 doesn't have roles for. */
@Immutable
data class StatusColors(val success: Color, val warning: Color)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColors(DevForgeColors.Success, DevForgeColors.Warning)
}

// Accent and status colors are darkened in light mode to keep text contrast accessible.
private val DarkScheme = darkColorScheme(
    primary = DevForgeColors.Accent,
    onPrimary = Color(0xFF07142E),
    primaryContainer = Color(0xFF233A66),
    onPrimaryContainer = Color(0xFFD9E5FF),
    secondary = DevForgeColors.Accent,
    onSecondary = Color(0xFF07142E),
    secondaryContainer = Color(0xFF2B3444),
    onSecondaryContainer = DevForgeColors.PrimaryText,
    tertiary = DevForgeColors.Success,
    error = DevForgeColors.Error,
    onError = Color(0xFF2B0707),
    background = DevForgeColors.Background,
    onBackground = DevForgeColors.PrimaryText,
    surface = DevForgeColors.Background,
    onSurface = DevForgeColors.PrimaryText,
    surfaceVariant = DevForgeColors.Panel,
    onSurfaceVariant = DevForgeColors.SecondaryText,
    surfaceContainerLowest = DevForgeColors.Background,
    surfaceContainerLow = DevForgeColors.SecondaryBackground,
    surfaceContainer = DevForgeColors.SecondaryBackground,
    surfaceContainerHigh = DevForgeColors.Panel,
    surfaceContainerHighest = Color(0xFF29303C),
    outline = Color(0xFF4A5363),
    outlineVariant = Color(0xFF2E3541),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1F5FD1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE6FF),
    onPrimaryContainer = Color(0xFF0B2456),
    secondary = Color(0xFF1F5FD1),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3E9F5),
    onSecondaryContainer = Color(0xFF161A22),
    tertiary = Color(0xFF12744B),
    error = Color(0xFFB3262E),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF161A22),
    surface = Color(0xFFF7F8FA),
    onSurface = Color(0xFF161A22),
    surfaceVariant = Color(0xFFE9ECF1),
    onSurfaceVariant = Color(0xFF4B5565),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F3F7),
    surfaceContainer = Color(0xFFEDEFF4),
    surfaceContainerHigh = Color(0xFFE8EBF1),
    surfaceContainerHighest = Color(0xFFE2E6ED),
    outline = Color(0xFF747D8C),
    outlineVariant = Color(0xFFD3D8E0),
)

private val DevForgeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

val CodeTextStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp)

@Composable
fun DevForgeTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val status = if (darkTheme) {
        StatusColors(DevForgeColors.Success, DevForgeColors.Warning)
    } else {
        StatusColors(success = Color(0xFF12744B), warning = Color(0xFF8A5A00))
    }
    CompositionLocalProvider(LocalStatusColors provides status) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            shapes = DevForgeShapes,
            typography = Typography(),
            content = content,
        )
    }
}
