package app.kapsula.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Kapsula design system.
 *
 * A calm, editorial "paper" palette: warm neutral surfaces, ink typography and a
 * single muted blue accent. Strictly flat: no gradients, no blur, no glass, no
 * decorative motion. Spacing follows the 4 / 8 / 16 / 24 dp grid and every
 * interactive target is at least 48 dp.
 */
object KapsulaDimens {
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 16.dp
    val space4 = 24.dp
    val touchTarget = 48.dp
    val cornerSmall = 8.dp
    val cornerMedium = 12.dp
    val cornerLarge = 16.dp
    val hairline = 1.dp
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF2B4C6F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE8F5),
    onPrimaryContainer = Color(0xFF10283F),
    secondary = Color(0xFF4F5D6B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3E8ED),
    onSecondaryContainer = Color(0xFF1B2430),
    tertiary = Color(0xFF3D6355),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD9E9E1),
    onTertiaryContainer = Color(0xFF16281F),
    background = Color(0xFFF7F6F2),
    onBackground = Color(0xFF1B1D20),
    surface = Color(0xFFFCFBF8),
    onSurface = Color(0xFF1B1D20),
    surfaceVariant = Color(0xFFEFECE5),
    onSurfaceVariant = Color(0xFF4A4F55),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F2ED),
    surfaceContainer = Color(0xFFEFECE5),
    surfaceContainerHigh = Color(0xFFE8E4DC),
    surfaceContainerHighest = Color(0xFFE1DDD4),
    outline = Color(0xFFB9B5AB),
    outlineVariant = Color(0xFFDDD9D0),
    error = Color(0xFF9B3B34),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF7DDD9),
    onErrorContainer = Color(0xFF3E0E0A),
    scrim = Color(0xFF000000)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9C7E8),
    onPrimary = Color(0xFF0C2438),
    primaryContainer = Color(0xFF20384E),
    onPrimaryContainer = Color(0xFFD9E6F5),
    secondary = Color(0xFFB3BEC9),
    onSecondary = Color(0xFF1F2831),
    secondaryContainer = Color(0xFF2C353E),
    onSecondaryContainer = Color(0xFFE0E6EC),
    tertiary = Color(0xFF9AC4B2),
    onTertiary = Color(0xFF12261E),
    tertiaryContainer = Color(0xFF243C31),
    onTertiaryContainer = Color(0xFFD4E8DF),
    background = Color(0xFF111315),
    onBackground = Color(0xFFE4E3DE),
    surface = Color(0xFF15181B),
    onSurface = Color(0xFFE4E3DE),
    surfaceVariant = Color(0xFF22262B),
    onSurfaceVariant = Color(0xFFC0C4CA),
    surfaceContainerLowest = Color(0xFF0E1012),
    surfaceContainerLow = Color(0xFF181B1E),
    surfaceContainer = Color(0xFF1D2125),
    surfaceContainerHigh = Color(0xFF23282D),
    surfaceContainerHighest = Color(0xFF2A3036),
    outline = Color(0xFF59616A),
    outlineVariant = Color(0xFF343A40),
    error = Color(0xFFE2A19B),
    onError = Color(0xFF3D0A06),
    errorContainer = Color(0xFF5A221C),
    onErrorContainer = Color(0xFFF8DBD7),
    scrim = Color(0xFF000000)
)

private val KapsulaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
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
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 25.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    )
)

private val KapsulaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun KapsulaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalKapsulaDarkTheme provides darkTheme
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = KapsulaTypography,
            shapes = KapsulaShapes,
            content = content
        )
    }
}

/** Provides the active app theme (manual selection or system) to nested composables. */
val LocalKapsulaDarkTheme = androidx.compose.runtime.staticCompositionLocalOf { false }
