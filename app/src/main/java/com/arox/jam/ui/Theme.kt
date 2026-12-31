package com.arox.jam.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.arox.jam.R

/** BluFox "ice" tokens from the dashboard (apps/dashboard/src/index.css, [data-theme='ice']). */
object Ice {
    val bgPage = Color(0xFF070910)
    val bgSurface = Color(0xFF0C1220)
    val bgRaised = Color(0xFF121A2B)
    val bgOverlay = Color(0xFF182236)
    val border = Color(0x1FA0C4E1)        // rgba(160,196,225,.12)
    val borderStrong = Color(0x3DA0C4E1)  // rgba(160,196,225,.24)
    val textPrimary = Color(0xFFE8F0F8)
    val textSecondary = Color(0xFFA9BAD0)
    val textMuted = Color(0xFF7F92AA)
    val interactive = Color(0xFF5A90BD)
    val interactiveSoft = Color(0x245A90BD) // .14
    val accentText = Color(0xFFA0C4E1)
    val onInteractive = Color(0xFF06101C)
    val success = Color(0xFF6CC79A)
    val warning = Color(0xFFD9B25C)
    val danger = Color(0xFFE07A7A)
    val dangerSoft = Color(0x1FE07A7A)
    val blue600 = Color(0xFF457AA6)
    val blue700 = Color(0xFF2F5F88)
    /** The fox stripe: marks live/active things, nowhere else. */
    val stripe = Brush.horizontalGradient(listOf(blue700, blue600, interactive))
    val qrTile = Color(0xFFE8F0F8)
    val qrInk = Color(0xFF0A0F1C)
}

private val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
)
private val SpaceGrotesk = FontFamily(
    Font(R.font.spacegrotesk_semibold, FontWeight.SemiBold),
    Font(R.font.spacegrotesk_bold, FontWeight.Bold),
)

private fun display(size: Int, line: Int, weight: FontWeight = FontWeight.Bold) = TextStyle(
    fontFamily = SpaceGrotesk, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.02).em,
)
private fun body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Figtree, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp,
)

private val JamTypography = Typography(
    displaySmall = display(34, 40),
    headlineMedium = display(28, 34),
    headlineSmall = display(24, 30),
    titleLarge = display(22, 28),
    titleMedium = display(17, 22, FontWeight.SemiBold),
    titleSmall = body(15, 20, FontWeight.SemiBold),
    bodyLarge = body(16, 24),
    bodyMedium = body(14, 20),
    bodySmall = body(12, 16),
    labelLarge = body(15, 20, FontWeight.SemiBold),
    labelMedium = body(13, 18, FontWeight.Medium),
    labelSmall = body(11, 16, FontWeight.Medium),
)

private val JamColors = darkColorScheme(
    primary = Ice.interactive,
    onPrimary = Ice.onInteractive,
    primaryContainer = Color(0xFF16273B),
    onPrimaryContainer = Ice.accentText,
    secondary = Ice.accentText,
    onSecondary = Ice.onInteractive,
    secondaryContainer = Color(0xFF1A2A40),
    onSecondaryContainer = Ice.accentText,
    tertiary = Ice.success,
    onTertiary = Ice.onInteractive,
    background = Ice.bgPage,
    onBackground = Ice.textPrimary,
    surface = Ice.bgPage,
    onSurface = Ice.textPrimary,
    surfaceVariant = Ice.bgRaised,
    onSurfaceVariant = Ice.textSecondary,
    surfaceContainerLowest = Ice.bgPage,
    surfaceContainerLow = Ice.bgSurface,
    surfaceContainer = Color(0xFF0F1626),
    surfaceContainerHigh = Ice.bgRaised,
    surfaceContainerHighest = Ice.bgOverlay,
    inverseSurface = Ice.textPrimary,
    inverseOnSurface = Ice.bgPage,
    outline = Ice.textMuted,
    outlineVariant = Color(0xFF1F2A3C),
    error = Ice.danger,
    onError = Ice.onInteractive,
    errorContainer = Color(0xFF2A1518),
    onErrorContainer = Ice.danger,
    scrim = Color(0xB304060D),
)

private val JamShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun JamTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = JamColors, typography = JamTypography, shapes = JamShapes, content = content)
}
