package app.tessera.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import app.tessera.core.ui.theme.FieldTheme

/** A round tonal badge holding an icon, at the start of a row. */
@Composable
fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    alpha: Float = 1f,
) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(container.copy(alpha = container.alpha * alpha)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content.copy(alpha = alpha), modifier = Modifier.size(size * 0.55f))
    }
}

/** An icon on one of Material's expressive shapes, for headers and empty states. */
@Composable
fun ShapeBadge(
    icon: ImageVector,
    polygon: RoundedPolygon,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val shape = polygon.toShape()
    Box(modifier.size(size).clip(shape).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.45f))
    }
}

/** The shapes the app uses for its badges, one per kind of thing, so each kind is recognisable. */
object BadgeShapes {
    val tag: RoundedPolygon get() = MaterialShapes.Cookie9Sided
    val write: RoundedPolygon get() = MaterialShapes.Sunny
    val history: RoundedPolygon get() = MaterialShapes.Clover4Leaf
    val privacy: RoundedPolygon get() = MaterialShapes.Cookie6Sided
    val inspect: RoundedPolygon get() = MaterialShapes.Bun
    val empty: RoundedPolygon get() = MaterialShapes.Cookie12Sided
    val warning: RoundedPolygon get() = MaterialShapes.SoftBurst
}

/** How a status reads at a glance. */
enum class Tone { Neutral, Accent, Positive, Caution, Negative }

data class ToneColors(val container: Color, val content: Color)

@Composable
fun toneColors(tone: Tone): ToneColors {
    val scheme = MaterialTheme.colorScheme
    val field = FieldTheme.colors
    return when (tone) {
        Tone.Neutral -> ToneColors(scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
        Tone.Accent -> ToneColors(scheme.primaryContainer, scheme.onPrimaryContainer)
        Tone.Positive -> ToneColors(field.successContainer, field.onSuccessContainer)
        Tone.Caution -> ToneColors(field.warningContainer, field.onWarningContainer)
        Tone.Negative -> ToneColors(scheme.errorContainer, scheme.onErrorContainer)
    }
}

/** A small rounded label: a technology's name, a state, a count. */
@Composable
fun StatusPill(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.Neutral, icon: ImageVector? = null) {
    val colors = toneColors(tone)
    Row(
        modifier = modifier.clip(RoundedCornerShape(50)).background(colors.container).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = colors.content, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = colors.content, maxLines = 1)
    }
}

/** A technology's short name ("NfcA", "IsoDep"...) as a pill. */
@Composable
fun TechBadge(name: String, modifier: Modifier = Modifier, highlighted: Boolean = false) {
    StatusPill(name, modifier, if (highlighted) Tone.Accent else Tone.Neutral)
}
