package app.tessera.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Status colours Material's scheme has no slot for. Fixed hues: green means done, amber means careful. */
@Immutable
data class FieldColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
) {
    companion object {
        val Light = FieldColors(
            success = Color(0xFF1E6B3A),
            onSuccess = Color.White,
            successContainer = Color(0xFFB7F1C6),
            onSuccessContainer = Color(0xFF00210C),
            warning = Color(0xFF7A5900),
            onWarning = Color.White,
            warningContainer = Color(0xFFFFDF9E),
            onWarningContainer = Color(0xFF261A00),
        )
        val Dark = FieldColors(
            success = Color(0xFF8DD9A1),
            onSuccess = Color(0xFF003919),
            successContainer = Color(0xFF005227),
            onSuccessContainer = Color(0xFFB7F1C6),
            warning = Color(0xFFF2C14E),
            onWarning = Color(0xFF402D00),
            warningContainer = Color(0xFF5C4200),
            onWarningContainer = Color(0xFFFFDF9E),
        )
    }
}

val LocalFieldColors = staticCompositionLocalOf { FieldColors.Light }
