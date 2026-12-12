package app.tessera.core.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import app.tessera.core.ui.icon.FieldIcons

/**
 * The reader's field: a shape that slowly turns and breathes between two of Material's
 * expressive shapes while the phone listens, with rings spreading out from it like the field
 * itself. Still when not listening, so the screen never claims to scan when it cannot.
 */
@Composable
fun ScanAnimation(listening: Boolean, modifier: Modifier = Modifier, size: Dp = 220.dp) {
    val scheme = MaterialTheme.colorScheme
    val morph = remember { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Sunny) }
    val path = remember { Path() }
    val transition = rememberInfiniteTransition(label = "field")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Reverse),
        label = "morph",
    )
    val rotation by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "turn")
    val ring by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "ring")

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val core = this.size.minDimension * 0.56f
            if (listening) {
                for (i in 0 until 3) {
                    val t = (ring + i / 3f) % 1f
                    drawCircle(
                        color = scheme.primary.copy(alpha = (1f - t) * 0.35f),
                        radius = core / 2f + (this.size.minDimension / 2f - core / 2f) * t,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
            val offset = (this.size.minDimension - core) / 2f
            translate(offset, offset) {
                rotate(if (listening) rotation else 0f, pivot = Offset(core / 2f, core / 2f)) {
                    scale(core, core, pivot = Offset.Zero) {
                        morph.fill(path, if (listening) progress else 0f)
                        drawPath(path, if (listening) scheme.primaryContainer else scheme.surfaceContainerHighest)
                    }
                }
            }
        }
        Icon(
            FieldIcons.Nfc,
            contentDescription = null,
            tint = if (listening) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
            modifier = Modifier.size(size * 0.2f),
        )
    }
}

/** Writes the morph at [progress] into [path], in the unit square the shapes are defined in. */
private fun Morph.fill(path: Path, progress: Float) {
    path.rewind()
    val cubics = asCubics(progress)
    if (cubics.isEmpty()) return
    path.moveTo(cubics[0].anchor0X, cubics[0].anchor0Y)
    for (c in cubics) path.cubicTo(c.control0X, c.control0Y, c.control1X, c.control1Y, c.anchor1X, c.anchor1Y)
    path.close()
}
