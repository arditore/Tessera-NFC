package app.tessera.core.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.R
import app.tessera.core.ui.theme.FieldTheme

/**
 * How much of a tag's NDEF space a message takes. Over capacity, the bar fills red and the label
 * says by how much: the writer refuses such a message before any tag is touched.
 */
@Composable
fun UsageMeter(used: Int, capacity: Int, modifier: Modifier = Modifier, label: String? = null) {
    val over = used > capacity
    val fraction by animateFloatAsState(if (capacity <= 0) 1f else (used.toFloat() / capacity).coerceIn(0f, 1f), label = "usage")
    val scheme = MaterialTheme.colorScheme
    val fill = when {
        over -> scheme.error
        fraction > 0.9f -> FieldTheme.colors.warning
        else -> scheme.primary
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                label ?: stringResource(R.string.ui_bytes_of, Format.bytes(used), Format.bytes(capacity)),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                if (over) stringResource(R.string.ui_bytes_over, Format.bytes(used - capacity)) else stringResource(R.string.ui_bytes_free, Format.bytes(capacity - used)),
                style = MaterialTheme.typography.labelLarge,
                color = if (over) scheme.error else scheme.onSurfaceVariant,
            )
        }
        Box(
            Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(scheme.surfaceContainerHighest)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) },
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).clip(RoundedCornerShape(5.dp)).background(fill))
        }
    }
}
