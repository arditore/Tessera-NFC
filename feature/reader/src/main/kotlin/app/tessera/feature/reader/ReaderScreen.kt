package app.tessera.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.tessera.core.model.ReadFailure
import app.tessera.core.model.TagSnapshot
import app.tessera.core.model.TagTechnology
import app.tessera.core.navigation.ReaderRoute
import app.tessera.core.ui.component.BadgeShapes
import app.tessera.core.ui.component.Clipboard
import app.tessera.core.ui.component.Format
import app.tessera.core.ui.component.Group
import app.tessera.core.ui.component.GroupItem
import app.tessera.core.ui.component.InlineBanner
import app.tessera.core.ui.component.KeyValue
import app.tessera.core.ui.component.Labels
import app.tessera.core.ui.component.NfcStatusBanner
import app.tessera.core.ui.component.RecordList
import app.tessera.core.ui.component.ScanAnimation
import app.tessera.core.ui.component.SectionLabel
import app.tessera.core.ui.component.SettingRow
import app.tessera.core.ui.component.ShapeBadge
import app.tessera.core.ui.component.StatusPill
import app.tessera.core.ui.component.TechBadge
import app.tessera.core.ui.component.Tone
import app.tessera.core.ui.component.UsageMeter
import app.tessera.core.ui.icon.FieldIcons
import app.tessera.core.ui.component.FieldPage

fun NavGraphBuilder.readerScreen(onInspect: () -> Unit, onOpenWriter: () -> Unit) {
    composable<ReaderRoute> {
        ReaderScreen(onInspect = onInspect, onOpenWriter = onOpenWriter)
    }
}

