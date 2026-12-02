package com.edgemesh.app.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object EdgeMeshColors {
    val ObsidianBg = Color(0xFF090B0F)
    val GraphiteSurface = Color(0xFF11151C)
    val GraphiteElevated = Color(0xFF171C26)
    val HairlineBorder = Color(0xFF222938)
    val HudGlassSurface = Color(0xCC0D1117)

    val ElectricEmerald = Color(0xFF10B981)
    val PrecisionAmber = Color(0xFFF59E0B)
    val SignalCrimson = Color(0xFFEF4444)
    val CoolCyan = Color(0xFF38BDF8)

    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFF9CA3AF)
    val TextMuted = Color(0xFF6B7280)
}

private val EdgeMeshDarkColorScheme = darkColorScheme(
    primary = EdgeMeshColors.ElectricEmerald,
    onPrimary = Color(0xFF042218),
    primaryContainer = Color(0xFF0A2E23),
    onPrimaryContainer = EdgeMeshColors.ElectricEmerald,
    secondary = EdgeMeshColors.CoolCyan,
    onSecondary = Color(0xFF06202C),
    secondaryContainer = Color(0xFF0E2938),
    onSecondaryContainer = EdgeMeshColors.CoolCyan,
    tertiary = EdgeMeshColors.PrecisionAmber,
    onTertiary = Color(0xFF2B1B02),
    tertiaryContainer = Color(0xFF2E2208),
    onTertiaryContainer = EdgeMeshColors.PrecisionAmber,
    error = EdgeMeshColors.SignalCrimson,
    onError = Color(0xFF2C0707),
    errorContainer = Color(0xFF331114),
    onErrorContainer = EdgeMeshColors.SignalCrimson,
    background = EdgeMeshColors.ObsidianBg,
    onBackground = EdgeMeshColors.TextPrimary,
    surface = EdgeMeshColors.GraphiteSurface,
    onSurface = EdgeMeshColors.TextPrimary,
    surfaceVariant = EdgeMeshColors.GraphiteElevated,
    onSurfaceVariant = EdgeMeshColors.TextSecondary,
    outline = EdgeMeshColors.HairlineBorder,
    outlineVariant = EdgeMeshColors.HairlineBorder,
)

object EdgeMeshMonoStyles {
    val LargeMetric = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.3).sp,
    )

    val HudReadout = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
    )

    val HashOrKey = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
    )
}

private val EdgeMeshTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.5.sp,
    ),
)

@Composable
fun EdgeMeshTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = EdgeMeshDarkColorScheme,
        typography = EdgeMeshTypography,
        content = content,
    )
}
