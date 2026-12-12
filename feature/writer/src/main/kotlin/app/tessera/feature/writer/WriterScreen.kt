package app.tessera.feature.writer

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.tessera.core.model.DraftProblem
import app.tessera.core.model.NfcAvailability
import app.tessera.core.model.OperationOutcome
import app.tessera.core.navigation.WriterRoute
import app.tessera.core.ui.component.Format
import app.tessera.core.ui.component.FieldPage
import app.tessera.core.ui.component.Group
import app.tessera.core.ui.component.GroupHint
import app.tessera.core.ui.component.InlineBanner
import app.tessera.core.ui.component.MonoBlock
import app.tessera.core.ui.component.NfcStatusBanner
import app.tessera.core.ui.component.RecordList
import app.tessera.core.ui.component.SectionLabel
import app.tessera.core.ui.component.SettingRow
import app.tessera.core.ui.component.Tone
import app.tessera.core.ui.component.UsageMeter
import app.tessera.core.ui.icon.FieldIcons

fun NavGraphBuilder.writerScreen() {
    composable<WriterRoute> { WriterScreen() }
}

@Composable
internal fun WriterScreen(viewModel: WriterViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    var showBytes by rememberSaveable { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { viewModel.takeHandoff() }
    val outcome = state.outcome
    LaunchedEffect(outcome) {
        if (outcome != null && state.haptics) {
            haptics.performHapticFeedback(if (outcome is OperationOutcome.Success) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
        }
    }

    FieldPage(
        title = stringResource(R.string.writer_title),
        actions = {
            if (state.draft.records.isNotEmpty()) {
                IconButton(onClick = viewModel::clearDraft) {
                    Icon(FieldIcons.Delete, contentDescription = stringResource(R.string.writer_clear_all))
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Button(
                    onClick = { viewModel.request(Confirmation.Write) },
                    enabled = state.validation.isValid && state.availability == NfcAvailability.Enabled,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp).height(56.dp),
                ) {
                    Icon(FieldIcons.Nfc, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.writer_write))
                }
            }
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NfcStatusBanner(state.availability)
                    state.copiedFrom?.let { source ->
                        InlineBanner(
                            title = if (source.isEmpty()) stringResource(R.string.writer_copied) else stringResource(R.string.writer_copied_from, source),
                            tone = Tone.Accent,
                            icon = FieldIcons.Layers,
                            onClick = viewModel::dismissCopied,
                        )
                    }
                    if (outcome is OperationOutcome.Success) SuccessBanner(outcome, viewModel)
                }
            }
            item { SectionLabel(stringResource(R.string.writer_records)) }
            if (state.draft.records.isEmpty()) {
                item { GroupHint(stringResource(R.string.writer_no_records)) }
            }
            items(state.draft.records, key = { it.id }) { record ->
                val position = state.draft.records.indexOf(record)
                RecordEditor(
                    record = record,
                    position = position,
                    count = state.draft.records.size,
                    issues = state.validation.issuesFor(record.id),
                    onChange = viewModel::update,
                    onMove = { viewModel.move(record.id, it) },
                    onRemove = { viewModel.remove(record.id) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).animateItem(),
                )
            }
            item {
                FilledTonalButton(onClick = { picking = true }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Icon(FieldIcons.Add, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.writer_add_record))
                }
            }
            item {
                Preview(state, showBytes) { showBytes = !showBytes }
            }
            item {
                SectionLabel(stringResource(R.string.writer_tools))
                Group {
                    SettingRow(
                        title = stringResource(R.string.writer_erase),
                        summary = stringResource(R.string.writer_erase_summary),
                        icon = FieldIcons.Erase,
                        index = 0,
                        count = 2,
                        enabled = state.availability == NfcAvailability.Enabled,
                        onClick = { viewModel.request(Confirmation.Erase) },
                    )
                    SettingRow(
                        title = stringResource(R.string.writer_format),
                        summary = stringResource(R.string.writer_format_summary),
                        icon = FieldIcons.Layers,
                        index = 1,
                        count = 2,
                        enabled = state.availability == NfcAvailability.Enabled,
                        onClick = { viewModel.request(Confirmation.Format) },
                    )
                }
            }
        }
    }

    if (picking) {
        AddRecordDialog(onPick = { viewModel.add(it); picking = false }, onDismiss = { picking = false })
    }
    state.confirmation?.let { confirmation ->
        ConfirmDialog(confirmation, state, onConfirm = viewModel::confirm, onDismiss = viewModel::dismissConfirmation)
    }
    state.pending?.let { pending -> HoldDialog(pending, state.validation.encodedSize, onCancel = viewModel::cancelPending) }
    if (outcome is OperationOutcome.Failure) {
        FailureDialog(outcome, onRetry = viewModel::retry, onDismiss = viewModel::dismissOutcome)
    }
}

@Composable
private fun Preview(state: WriterUiState, showBytes: Boolean, onToggleBytes: () -> Unit) {
    SectionLabel(stringResource(R.string.writer_preview))
    val preview = state.preview
    val size = state.validation.encodedSize
    if (preview == null || size == null) {
        if (state.draft.records.isNotEmpty()) {
            val onlyMissing = state.validation.issues.all { it.problem == DraftProblem.Empty }
            GroupHint(stringResource(if (onlyMissing) R.string.writer_preview_incomplete else R.string.writer_preview_invalid))
        }
        return
    }
    Column(Modifier.padding(horizontal = 16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val tag = state.knownTag
        if (tag != null) {
            UsageMeter(used = size, capacity = tag.capacity)
            Text(stringResource(R.string.writer_capacity_known, tag.name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!tag.writable) InlineBanner(title = stringResource(R.string.writer_last_tag_read_only), tone = Tone.Caution, icon = FieldIcons.Lock)
        } else {
            Text(pluralStringResource(R.plurals.writer_preview_size, preview.records.size, Format.bytes(size), preview.records.size), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.writer_capacity_unknown), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Spacer(Modifier.height(12.dp))
    RecordList(preview.records)
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onToggleBytes) {
            Text(stringResource(if (showBytes) R.string.writer_hide_bytes else R.string.writer_show_bytes))
        }
    }
    if (showBytes) {
        MonoBlock(Format.hexPairs(preview.rawHex, " "), Modifier.padding(horizontal = 32.dp))
    }
}
