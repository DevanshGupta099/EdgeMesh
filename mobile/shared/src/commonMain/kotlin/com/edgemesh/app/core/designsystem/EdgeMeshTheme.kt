package com.edgemesh.app.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import edgemesh.shared.generated.resources.Res
import edgemesh.shared.generated.resources.jetbrains_mono_medium
import edgemesh.shared.generated.resources.jetbrains_mono_regular
import edgemesh.shared.generated.resources.jetbrains_mono_semibold
import edgemesh.shared.generated.resources.plus_jakarta_sans_bold
import edgemesh.shared.generated.resources.plus_jakarta_sans_medium
import edgemesh.shared.generated.resources.plus_jakarta_sans_regular
import edgemesh.shared.generated.resources.plus_jakarta_sans_semibold
import org.jetbrains.compose.resources.Font

object EdgeMeshColors {
    // Linear / Apple Pro Studio Monochrome Titanium Palette
    val PureCanvas = Color(0xFF050506)
    val RecessedSurface = Color(0xFF0C0C0E)
    val NavBarSurface = Color(0xFF0A0A0C)
    val NavBarHairline = Color(0xFF1F1F23)
    val SegmentedTrack = Color(0xFF0E0E10)
    val SegmentedActivePill = Color(0xFF232328)
    val CardSurface = Color(0xFF131316)
    val ElevatedControl = Color(0xFF1E1E22)
    val SecondaryButtonBg = Color(0xFF161619)
    val InnerDivider = Color(0xFF222226)
    val HairlineStroke = Color(0xFF242429)

    val FrostedHud = Color(0xB309090B)
    val FrostedHudBorder = Color(0xFF2A2A2E)

    val StudioWhite = Color(0xFFF5F5F7)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFF9A9AA3)
    val TextMuted = Color(0xFF5C5C66)

    // Semantic Status Colors (restricted strictly to 6.dp dots, bounding-box accents, or critical alerts)
    val StatusHealthy = Color(0xFF22C55E)
    val StatusAmber = Color(0xFFF59E0B)
    val StatusCritical = Color(0xFFEF4444)

    // Compatibility aliases mapped cleanly to Monochrome Titanium tokens
    val ObsidianBg = PureCanvas
    val GraphiteSurface = CardSurface
    val GraphiteElevated = ElevatedControl
    val HairlineBorder = HairlineStroke
    val HudGlassSurface = FrostedHud
    val ElectricEmerald = StudioWhite
    val CoolCyan = TextSecondary
    val PrecisionAmber = StatusAmber
    val SignalCrimson = StatusCritical
}

private val LocalPlusJakartaFontFamily = staticCompositionLocalOf<FontFamily> { FontFamily.SansSerif }
private val LocalJetBrainsMonoFontFamily = staticCompositionLocalOf<FontFamily> { FontFamily.Monospace }

@Composable
fun rememberPlusJakartaSansFontFamily(): FontFamily {
    val regular = Font(Res.font.plus_jakarta_sans_regular, FontWeight.Normal)
    val medium = Font(Res.font.plus_jakarta_sans_medium, FontWeight.Medium)
    val semiBold = Font(Res.font.plus_jakarta_sans_semibold, FontWeight.SemiBold)
    val bold = Font(Res.font.plus_jakarta_sans_bold, FontWeight.Bold)
    return remember(regular, medium, semiBold, bold) {
        FontFamily(regular, medium, semiBold, bold)
    }
}

@Composable
fun rememberJetBrainsMonoFontFamily(): FontFamily {
    val regular = Font(Res.font.jetbrains_mono_regular, FontWeight.Normal)
    val medium = Font(Res.font.jetbrains_mono_medium, FontWeight.Medium)
    val semiBold = Font(Res.font.jetbrains_mono_semibold, FontWeight.SemiBold)
    return remember(regular, medium, semiBold) {
        FontFamily(regular, medium, semiBold)
    }
}

