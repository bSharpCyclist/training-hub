package com.traininghub.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ChartPalette {
    val SeriesBlue = Color(0xFF0284C7)      // Bench / Lifting / Sprint RPM
    val SeriesOrange = Color(0xFFEA580C)    // Squat / Air Bike / Sprint Power
    val SeriesEmerald = Color(0xFF059669)   // Deadlift / Good >= 80 rpm
    val SeriesViolet = Color(0xFF7C3AED)    // Incline bench
    val SeriesRose = Color(0xFFE11D48)      // Heart Rate overlay
    val SeriesGold = Color(0xFFD97706)      // Air Bike >= 85 rpm level-up pace
    val SeriesTeal = Color(0xFF0D9488)      // Warm-up phase accent
    val ReferenceLine = Color(0xFF64748B)
    val SprintShade = Color(0x33F97316)

    val HrZone1 = Color(0xFF64748B)         // Recovery (<60% max HR)
    val HrZone2 = Color(0xFF0284C7)         // Aerobic (60–70%)
    val HrZone3 = Color(0xFF059669)         // Tempo (70–80%)
    val HrZone4 = Color(0xFFEA580C)         // Threshold (80–90%)
    val HrZone5 = Color(0xFFE11D48)         // Peak (>=90%)

    val MainLiftColors = listOf(SeriesBlue, SeriesOrange, SeriesEmerald, SeriesViolet, SeriesRose, SeriesTeal)

    fun hrZoneColor(zone: Int): Color = when (zone) {
        1 -> HrZone1
        2 -> HrZone2
        3 -> HrZone3
        4 -> HrZone4
        else -> HrZone5
    }
}

/**
 * Option B (Subtle Sage Chrome) surface & accent tokens for top header and bottom nav bar.
 */
@Immutable
data class AppChromeColors(
    val headerBackground: Color,
    val headerAccentLine: Color,
    val headerEyebrow: Color,
    val headerTitle: Color,
    val headerSubtitle: Color,
    val headerIcon: Color,
    val navBackground: Color,
    val navBorder: Color,
    val navIndicator: Color,
    val navSelected: Color,
    val navUnselected: Color
)

private val LightChromeColors = AppChromeColors(
    headerBackground = Color(0xFFECFDF5),
    headerAccentLine = Color(0xFF10B981),
    headerEyebrow = Color(0xFF059669),
    headerTitle = Color(0xFF0F172A),
    headerSubtitle = Color(0xFF475569),
    headerIcon = Color(0xFF065F46),
    navBackground = Color(0xFFECFDF5),
    navBorder = Color(0xFFD1FAE5),
    navIndicator = Color(0xFFA7F3D0),
    navSelected = Color(0xFF065F46),
    navUnselected = Color(0xFF52665E)
)

private val DarkChromeColors = AppChromeColors(
    headerBackground = Color(0xFF0B251C),
    headerAccentLine = Color(0xFF10B981),
    headerEyebrow = Color(0xFF34D399),
    headerTitle = Color(0xFFF1F5F9),
    headerSubtitle = Color(0xFF94A3B8),
    headerIcon = Color(0xFF6EE7B7),
    navBackground = Color(0xFF0B251C),
    navBorder = Color(0xFF134E3A),
    navIndicator = Color(0xFF065F46),
    navSelected = Color(0xFFA7F3D0),
    navUnselected = Color(0xFF94A3B8)
)

val LocalAppChromeColors = staticCompositionLocalOf { LightChromeColors }

private val LightColors = lightColorScheme(
    primary = Color(0xFF047857),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFFEA580C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEDD5),
    onSecondaryContainer = Color(0xFF7C2D12),
    tertiary = Color(0xFF0284C7),
    onTertiary = Color.White,
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    // Explicitly override Material 3 surface containers so no default lavender tint appears
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE2E8F0),
    surfaceContainerHighest = Color(0xFFD1FAE5),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF052E16),
    primaryContainer = Color(0xFF064E3B),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFFFB923C),
    onSecondary = Color(0xFF431407),
    secondaryContainer = Color(0xFF7C2D12),
    onSecondaryContainer = Color(0xFFFFEDD5),
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF082F49),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF090E1A),
    surfaceContainerLow = Color(0xFF0F172A),
    surfaceContainer = Color(0xFF111827),
    surfaceContainerHigh = Color(0xFF1E293B),
    surfaceContainerHighest = Color(0xFF064E3B),
    outline = Color(0xFF475569),
    outlineVariant = Color(0xFF334155)
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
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
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun TrainingHubTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val chrome = if (darkTheme) DarkChromeColors else LightChromeColors
    CompositionLocalProvider(LocalAppChromeColors provides chrome) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = AppTypography,
            content = content
        )
    }
}
