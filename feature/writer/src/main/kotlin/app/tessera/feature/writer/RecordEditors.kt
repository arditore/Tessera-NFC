package app.tessera.feature.writer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.tessera.core.model.DraftField
import app.tessera.core.model.DraftIssue
import app.tessera.core.model.DraftProblem
import app.tessera.core.model.PayloadFormat
import app.tessera.core.model.RecordDraft
import app.tessera.core.model.Tnf
import app.tessera.core.model.WifiAuth
import app.tessera.core.model.kind
import app.tessera.core.ui.component.ChoicePill
import app.tessera.core.ui.component.FieldSecretField
import app.tessera.core.ui.component.FieldTextField
import app.tessera.core.ui.component.IconBadge
import app.tessera.core.ui.component.Labels
import app.tessera.core.ui.icon.FieldIcons

/** One record being composed: its kind, its position, and the fields that kind needs. */
@Composable
internal fun RecordEditor(
    record: RecordDraft,
    position: Int,
    count: Int,
    issues: List<DraftIssue>,
    onChange: (RecordDraft) -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Labels.kindIcon(record.kind), size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(Labels.kind(record.kind), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.writer_record_n, position + 1), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (count > 1) {
                    IconButton(onClick = { onMove(-1) }, enabled = position > 0) {
                        Icon(FieldIcons.ArrowUp, contentDescription = stringResource(R.string.writer_move_up))
                    }
                    IconButton(onClick = { onMove(1) }, enabled = position < count - 1) {
                        Icon(FieldIcons.ArrowDown, contentDescription = stringResource(R.string.writer_move_down))
                    }
                }
                IconButton(onClick = onRemove) {
                    Icon(FieldIcons.Delete, contentDescription = stringResource(R.string.writer_remove))
                }
            }
            Column(Modifier.padding(end = 12.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Fields(record, issues, onChange)
            }
        }
    }
}

/**
 * The mistake to show under a field. An empty field is unfinished rather than wrong, so it is
 * not painted red: the preview asks for it instead, and the write button waits.
 */
@Composable
private fun error(issues: List<DraftIssue>, field: DraftField): String? =
    issues.firstOrNull { it.field == field && it.problem != DraftProblem.Empty }?.let { Labels.problem(it.problem) }

