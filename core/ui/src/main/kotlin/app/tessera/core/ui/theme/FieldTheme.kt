package app.tessera.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.tessera.core.model.AccentPalette
import app.tessera.core.model.ThemeMode

/** The appearance settings the theme needs, separate from the rest so previews can build one. */
data class ThemeConfig(
    val mode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val palette: AccentPalette = AccentPalette.Iris,
    val black: Boolean = false,
)

@Composable
fun FieldTheme(config: ThemeConfig = ThemeConfig(), content: @Composable () -> Unit) {
    val dark = when (config.mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val context = LocalContext.current
    val dynamic = config.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val scheme = remember(dark, dynamic, config.palette, config.black, context) {
        when {
            dynamic && dark -> dynamicDarkColorScheme(context).let { if (config.black) Palette.blacken(it) else it }
            dynamic -> dynamicLightColorScheme(context)
            dark -> Palette.dark(config.palette, config.black)
            else -> Palette.light(config.palette)
        }
    }
    CompositionLocalProvider(LocalFieldColors provides if (dark) FieldColors.Dark else FieldColors.Light) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            shapes = FieldShapes,
            typography = FieldTypography,
            content = content,
        )
    }
}

/** Shortcut for the extended colours, next to `MaterialTheme.colorScheme`. */
object FieldTheme {
    val colors: FieldColors
        @Composable @ReadOnlyComposable get() = LocalFieldColors.current
}

/** Whether the current scheme is dark, worked out from its background so it holds for every source. */
val MaterialTheme.isDark: Boolean
    @Composable @ReadOnlyComposable get() = colorScheme.background.luminanceApprox() < 0.5f

private fun androidx.compose.ui.graphics.Color.luminanceApprox(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