@Composable
internal fun ReaderScreen(onInspect: () -> Unit, onOpenWriter: () -> Unit, viewModel: ReaderViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val reportLabel = stringResource(R.string.reader_report_label)
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(state.readCount) {
        if (state.readCount > 0 && state.settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    }
    FieldPage(
        title = stringResource(R.string.reader_title),
        actions = {
            if (state.snapshot != null) {
                IconButton(onClick = viewModel::clear) {
                    Icon(FieldIcons.Close, contentDescription = stringResource(R.string.reader_clear))
                }
            }
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.status?.let { NfcStatusBanner(it.availability) }
                    if (state.writeArmed) {
                        InlineBanner(title = stringResource(R.string.reader_write_armed), tone = Tone.Accent, icon = FieldIcons.Edit, onClick = onOpenWriter)
                    }
                    state.failure?.let { failure ->
                        InlineBanner(
                            title = stringResource(
                                when (failure) {
                                    ReadFailure.TagLost -> R.string.reader_failed_lost
                                    ReadFailure.IoError -> R.string.reader_failed_io
                                    ReadFailure.Unsupported -> R.string.reader_failed_unsupported
                                },
                            ),
                            tone = Tone.Negative,
                            onClick = viewModel::dismissFailure,
                        )
                    }
                    AnimatedVisibility(state.reading && state.snapshot != null) {
                        InlineBanner(title = stringResource(R.string.reader_reading), tone = Tone.Accent, icon = FieldIcons.Nfc)
                    }
                }
            }
            val snapshot = state.snapshot
            if (snapshot == null) {
                item { Prompt(listening = state.status?.listening == true && !state.writeArmed, reading = state.reading) }
            } else {
                item { Header(snapshot) }
                item {
                    TagDetails(
                        snapshot = snapshot,
                        maskIdentifiers = state.settings.maskIdentifiers,
                        onInspect = onInspect,
                        onCopyToTag = { if (viewModel.copyToWriter()) onOpenWriter() },
                        onCopyReport = { viewModel.report()?.let { Clipboard.copy(context, reportLabel, it) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun Prompt(listening: Boolean, reading: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (reading) {
            LoadingIndicator(Modifier.size(120.dp))
            Text(stringResource(R.string.reader_reading), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        } else {
            ScanAnimation(listening = listening)
            Text(stringResource(R.string.reader_prompt_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.reader_prompt_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Header(snapshot: TagSnapshot) {
    val id = snapshot.identification
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        ShapeBadge(FieldIcons.Nfc, BadgeShapes.tag, size = 72.dp)
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(id.chipName ?: id.family.label, style = MaterialTheme.typography.headlineSmall)
            if (id.chipName != null) {
                Text(id.family.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                snapshot.technologies.forEach { TechBadge(it.shortName, highlighted = it == TagTechnology.Ndef) }
            }
        }
    }
}

@Composable
private fun TagDetails(
    snapshot: TagSnapshot,
    maskIdentifiers: Boolean,
    onInspect: () -> Unit,
    onCopyToTag: () -> Unit,
    onCopyReport: () -> Unit,
) {
    Column {
        if (snapshot.warnings.isNotEmpty()) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                snapshot.warnings.forEach { InlineBanner(title = Labels.warning(it), tone = Tone.Caution) }
            }
        }

        SectionLabel(stringResource(R.string.reader_section_identity))
        Group {
            val id = snapshot.identification
            val rows = buildList<@Composable () -> Unit> {
                snapshot.uidHex?.let { uid ->
                    add { KeyValue(stringResource(R.string.reader_uid), Format.hexPairs(uid), mono = true, copyable = true, masked = maskIdentifiers) }
                }
                add { KeyValue(stringResource(R.string.reader_type), id.family.label) }
                id.manufacturer?.let { add { KeyValue(stringResource(R.string.reader_manufacturer), it) } }
                id.basis?.let { add { KeyValue(stringResource(R.string.reader_identified_by, it), stringResource(R.string.reader_read_in, snapshot.readDurationMs.toInt())) } }
            }
            rows.forEachIndexed { i, row -> GroupItem(i, rows.size) { row() } }
        }

        SectionLabel(stringResource(R.string.reader_section_ndef))
        val ndef = snapshot.ndef
        when {
            ndef != null -> {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    UsageMeter(used = ndef.message?.byteLength ?: 0, capacity = ndef.maxSize)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (ndef.writable) {
                            StatusPill(stringResource(R.string.reader_writable), tone = Tone.Positive, icon = FieldIcons.Edit)
                        } else {
                            StatusPill(stringResource(R.string.reader_read_only), tone = Tone.Caution, icon = FieldIcons.Lock)
                        }
                        if (ndef.canMakeReadOnly) StatusPill(stringResource(R.string.reader_lockable))
                        StatusPill(ndef.type.substringAfterLast('.'))
                    }
                    ndef.readError?.let { InlineBanner(title = it, tone = Tone.Negative) }
                    ndef.message?.parseError?.let { InlineBanner(title = it, tone = Tone.Caution) }
                }
                val records = ndef.message?.records.orEmpty()
                if (records.isEmpty()) {
                    if (ndef.readError == null) Hint(stringResource(R.string.reader_ndef_empty))
                } else {
                    Spacer(Modifier.size(12.dp))
                    RecordList(records)
                }
            }
            snapshot.has(TagTechnology.NdefFormatable) -> Hint(stringResource(R.string.reader_formatable))
            else -> Hint(stringResource(R.string.reader_no_ndef))
        }

        SectionLabel(stringResource(R.string.reader_section_actions))
        Group {
            val hasMessage = !snapshot.ndef?.message?.records.isNullOrEmpty()
            val count = if (hasMessage) 3 else 2
            SettingRow(
                title = stringResource(R.string.reader_inspect),
                summary = stringResource(R.string.reader_inspect_summary),
                icon = FieldIcons.Memory,
                index = 0,
                count = count,
                onClick = onInspect,
                trailing = { Icon(FieldIcons.ChevronRight, contentDescription = null) },
            )
            if (hasMessage) {
                SettingRow(
                    title = stringResource(R.string.reader_copy_to_tag),
                    summary = stringResource(R.string.reader_copy_to_tag_summary),
                    icon = FieldIcons.Layers,
                    index = 1,
                    count = count,
                    onClick = onCopyToTag,
                    trailing = { Icon(FieldIcons.ChevronRight, contentDescription = null) },
                )
            }
            SettingRow(
                title = stringResource(R.string.reader_copy_report),
                summary = stringResource(R.string.reader_copy_report_summary),
                icon = FieldIcons.Copy,
                index = count - 1,
                count = count,
                onClick = onCopyReport,
            )
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
    )
}