private val EdgeMeshDarkColorScheme = darkColorScheme(
    primary = EdgeMeshColors.StudioWhite,
    onPrimary = EdgeMeshColors.PureCanvas,
    primaryContainer = EdgeMeshColors.ElevatedControl,
    onPrimaryContainer = EdgeMeshColors.StudioWhite,
    secondary = EdgeMeshColors.TextSecondary,
    onSecondary = EdgeMeshColors.PureCanvas,
    secondaryContainer = EdgeMeshColors.ElevatedControl,
    onSecondaryContainer = EdgeMeshColors.TextPrimary,
    tertiary = EdgeMeshColors.StatusAmber,
    onTertiary = EdgeMeshColors.PureCanvas,
    tertiaryContainer = EdgeMeshColors.ElevatedControl,
    onTertiaryContainer = EdgeMeshColors.StatusAmber,
    error = EdgeMeshColors.StatusCritical,
    onError = EdgeMeshColors.StudioWhite,
    errorContainer = EdgeMeshColors.CardSurface,
    onErrorContainer = EdgeMeshColors.StatusCritical,
    background = EdgeMeshColors.PureCanvas,
    onBackground = EdgeMeshColors.TextPrimary,
    surface = EdgeMeshColors.CardSurface,
    onSurface = EdgeMeshColors.TextPrimary,
    surfaceVariant = EdgeMeshColors.ElevatedControl,
    onSurfaceVariant = EdgeMeshColors.TextSecondary,
    outline = EdgeMeshColors.HairlineStroke,
    outlineVariant = EdgeMeshColors.InnerDivider,
)

object EdgeMeshMonoStyles {
    val LargeMetric: TextStyle
        @Composable get() = TextStyle(
            fontFamily = LocalJetBrainsMonoFontFamily.current,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 26.sp,
            letterSpacing = (-0.5).sp,
        )

    val MediumMetric: TextStyle
        @Composable get() = TextStyle(
            fontFamily = LocalJetBrainsMonoFontFamily.current,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            letterSpacing = (-0.3).sp,
        )

    val HudReadout: TextStyle
        @Composable get() = TextStyle(
            fontFamily = LocalJetBrainsMonoFontFamily.current,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.sp,
        )

    val HashOrKey: TextStyle
        @Composable get() = TextStyle(
            fontFamily = LocalJetBrainsMonoFontFamily.current,
            fontWeight = FontWeight.Normal,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.sp,
        )

    val MicroMono: TextStyle
        @Composable get() = TextStyle(
            fontFamily = LocalJetBrainsMonoFontFamily.current,
            fontWeight = FontWeight.Normal,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            letterSpacing = 0.sp,
        )
}

@Composable
fun EdgeMeshTypography(
    sansFamily: FontFamily = rememberPlusJakartaSansFontFamily(),
): Typography = remember(sansFamily) {
    Typography(
        displaySmall = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.6).sp,
        ),
        headlineMedium = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            letterSpacing = (-0.5).sp,
        ),
        headlineSmall = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = (-0.3).sp,
        ),
        titleLarge = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            letterSpacing = (-0.2).sp,
        ),
        titleMedium = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            letterSpacing = (-0.1).sp,
        ),
        titleSmall = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            letterSpacing = 0.sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        ),
        bodySmall = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        ),
        labelLarge = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            letterSpacing = 0.sp,
        ),
        labelMedium = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.sp,
        ),
        labelSmall = TextStyle(
            fontFamily = sansFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.1.sp,
        ),
    )
}

@Composable
fun EdgeMeshTheme(
    content: @Composable () -> Unit,
) {
    val sansFamily = rememberPlusJakartaSansFontFamily()
    val monoFamily = rememberJetBrainsMonoFontFamily()
    val typography = EdgeMeshTypography(sansFamily = sansFamily)

    CompositionLocalProvider(
        LocalPlusJakartaFontFamily provides sansFamily,
        LocalJetBrainsMonoFontFamily provides monoFamily,
    ) {
        MaterialTheme(
            colorScheme = EdgeMeshDarkColorScheme,
            typography = typography,
            content = content,
        )
    }
}
