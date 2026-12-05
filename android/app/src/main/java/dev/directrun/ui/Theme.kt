package dev.directrun.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DeepSpace = Color(0xFF0B1020)
private val NightSurface = Color(0xFF141A2E)
private val NightSurfaceVariant = Color(0xFF1E2740)
private val Aurora = Color(0xFF8B9DFF)
private val AuroraDeep = Color(0xFF5368E8)
private val Mint = Color(0xFF5FE0C0)
private val SignalAmber = Color(0xFFFFC46B)
private val SignalRed = Color(0xFFFF8A80)

private val DarkColors = darkColorScheme(
    primary = Aurora,
    onPrimary = Color(0xFF0A1030),
    primaryContainer = Color(0xFF26356E),
    onPrimaryContainer = Color(0xFFDDE2FF),
    secondary = Mint,
    onSecondary = Color(0xFF002019),
    secondaryContainer = Color(0xFF16443A),
    onSecondaryContainer = Color(0xFFB9F5E5),
    tertiary = Color(0xFFB9A7FF),
    onTertiary = Color(0xFF21104D),
    error = SignalRed,
    onError = Color(0xFF3A0908),
    errorContainer = Color(0xFF561E1C),
    onErrorContainer = Color(0xFFFFDAD6),
    background = DeepSpace,
    onBackground = Color(0xFFE7EBF8),
    surface = NightSurface,
    onSurface = Color(0xFFE7EBF8),
    surfaceVariant = NightSurfaceVariant,
    onSurfaceVariant = Color(0xFFB9C2DE),
    outline = Color(0xFF56617F),
    outlineVariant = Color(0xFF2C3654),
)

private val LightColors = lightColorScheme(
    primary = AuroraDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E4FF),
    onPrimaryContainer = Color(0xFF101A44),
    secondary = Color(0xFF007A63),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC6F5E8),
    onSecondaryContainer = Color(0xFF00201A),
    tertiary = Color(0xFF6344C9),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF7F8FF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE9EDF9),
    onSurfaceVariant = Color(0xFF47516B),
    outline = Color(0xFF7A849E),
    outlineVariant = Color(0xFFD6DCEC),
)

val SuccessGreen = Color(0xFF5FD3A5)
val WarningAmber = SignalAmber
val DangerRed = SignalRed
val InfoBlue = Color(0xFF8FB4FF)

private val DirectRunTypography = Typography().let { base ->
    base.copy(
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = base.labelSmall.copy(letterSpacing = 0.6.sp),
    )
}

private val DirectRunShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
)

@Composable
fun DirectRunTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = DirectRunTypography,
        shapes = DirectRunShapes,
        content = content,
    )
}
