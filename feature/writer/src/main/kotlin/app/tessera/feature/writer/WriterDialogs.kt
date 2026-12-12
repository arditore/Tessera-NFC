package app.tessera.feature.writer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.tessera.core.model.OperationOutcome
import app.tessera.core.model.PendingOperation
import app.tessera.core.model.RecordKind
import app.tessera.core.model.TagOperation
import app.tessera.core.model.Verification
import app.tessera.core.ui.component.FieldDialog
import app.tessera.core.ui.component.Format
import app.tessera.core.ui.component.Group
import app.tessera.core.ui.component.InlineBanner
import app.tessera.core.ui.component.Labels
import app.tessera.core.ui.component.SettingRow
import app.tessera.core.ui.component.Tone
import app.tessera.core.ui.icon.FieldIcons
import kotlinx.coroutines.delay

@Composable
internal fun AddRecordDialog(onPick: (RecordKind) -> Unit, onDismiss: () -> Unit) {
    FieldDialog(
        title = stringResource(R.string.writer_add_record_title),
        onDismiss = onDismiss,
        icon = FieldIcons.Add,
        dismissLabel = stringResource(R.string.writer_cancel),
    ) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            Group(Modifier) {
                RecordKind.entries.forEachIndexed { i, kind ->
                    SettingRow(
                        title = Labels.kind(kind),
                        icon = Labels.kindIcon(kind),
                        index = i,
                        count = RecordKind.entries.size,
                        onClick = { onPick(kind) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun ConfirmDialog(confirmation: Confirmation, state: WriterUiState, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    when (confirmation) {
        Confirmation.Write -> FieldDialog(
            title = stringResource(R.string.writer_confirm_write_title),
            text = pluralStringResource(R.plurals.writer_confirm_write_body, state.draft.records.size, Format.bytes(state.validation.encodedSize ?: 0), state.draft.records.size),
            icon = FieldIcons.Nfc,
            confirmLabel = stringResource(R.string.writer_confirm_write),
            onConfirm = onConfirm,
            dismissLabel = stringResource(R.string.writer_cancel),
            onDismiss = onDismiss,
        )
        Confirmation.Erase -> FieldDialog(
            title = stringResource(R.string.writer_confirm_erase_title),
            text = stringResource(R.string.writer_confirm_erase_body),
            icon = FieldIcons.Erase,
            confirmLabel = stringResource(R.string.writer_confirm_erase),
            onConfirm = onConfirm,
            dismissLabel = stringResource(R.string.writer_cancel),
            onDismiss = onDismiss,
            destructive = true,
        )
        Confirmation.Format -> FieldDialog(
            title = stringResource(R.string.writer_confirm_format_title),
            text = stringResource(R.string.writer_confirm_format_body),
            icon = FieldIcons.Layers,
            confirmLabel = stringResource(R.string.writer_confirm_format),
            onConfirm = onConfirm,
            dismissLabel = stringResource(R.string.writer_cancel),
            onDismiss = onDismiss,
        )
    }
}

/** Shown while an operation waits for a tag; cancelling disarms it, so nothing is written later. */
@Composable
internal fun HoldDialog(pending: PendingOperation, size: Int?, onCancel: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(pending) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val remaining = ((pending.expiresAt - now) / 1_000).coerceAtLeast(0).toInt()
    FieldDialog(
        title = stringResource(R.string.writer_hold_title),
        onDismiss = onCancel,
        dismissLabel = stringResource(R.string.writer_cancel),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LoadingIndicator(Modifier.size(96.dp))
            Text(
                when (val op = pending.operation) {
                    is TagOperation.Write -> stringResource(R.string.writer_hold_write, Format.bytes(size ?: op.messageHex.length / 2))
                    TagOperation.Erase -> stringResource(R.string.writer_hold_erase)
                    TagOperation.Format -> stringResource(R.string.writer_hold_format)
                    is TagOperation.Verify -> stringResource(R.string.writer_hold_verify)
                    // A page copy is armed and shown from the inspector, never from here.
                    is TagOperation.CopyPages -> stringResource(R.string.writer_hold_write, Format.bytes(size ?: 0))
                },
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            Text(stringResource(R.string.writer_hold_remaining, remaining), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun FailureDialog(failure: OperationOutcome.Failure, onRetry: () -> Unit, onDismiss: () -> Unit) {
    FieldDialog(
        title = stringResource(
            when (failure.operation) {
                is TagOperation.Write -> R.string.writer_failed_title
                TagOperation.Erase -> R.string.writer_failed_erase_title
                TagOperation.Format -> R.string.writer_failed_format_title
                is TagOperation.Verify -> R.string.writer_failed_verify_title
                is TagOperation.CopyPages -> R.string.writer_failed_title
            },
        ),
        text = Labels.failure(failure),
        icon = FieldIcons.Error,
        confirmLabel = stringResource(R.string.writer_try_again),
        onConfirm = onRetry,
        dismissLabel = stringResource(R.string.writer_close),
        onDismiss = onDismiss,
        destructive = true,
    )
}

/** Good news stays on the screen, with what to do next. */
@Composable
internal fun SuccessBanner(success: OperationOutcome.Success, viewModel: WriterViewModel) {
    val (title, body) = when (success.operation) {
        is TagOperation.Write -> if (success.verification == Verification.Verified) {
            stringResource(R.string.writer_done_written) to stringResource(R.string.writer_done_written_body, Format.bytes(success.bytes))
        } else {
            stringResource(R.string.writer_done_formatted) to stringResource(R.string.writer_done_formatted_body)
        }
        TagOperation.Erase -> stringResource(R.string.writer_done_erased) to stringResource(R.string.writer_done_erased_body)
        TagOperation.Format -> stringResource(R.string.writer_done_format_only) to stringResource(R.string.writer_done_format_only_body)
        is TagOperation.Verify -> stringResource(R.string.writer_done_verified) to stringResource(R.string.writer_done_verified_body)
        // A page copy reports from the inspector, never through this banner.
        is TagOperation.CopyPages -> stringResource(R.string.writer_done_written) to stringResource(R.string.writer_done_written_body, Format.bytes(success.bytes))
    }
    InlineBanner(
        title = title,
        body = body,
        tone = Tone.Positive,
        action = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val op = success.operation
                if (op is TagOperation.Write && success.verification == Verification.NeedsRescan) {
                    FilledTonalButton(onClick = viewModel::verify) { Text(stringResource(R.string.writer_verify)) }
                } else if (op is TagOperation.Write || op is TagOperation.Verify) {
                    FilledTonalButton(onClick = viewModel::writeAgain) { Text(stringResource(R.string.writer_write_another)) }
                }
                TextButton(onClick = viewModel::dismissOutcome) { Text(stringResource(R.string.writer_done)) }
            }
        },
    )
}
