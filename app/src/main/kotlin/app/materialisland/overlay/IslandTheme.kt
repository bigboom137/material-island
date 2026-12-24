package app.materialisland.overlay

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.materialisland.island.IslandStyle

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppTheme(dark: Boolean, lively: Boolean = true, content: @Composable () -> Unit) {
    val context = LocalContext.current
    // Wallpaper colours change with the configuration.
    val configuration = LocalConfiguration.current
    val colors = remember(configuration, dark) {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dark -> darkColorScheme()
            else -> expressiveLightColorScheme()
        }
    }
    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = if (lively) MotionScheme.expressive() else MotionScheme.standard(),
        content = content,
    )
}

@Immutable
data class IslandColors(
    val surface: Color,
    val content: Color,
    val muted: Color,
    /** Buttons and tracks that sit on the surface. */
    val raised: Color,
    val accent: Color,
    val onAccent: Color,
)

fun islandColors(style: IslandStyle, scheme: ColorScheme): IslandColors = when (style) {
    IslandStyle.BLACK -> IslandColors(
        surface = Color.Black,
        content = Color.White,
        muted = Color.White.copy(alpha = 0.68f),
        raised = Color(0xFF242426),
        accent = scheme.primary,
        onAccent = scheme.onPrimary,
    )
    IslandStyle.TINTED -> IslandColors(
        surface = scheme.primary.copy(alpha = 0.10f).compositeOver(scheme.surfaceContainerLowest),
        content = scheme.onSurface,
        muted = scheme.onSurfaceVariant,
        raised = scheme.primary.copy(alpha = 0.14f).compositeOver(scheme.surfaceContainerHigh),
        accent = scheme.primary,
        onAccent = scheme.onPrimary,
    )
    IslandStyle.VIVID -> IslandColors(
        surface = scheme.primaryContainer,
        content = scheme.onPrimaryContainer,
        muted = scheme.onPrimaryContainer.copy(alpha = 0.78f),
        raised = scheme.onPrimaryContainer.copy(alpha = 0.14f).compositeOver(scheme.primaryContainer),
        accent = scheme.primary,
        onAccent = scheme.onPrimary,
    )
}
