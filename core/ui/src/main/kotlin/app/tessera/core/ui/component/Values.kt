package app.tessera.core.ui.component

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.R
import app.tessera.core.ui.icon.FieldIcons
import app.tessera.core.ui.theme.FieldMono
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/**
 * A label and its value, one under the other, selectable, with an optional copy button. When
 * [masked], the value stays hidden until tapped: for identifiers on a screen others can see.
 */
@Composable
fun KeyValue(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    copyable: Boolean = false,
    masked: Boolean = false,
) {
    val context = LocalContext.current
    var revealed by rememberSaveable(value) { mutableStateOf(false) }
    val hidden = masked && !revealed
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (hidden) {
                Text(
                    stringResource(R.string.ui_tap_to_reveal),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { revealed = true },
                )
            } else {
                SelectionContainer {
                    Text(value, style = if (mono) FieldMono.body else MaterialTheme.typography.bodyLarge)
                }
            }
        }
        if (copyable && !hidden) {
            IconButton(onClick = { Clipboard.copy(context, label, value) }) {
                Icon(FieldIcons.Copy, contentDescription = stringResource(R.string.ui_copy), modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** A value in monospace that wraps freely: long hex strings, APDUs. */
@Composable
fun MonoBlock(text: String, modifier: Modifier = Modifier, style: TextStyle = FieldMono.small) {
    SelectionContainer(modifier) { Text(text, style = style) }
}

object Clipboard {
    /**
     * Copies [text], marked sensitive: Android 13+ then leaves it out of the clipboard preview and
     * keyboard suggestions. Tag contents and identifiers are treated as sensitive by default.
     */
    fun copy(context: Context, label: String, text: String, sensitive: Boolean = true) {
        val manager = context.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText(label, text)
        if (sensitive) {
            clip.description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
        }
        manager.setPrimaryClip(clip)
    }

    /** `ClipDescription.EXTRA_IS_SENSITIVE` (API 33), spelled out so it compiles against every API level. */
    private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
}

/** Numbers, sizes and dates in the user's locale. */
object Format {
    /** An exact byte count, for tag memory where every byte matters. */
    fun bytes(count: Int): String = "${NumberFormat.getIntegerInstance().format(count)} B"

    /** A file size, rounded the way people read them: 912 B, 76.3 KB, 1.2 MB. */
    fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val format = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }
        val kb = bytes / 1024.0
        return if (kb < 1024) "${format.format(kb)} KB" else "${format.format(kb / 1024.0)} MB"
    }

    fun number(value: Number): String = NumberFormat.getIntegerInstance().format(value)

    fun dateTime(epochMillis: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMillis))

    fun time(epochMillis: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMillis))

    /** "Today", "Yesterday" or the date, for grouping a list by day. */
    fun day(context: Context, epochMillis: Long, now: Long = System.currentTimeMillis()): String = when {
        DateUtils.isToday(epochMillis) -> context.getString(R.string.ui_today)
        DateUtils.isToday(epochMillis + DateUtils.DAY_IN_MILLIS) -> context.getString(R.string.ui_yesterday)
        else -> DateUtils.formatDateTime(
            context,
            epochMillis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or
                (if (now - epochMillis > 300L * DateUtils.DAY_IN_MILLIS) DateUtils.FORMAT_SHOW_YEAR else 0),
        )
    }

    /** "04:A1:B2:..." for display: bytes in pairs, separated for reading aloud. */
    fun hexPairs(hex: String, separator: String = ":"): String = hex.chunked(2).joinToString(separator)
}
