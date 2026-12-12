package app.tessera.core.ui.component

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.NdefRecordInfo
import app.tessera.core.model.RecordKind
import app.tessera.core.ui.R
import app.tessera.core.ui.icon.FieldIcons

/**
 * The records of a message, decoded, one group item each. Values can be copied; links can be
 * opened, by an explicit tap only (a tag can carry any link, so nothing opens by itself).
 */
@Composable
fun RecordList(records: List<NdefRecordInfo>, modifier: Modifier = Modifier, maskSecrets: Boolean = true) {
    Group(modifier) {
        records.forEachIndexed { i, record ->
            GroupItem(index = i, count = records.size) {
                RecordContent(record, maskSecrets)
            }
        }
    }
}

@Composable
private fun RecordContent(record: NdefRecordInfo, maskSecrets: Boolean) {
    val context = LocalContext.current
    val decoded = record.decoded
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(iconFor(decoded), size = 32.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(Labels.kindOf(decoded), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.record_number, record.index + 1) + " · " + record.tnf.name +
                        (if (record.typeHex.isNotEmpty()) " · " + typeText(record) else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when (decoded) {
            is DecodedPayload.Text -> {
                KeyValue(stringResource(R.string.record_language, decoded.languageCode), decoded.text, copyable = true)
            }
            is DecodedPayload.Uri -> UriValue(decoded.uri) { open(context, decoded.uri) }
            is DecodedPayload.SmartPoster -> {
                decoded.uri?.let { uri -> UriValue(uri) { open(context, uri) } }
                decoded.titles.forEach { KeyValue(stringResource(R.string.record_title) + " (" + it.languageCode + ")", it.text, copyable = true) }
            }
            is DecodedPayload.Mime -> KeyValue(decoded.mimeType, decoded.text ?: record.payloadHex, mono = decoded.text == null, copyable = true)
            is DecodedPayload.WifiCredential -> {
                KeyValue(stringResource(R.string.record_wifi_network), decoded.ssid.orEmpty(), copyable = true)
                KeyValue(stringResource(R.string.record_wifi_security), listOfNotNull(decoded.authentication, decoded.encryption).joinToString(" · "))
                decoded.networkKey?.takeIf { it.isNotEmpty() }?.let {
                    KeyValue(stringResource(R.string.record_wifi_password), it, copyable = true, masked = maskSecrets)
                }
            }
            is DecodedPayload.AndroidApp -> KeyValue(stringResource(R.string.record_android_app), decoded.packageName, mono = true, copyable = true)
            is DecodedPayload.External -> KeyValue(decoded.type, decoded.text ?: record.payloadHex, mono = decoded.text == null, copyable = true)
            DecodedPayload.Empty -> KeyValue(stringResource(R.string.record_empty), stringResource(R.string.record_empty_body))
            is DecodedPayload.Opaque -> KeyValue(decoded.reason, decoded.text ?: record.payloadHex, mono = decoded.text == null, copyable = true)
        }
    }
}

@Composable
private fun UriValue(uri: String, onOpen: () -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(uri, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = { Clipboard.copy(context, "URI", uri) }) {
            Icon(FieldIcons.Copy, contentDescription = stringResource(R.string.ui_copy), modifier = Modifier.size(20.dp))
        }
        TextButton(onClick = onOpen) { Text(stringResource(R.string.record_open)) }
    }
}

private fun open(context: android.content.Context, uri: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No app handles this scheme; the value can still be copied.
    } catch (_: SecurityException) {
    }
}

private fun typeText(record: NdefRecordInfo): String {
    val bytes = record.typeHex.chunked(2).mapNotNull { it.toIntOrNull(16) }
    return if (bytes.all { it in 0x20..0x7E }) bytes.map { it.toChar() }.joinToString("") else record.typeHex
}

private fun iconFor(decoded: DecodedPayload): ImageVector = when (decoded) {
    is DecodedPayload.Text -> FieldIcons.TextFields
    is DecodedPayload.Uri, is DecodedPayload.SmartPoster -> FieldIcons.Link
    is DecodedPayload.Mime -> FieldIcons.Description
    is DecodedPayload.WifiCredential -> FieldIcons.Wifi
    is DecodedPayload.AndroidApp -> FieldIcons.Apps
    is DecodedPayload.External -> FieldIcons.Extension
    DecodedPayload.Empty -> FieldIcons.Erase
    is DecodedPayload.Opaque -> FieldIcons.Code
}