@Composable
private fun Fields(record: RecordDraft, issues: List<DraftIssue>, onChange: (RecordDraft) -> Unit) {
    when (record) {
        is RecordDraft.Text -> {
            FieldTextField(record.text, { onChange(record.copy(text = it)) }, stringResource(R.string.field_text), error = error(issues, DraftField.Text), singleLine = false, minLines = 2, capitalization = KeyboardCapitalization.Sentences)
            FieldTextField(record.languageCode, { onChange(record.copy(languageCode = it)) }, stringResource(R.string.field_language), error = error(issues, DraftField.Language), hint = stringResource(R.string.field_language_hint))
            SwitchLine(stringResource(R.string.field_utf16), record.utf16) { onChange(record.copy(utf16 = it)) }
        }
        is RecordDraft.Url -> FieldTextField(record.url, { onChange(record.copy(url = it)) }, stringResource(R.string.field_url), error = error(issues, DraftField.Url), hint = stringResource(R.string.field_url_hint), keyboardType = KeyboardType.Uri)
        is RecordDraft.Uri -> FieldTextField(record.uri, { onChange(record.copy(uri = it)) }, stringResource(R.string.field_uri), error = error(issues, DraftField.Uri), hint = stringResource(R.string.field_uri_hint), keyboardType = KeyboardType.Uri)
        is RecordDraft.Phone -> FieldTextField(record.number, { onChange(record.copy(number = it)) }, stringResource(R.string.field_phone), error = error(issues, DraftField.Phone), keyboardType = KeyboardType.Phone)
        is RecordDraft.Email -> {
            FieldTextField(record.address, { onChange(record.copy(address = it)) }, stringResource(R.string.field_email), error = error(issues, DraftField.Email), keyboardType = KeyboardType.Email)
            FieldTextField(record.subject, { onChange(record.copy(subject = it)) }, stringResource(R.string.field_subject), capitalization = KeyboardCapitalization.Sentences)
            FieldTextField(record.body, { onChange(record.copy(body = it)) }, stringResource(R.string.field_body), singleLine = false, minLines = 2, capitalization = KeyboardCapitalization.Sentences)
        }
        is RecordDraft.Sms -> {
            FieldTextField(record.number, { onChange(record.copy(number = it)) }, stringResource(R.string.field_phone), error = error(issues, DraftField.Phone), keyboardType = KeyboardType.Phone)
            FieldTextField(record.body, { onChange(record.copy(body = it)) }, stringResource(R.string.field_body), singleLine = false, minLines = 2, capitalization = KeyboardCapitalization.Sentences)
        }
        is RecordDraft.Geo -> {
            FieldTextField(record.latitude, { onChange(record.copy(latitude = it)) }, stringResource(R.string.field_latitude), error = error(issues, DraftField.Latitude), keyboardType = KeyboardType.Decimal)
            FieldTextField(record.longitude, { onChange(record.copy(longitude = it)) }, stringResource(R.string.field_longitude), error = error(issues, DraftField.Longitude), keyboardType = KeyboardType.Decimal)
        }
        is RecordDraft.Wifi -> {
            FieldTextField(record.ssid, { onChange(record.copy(ssid = it)) }, stringResource(R.string.field_ssid), error = error(issues, DraftField.Ssid))
            PillLine(stringResource(R.string.field_security)) {
                WifiAuth.entries.forEach { auth ->
                    ChoicePill(
                        label = stringResource(
                            when (auth) {
                                WifiAuth.Open -> R.string.field_wifi_open
                                WifiAuth.Wpa2Personal -> R.string.field_wifi_wpa2
                                WifiAuth.WpaWpa2Personal -> R.string.field_wifi_mixed
                            },
                        ),
                        selected = record.authentication == auth,
                        onClick = { onChange(record.copy(authentication = auth)) },
                    )
                }
            }
            if (record.authentication != WifiAuth.Open) {
                FieldSecretField(record.password, { onChange(record.copy(password = it)) }, stringResource(R.string.field_password), error = error(issues, DraftField.Password), hint = stringResource(R.string.field_password_hint))
            }
        }
        is RecordDraft.Contact -> {
            FieldTextField(record.name, { onChange(record.copy(name = it)) }, stringResource(R.string.field_name), error = error(issues, DraftField.Name), capitalization = KeyboardCapitalization.Words)
            FieldTextField(record.phone, { onChange(record.copy(phone = it)) }, stringResource(R.string.field_phone), error = error(issues, DraftField.Phone), keyboardType = KeyboardType.Phone)
            FieldTextField(record.email, { onChange(record.copy(email = it)) }, stringResource(R.string.field_email), error = error(issues, DraftField.Email), keyboardType = KeyboardType.Email)
            FieldTextField(record.organization, { onChange(record.copy(organization = it)) }, stringResource(R.string.field_organization), capitalization = KeyboardCapitalization.Words)
            FieldTextField(record.url, { onChange(record.copy(url = it)) }, stringResource(R.string.field_website), keyboardType = KeyboardType.Uri)
        }
        is RecordDraft.Mime -> {
            FieldTextField(record.mimeType, { onChange(record.copy(mimeType = it)) }, stringResource(R.string.field_mime_type), error = error(issues, DraftField.MimeType))
            FormatPills(record.format) { onChange(record.copy(format = it)) }
            FieldTextField(record.payload, { onChange(record.copy(payload = it)) }, stringResource(R.string.field_payload), error = error(issues, DraftField.Payload), singleLine = false, minLines = 3, mono = record.format == PayloadFormat.Hex)
        }
        is RecordDraft.External -> {
            FieldTextField(record.domain, { onChange(record.copy(domain = it)) }, stringResource(R.string.field_domain), error = error(issues, DraftField.Domain), keyboardType = KeyboardType.Uri)
            FieldTextField(record.type, { onChange(record.copy(type = it)) }, stringResource(R.string.field_type), error = error(issues, DraftField.Type))
            FormatPills(record.format) { onChange(record.copy(format = it)) }
            FieldTextField(record.payload, { onChange(record.copy(payload = it)) }, stringResource(R.string.field_payload), error = error(issues, DraftField.Payload), singleLine = false, minLines = 3, mono = record.format == PayloadFormat.Hex)
        }
        is RecordDraft.AndroidApp -> FieldTextField(record.packageName, { onChange(record.copy(packageName = it)) }, stringResource(R.string.field_package), error = error(issues, DraftField.PackageName), mono = true)
        is RecordDraft.Custom -> {
            PillLine(stringResource(R.string.field_tnf)) {
                WRITABLE_TNFS.forEach { tnf ->
                    ChoicePill(label = tnf.name, selected = record.tnf == tnf, onClick = { onChange(record.copy(tnf = tnf)) })
                }
            }
            FormatPills(record.typeFormat) { onChange(record.copy(typeFormat = it)) }
            FieldTextField(record.type, { onChange(record.copy(type = it)) }, stringResource(R.string.field_type), error = error(issues, DraftField.Type), mono = record.typeFormat == PayloadFormat.Hex)
            FieldTextField(record.recordIdHex, { onChange(record.copy(recordIdHex = it)) }, stringResource(R.string.field_record_id), error = error(issues, DraftField.RecordId), mono = true)
            FormatPills(record.format) { onChange(record.copy(format = it)) }
            FieldTextField(record.payload, { onChange(record.copy(payload = it)) }, stringResource(R.string.field_payload), error = error(issues, DraftField.Payload), singleLine = false, minLines = 3, mono = record.format == PayloadFormat.Hex)
        }
    }
}

private val WRITABLE_TNFS = listOf(Tnf.WellKnown, Tnf.MimeMedia, Tnf.AbsoluteUri, Tnf.External, Tnf.Unknown, Tnf.Empty)

@Composable
private fun FormatPills(format: PayloadFormat, onChange: (PayloadFormat) -> Unit) {
    PillLine(null) {
        ChoicePill(stringResource(R.string.field_format_text), format == PayloadFormat.Text, { onChange(PayloadFormat.Text) })
        ChoicePill(stringResource(R.string.field_format_hex), format == PayloadFormat.Hex, { onChange(PayloadFormat.Hex) })
    }
}

@Composable
private fun PillLine(label: String?, content: @Composable () -> Unit) {
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun SwitchLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
