package app.tessera.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.icon.FieldIcons

/** A message that belongs to the screen: NFC is off, a read was partial, a write was verified. */
@Composable
fun InlineBanner(
    title: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Neutral,
    body: String? = null,
    icon: ImageVector = when (tone) {
        Tone.Positive -> FieldIcons.CheckCircle
        Tone.Caution -> FieldIcons.Warning
        Tone.Negative -> FieldIcons.Error
        else -> FieldIcons.Info
    },
    onClick: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = toneColors(tone)
    val content: @Composable () -> Unit = {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium)
                action?.invoke()
            }
        }
    }
    val shape = RoundedCornerShape(20.dp)
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, color = colors.container, contentColor = colors.content, content = content)
    } else {
        Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = colors.container, contentColor = colors.content, content = content)
    }
}
