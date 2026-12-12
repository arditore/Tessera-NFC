package app.tessera.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.FieldMono

/** One line of a hex view: where it is, its bytes, the same bytes as text, and how to colour it. */
@Immutable
data class HexRow(val label: String, val hex: String, val ascii: String, val tone: Tone = Tone.Neutral, val note: String? = null)

/**
 * Bytes in three columns (address, hex, text), scrolling sideways rather than wrapping so columns
 * stay aligned. Rows with a [Tone] other than neutral get a coloured address, so the identifier,
 * lock bytes or capability container stand out from user data.
 */
@Composable
fun HexView(rows: List<HexRow>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    SelectionContainer(modifier) {
        Column(
            Modifier.clip(RoundedCornerShape(16.dp)).background(scheme.surfaceContainerLow).horizontalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (row in rows) {
                val tone = if (row.tone == Tone.Neutral) null else toneColors(row.tone)
                Row {
                    Text(
                        row.label,
                        style = FieldMono.small,
                        color = tone?.content ?: scheme.onSurfaceVariant,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(tone?.container ?: Color.Transparent).padding(horizontal = 4.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(row.hex, style = FieldMono.small, color = scheme.onSurface)
                    Spacer(Modifier.width(12.dp))
                    Text(row.ascii, style = FieldMono.small, color = scheme.onSurfaceVariant)
                    if (row.note != null) {
                        Spacer(Modifier.width(12.dp))
                        Text(row.note, style = MaterialTheme.typography.labelSmall, color = tone?.content ?: scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
