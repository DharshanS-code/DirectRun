package dev.directrun.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFeatureSettings
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.directrun.R

/**
 * Dusk: money software at the calm end of the day. Slate paper, smoked glass
 * with a lit top edge, bone wells, one periwinkle signal and one apricot.
 *
 * All colours are declared here and nowhere else. Components read the palette
 * through MaterialTheme or through [Dusk].
 */
object Dusk {
    val Paper = Color(0xFF0E1017)
    val Paper2 = Color(0xFF151820)
    val Paper3 = Color(0xFF1E212A)
    val Ink = Color(0xFFF4F1ED)
    val Ink2 = Color(0xFFCACED4)
    val Muted = Color(0xFF999FA9)
    val Rule = Color(0xFF2A2E36)
    val Shade = Color(0xFF020309)
    val Accent = Color(0xFFA0B0F4)
    val AccentInk = Color(0xFF0F1223)
    val AccentHi = Color(0xFFB9C7FF)
    val AccentDeep = Color(0xFF3E4999)
    val AccentSoft = Color(0xFFD9E0FB)
    val Focus = Color(0xFFA9B9FF)
    val Apricot = Color(0xFFF4BA87)
    val DuskRose = Color(0xFFC882C2)
    val Well = Color(0xFFF3EFEA)
    val Well2 = Color(0xFFE9E4DD)
    val WellInk = Color(0xFF151820)
    val WellMuted = Color(0xFF565B64)
    val WellRule = Color(0xFFD9D5CF)
    val Glass = Color(0x94171A23)
    val GlassEdge = Color(0x17FFFFFF)
    val GlassLit = Color(0x26FFFFFF)
    val GlassRule = Color(0x12FFFFFF)
}

private val DuskDisplay = FontFamily(
    Font(R.font.wix_display_medium, FontWeight.Medium),
    Font(R.font.wix_display_medium, FontWeight.Normal),
)

private val DuskText = FontFamily(
    Font(R.font.wix_text_regular, FontWeight.Normal),
    Font(R.font.wix_text_medium, FontWeight.Medium),
)

/** Figures that sit in columns align on the decimal, never on the glyph. */
val TabularFigures = FontFeatureSettings("tnum")

val DuskTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = DuskDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 44.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.97).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = DuskDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 38.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.97).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = DuskDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 32.sp,
        lineHeight = 35.sp,
        letterSpacing = (-0.64).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = DuskDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.54).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = DuskDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.42).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = DuskDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 23.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.32).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = DuskDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.20).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = DuskDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.10).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = DuskText,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = DuskText,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 26.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = DuskText,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = DuskText,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = DuskText,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = DuskText,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = DuskText,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)

val DuskShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
)

private val DuskScheme = darkColorScheme(
    primary = Dusk.Accent,
    onPrimary = Dusk.AccentInk,
    primaryContainer = Color(0xFF272E5B),
    onPrimaryContainer = Color(0xFFDEE4F9),
    inversePrimary = Dusk.AccentDeep,
    secondary = Dusk.Apricot,
    onSecondary = Dusk.AccentInk,
    secondaryContainer = Color(0xFF402811),
    onSecondaryContainer = Color(0xFFF2D9C4),
    tertiary = Dusk.DuskRose,
    onTertiary = Dusk.AccentInk,
    background = Dusk.Paper,
    onBackground = Dusk.Ink,
    surface = Dusk.Paper,
    onSurface = Dusk.Ink,
    surfaceVariant = Dusk.Paper2,
    onSurfaceVariant = Dusk.Muted,
    surfaceTint = Dusk.Accent,
    inverseSurface = Dusk.Well,
    inverseOnSurface = Dusk.WellInk,
    error = Dusk.DuskRose,
    onError = Dusk.AccentInk,
    errorContainer = Color(0xFF3B1A39),
    onErrorContainer = Color(0xFFF2D3EE),
    outline = Dusk.Rule,
    outlineVariant = Dusk.Rule,
    scrim = Color.Black,
    surfaceBright = Color(0xFF2A2E37),
    surfaceDim = Color(0xFF13161D),
    surfaceContainerLowest = Dusk.Shade,
    surfaceContainerLow = Dusk.Paper,
    surfaceContainer = Dusk.Paper2,
    surfaceContainerHigh = Dusk.Paper2,
    surfaceContainerHighest = Dusk.Paper3,
)

@Composable
fun DirectRunTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DuskScheme,
        typography = DuskTypography,
        shapes = DuskShapes,
        content = content,
    )
}
