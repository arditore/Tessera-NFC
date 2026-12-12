package app.tessera.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import app.tessera.core.model.AccentPalette

/**
 * Colour schemes built from one hue, for when wallpaper colours are off or unavailable.
 *
 * Accents come from the palette's hue; the tertiary accent sits 50° round the wheel. Neutrals
 * carry a faint trace of the same hue (saturation under 12 %), so surfaces feel of a piece with
 * the accent without competing with it. Errors are always red, whatever the palette: a failure
 * must never look like a choice of style.
 */
internal object Palette {

    fun light(palette: AccentPalette): ColorScheme {
        val h = palette.hue
        val c = palette.chroma
        val t = (h + 50f) % 360f
        return lightColorScheme(
            primary = hsl(h, 0.62f * c, 0.32f),
            onPrimary = Color.White,
            primaryContainer = hsl(h, 0.70f * c, 0.86f),
            onPrimaryContainer = hsl(h, 0.70f * c, 0.14f),
            inversePrimary = hsl(h, 0.60f * c, 0.74f),
            secondary = hsl(h, 0.22f * c, 0.36f),
            onSecondary = Color.White,
            secondaryContainer = hsl(h, 0.34f * c, 0.87f),
            onSecondaryContainer = hsl(h, 0.30f * c, 0.15f),
            tertiary = hsl(t, 0.42f * c, 0.36f),
            onTertiary = Color.White,
            tertiaryContainer = hsl(t, 0.55f * c, 0.88f),
            onTertiaryContainer = hsl(t, 0.50f * c, 0.15f),
            background = neutral(h, 0.975f),
            onBackground = neutral(h, 0.10f),
            surface = neutral(h, 0.975f),
            onSurface = neutral(h, 0.10f),
            surfaceVariant = neutral(h, 0.89f, 0.16f),
            onSurfaceVariant = neutral(h, 0.30f, 0.12f),
            surfaceTint = hsl(h, 0.62f * c, 0.32f),
            inverseSurface = neutral(h, 0.19f),
            inverseOnSurface = neutral(h, 0.94f),
            outline = neutral(h, 0.48f, 0.08f),
            outlineVariant = neutral(h, 0.80f, 0.10f),
            scrim = Color.Black,
            surfaceBright = neutral(h, 0.975f),
            surfaceDim = neutral(h, 0.865f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = neutral(h, 0.955f),
            surfaceContainer = neutral(h, 0.935f),
            surfaceContainerHigh = neutral(h, 0.915f),
            surfaceContainerHighest = neutral(h, 0.895f),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF93000A),
        )
    }

    fun dark(palette: AccentPalette, black: Boolean): ColorScheme {
        val h = palette.hue
        val c = palette.chroma
        val t = (h + 50f) % 360f
        val base = if (black) 0f else 0.065f
        return darkColorScheme(
            primary = hsl(h, 0.58f * c, 0.74f),
            onPrimary = hsl(h, 0.70f * c, 0.14f),
            primaryContainer = hsl(h, 0.55f * c, 0.26f),
            onPrimaryContainer = hsl(h, 0.70f * c, 0.88f),
            inversePrimary = hsl(h, 0.62f * c, 0.32f),
            secondary = hsl(h, 0.24f * c, 0.76f),
            onSecondary = hsl(h, 0.28f * c, 0.15f),
            secondaryContainer = hsl(h, 0.20f * c, 0.25f),
            onSecondaryContainer = hsl(h, 0.30f * c, 0.88f),
            tertiary = hsl(t, 0.45f * c, 0.76f),
            onTertiary = hsl(t, 0.50f * c, 0.15f),
            tertiaryContainer = hsl(t, 0.35f * c, 0.27f),
            onTertiaryContainer = hsl(t, 0.55f * c, 0.89f),
            background = neutral(h, base),
            onBackground = neutral(h, 0.90f),
            surface = neutral(h, base),
            onSurface = neutral(h, 0.90f),
            surfaceVariant = neutral(h, 0.27f, 0.14f),
            onSurfaceVariant = neutral(h, 0.78f, 0.12f),
            surfaceTint = hsl(h, 0.58f * c, 0.74f),
            inverseSurface = neutral(h, 0.90f),
            inverseOnSurface = neutral(h, 0.17f),
            outline = neutral(h, 0.56f, 0.08f),
            outlineVariant = neutral(h, 0.30f, 0.10f),
            scrim = Color.Black,
            surfaceBright = neutral(h, if (black) 0.16f else 0.21f),
            surfaceDim = neutral(h, base),
            surfaceContainerLowest = neutral(h, if (black) 0f else 0.04f),
            surfaceContainerLow = neutral(h, if (black) 0.05f else 0.09f),
            surfaceContainer = neutral(h, if (black) 0.075f else 0.11f),
            surfaceContainerHigh = neutral(h, if (black) 0.11f else 0.145f),
            surfaceContainerHighest = neutral(h, if (black) 0.145f else 0.18f),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
        )
    }

    /** Wallpaper colours keep their accents; the black theme only takes the surfaces to black. */
    fun blacken(scheme: ColorScheme): ColorScheme = scheme.copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF0B0B0C),
        surfaceContainer = Color(0xFF111213),
        surfaceContainerHigh = Color(0xFF191A1B),
        surfaceContainerHighest = Color(0xFF222324),
    )

    private fun neutral(hue: Float, lightness: Float, saturation: Float = 0.10f) = hsl(hue, saturation, lightness)

    private fun hsl(hue: Float, saturation: Float, lightness: Float) =
        Color.hsl(hue, saturation.coerceIn(0f, 1f), lightness.coerceIn(0f, 1f))
}
