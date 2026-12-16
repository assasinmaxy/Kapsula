package app.kapsula.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val KapsulaLightColors = lightColorScheme(
    primary = Color(0xFF335C81),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E4F8),
    onPrimaryContainer = Color(0xFF0A243B),
    secondary = Color(0xFF526070),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6E4F7),
    onSecondaryContainer = Color(0xFF0F1D2A),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF8FAFC),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE0E6EE),
    onSurfaceVariant = Color(0xFF42474E)
)

private val KapsulaDarkColors = darkColorScheme(
    primary = Color(0xFFA2C9F2),
    onPrimary = Color(0xFF003256),
    primaryContainer = Color(0xFF1A456A),
    onPrimaryContainer = Color(0xFFD3E4F8),
    secondary = Color(0xFFBAC8DA),
    onSecondary = Color(0xFF243240),
    secondaryContainer = Color(0xFF3B4857),
    onSecondaryContainer = Color(0xFFD6E4F7),
    background = Color(0xFF111418),
    onBackground = Color(0xFFE2E2E6),
    surface = Color(0xFF111418),
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF252A31),
    onSurfaceVariant = Color(0xFFC2C7CF)
)

@Composable
fun KapsulaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) KapsulaDarkColors else KapsulaLightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
