package com.venomcoeg.dsignal.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Dark cyber-tech palette. */
val BackgroundDark = Color(0xFF0D1117)
val CardDark = Color(0xFF161B22)
val CardAltDark = Color(0xFF10151C)
val AccentCardDark = Color(0xFF111B24)
val BorderDark = Color(0xFF30363D)
val AccentCyan = Color(0xFF00E5FF)
val SignalGreen = Color(0xFF00E676)
val WarnAmber = Color(0xFFFFC400)
val WarnOrange = Color(0xFFFF9100)
val BadRed = Color(0xFFFF5252)
val TextPrimary = Color(0xFFE6EDF3)
val TextSecondary = Color(0xFF8B949E)
val TrackDark = Color(0xFF21262D)
val OnAccentDark = Color(0xFF00131A)
val WifiBlue = Color(0xFF2196F3)
val PciAmber = Color(0xFFFFD54F)
val EnbBlue = Color(0xFF64B5F6)
val TacCyan = Color(0xFF80DEEA)

private val dSignalColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = OnAccentDark,
    secondary = SignalGreen,
    onSecondary = OnAccentDark,
    tertiary = WarnAmber,
    background = BackgroundDark,
    onBackground = TextPrimary,
    surface = CardDark,
    onSurface = TextPrimary,
    surfaceVariant = CardDark,
    onSurfaceVariant = TextSecondary,
    outline = BorderDark,
    outlineVariant = BorderDark,
    error = BadRed,
    onError = Color(0xFF2B0000),
)

private val dSignalTypography = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

private val dSignalShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun dSignalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = dSignalColorScheme,
        typography = dSignalTypography,
        shapes = dSignalShapes,
        content = content,
    )
}
