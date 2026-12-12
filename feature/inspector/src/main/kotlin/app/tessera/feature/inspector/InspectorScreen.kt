package app.tessera.feature.inspector

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.tessera.core.common.Hex
import app.tessera.core.domain.copy.CopyPlan
import app.tessera.core.domain.copy.CopySkip
import app.tessera.core.domain.copy.CopySkipReason
import app.tessera.core.model.ApduFailure
import app.tessera.core.model.ClassicReadResult
import app.tessera.core.model.MemoryDump
import app.tessera.core.model.MemoryKind
import app.tessera.core.model.MemoryRole
import app.tessera.core.model.MemoryUnit
import app.tessera.core.model.OperationOutcome
import app.tessera.core.model.TagSnapshot
import app.tessera.core.model.TagTechnology
import app.tessera.core.model.TechDetail
import app.tessera.core.model.UnlockResult
import app.tessera.core.model.Verification
import app.tessera.core.navigation.InspectorRoute
import app.tessera.core.protocol.HexDump
import app.tessera.core.protocol.apdu.ApduPreset
import app.tessera.core.ui.component.BadgeShapes
import app.tessera.core.ui.component.ChoicePill
import app.tessera.core.ui.component.Clipboard
import app.tessera.core.ui.component.EmptyState
import app.tessera.core.ui.component.FieldDialog
import app.tessera.core.ui.component.FieldPage
import app.tessera.core.ui.component.FieldTextField
import app.tessera.core.ui.component.Format
import app.tessera.core.ui.component.Group
import app.tessera.core.ui.component.GroupHint
import app.tessera.core.ui.component.GroupItem
import app.tessera.core.ui.component.HexRow
import app.tessera.core.ui.component.HexView
import app.tessera.core.ui.component.InlineBanner
import app.tessera.core.ui.component.KeyValue
import app.tessera.core.ui.component.Labels
import app.tessera.core.ui.component.MonoBlock
import app.tessera.core.ui.component.SectionLabel
import app.tessera.core.ui.component.StatusPill
import app.tessera.core.ui.component.Tone
import app.tessera.core.ui.icon.FieldIcons

fun NavGraphBuilder.inspectorScreen(onBack: () -> Unit, onOpenWriter: () -> Unit) {
    composable<InspectorRoute> { InspectorScreen(onBack = onBack, onOpenWriter = onOpenWriter) }
}

private enum class InspectorTab(val label: Int) {
    Overview(R.string.inspector_tab_overview),
    Technologies(R.string.inspector_tab_tech),
    Ndef(R.string.inspector_tab_ndef),
    Memory(R.string.inspector_tab_memory),
    Apdu(R.string.inspector_tab_apdu),
}

@Composable
internal fun InspectorScreen(onBack: () -> Unit, onOpenWriter: () -> Unit, viewModel: InspectorViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val reportLabel = stringResource(R.string.inspector_report_label)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var unlockDialog by rememberSaveable { mutableStateOf(false) }
    val snapshot = state.snapshot
    InspectorDialogs(
        state = state,
        viewModel = viewModel,
        unlockDialog = unlockDialog,
        onUnlockDialog = { unlockDialog = it },
    )
    FieldPage(
        title = snapshot?.identification?.let { it.chipName ?: it.family.label } ?: stringResource(R.string.inspector_title),
        subtitle = if (state.live) null else stringResource(R.string.inspector_subtitle_history),
        onBack = onBack,
        actions = {
            if (snapshot != null) {
                if (!snapshot.ndef?.message?.records.isNullOrEmpty()) {
                    IconButton(onClick = { if (viewModel.copyToWriter()) onOpenWriter() }) {
                        Icon(FieldIcons.Layers, contentDescription = stringResource(R.string.inspector_copy_to_tag))
                    }
                }
                IconButton(onClick = { viewModel.report()?.let { Clipboard.copy(context, reportLabel, it) } }) {
                    Icon(FieldIcons.Copy, contentDescription = stringResource(R.string.inspector_copy_report))
                }
            }
        },
    ) { padding ->
        when {
            state.loading -> Column(Modifier.fillMaxWidth().padding(padding).padding(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                LoadingIndicator()
            }
            snapshot == null -> Column(Modifier.padding(padding)) {
                if (state.contentNotStored) {
                    EmptyState(FieldIcons.Lock, stringResource(R.string.inspector_not_stored_title), body = stringResource(R.string.inspector_not_stored_body), polygon = BadgeShapes.privacy)
                } else {
                    EmptyState(FieldIcons.Memory, stringResource(R.string.inspector_empty_title), body = stringResource(R.string.inspector_empty_body), polygon = BadgeShapes.inspect)
                }
            }
            else -> Column(Modifier.padding(top = padding.calculateTopPadding())) {
                PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 16.dp, containerColor = MaterialTheme.colorScheme.surface) {
                    InspectorTab.entries.forEachIndexed { i, t ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(t.label)) })
                    }
                }
                LazyColumn(contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 24.dp)) {
                    when (InspectorTab.entries[tab]) {
                        InspectorTab.Overview -> overview(snapshot, state.settings.maskIdentifiers)
                        InspectorTab.Technologies -> technologies(snapshot)
                        InspectorTab.Ndef -> ndef(snapshot)
                        InspectorTab.Memory -> memory(snapshot, state, viewModel, onUnlock = { unlockDialog = true })
                        InspectorTab.Apdu -> apdu(state, viewModel)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.overview(snapshot: TagSnapshot, mask: Boolean) {
    item {
        val id = snapshot.identification
        SectionLabel(stringResource(R.string.inspector_tab_overview))
        val rows = buildList<@Composable () -> Unit> {
            add { KeyValue(stringResource(R.string.inspector_chip), id.chipName ?: stringResource(R.string.inspector_unknown)) }
            add { KeyValue(stringResource(R.string.inspector_family), id.family.label) }
            add { KeyValue(stringResource(R.string.inspector_manufacturer), id.manufacturer ?: stringResource(R.string.inspector_unknown)) }
            id.basis?.let { add { KeyValue(stringResource(R.string.inspector_basis), it) } }
            snapshot.uidHex?.let { uid ->
                add {
                    KeyValue(
                        stringResource(R.string.inspector_uid) + " · " + pluralStringResource(R.plurals.inspector_uid_length, uid.length / 2, uid.length / 2),
                        Format.hexPairs(uid),
                        mono = true,
                        copyable = true,
                        masked = mask,
                    )
                }
            }
            add { KeyValue(stringResource(R.string.inspector_scanned), Format.dateTime(snapshot.scannedAt)) }
            add { KeyValue(stringResource(R.string.inspector_duration), stringResource(R.string.inspector_duration_value, snapshot.readDurationMs.toInt())) }
        }
        Group { rows.forEachIndexed { i, row -> GroupItem(i, rows.size) { row() } } }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            snapshot.technologies.forEach { StatusPill(it.shortName, tone = Tone.Accent) }
        }
        if (snapshot.warnings.isNotEmpty()) {
            SectionLabel(stringResource(R.string.inspector_warnings))
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                snapshot.warnings.forEach { InlineBanner(title = Labels.warning(it), tone = Tone.Caution) }
            }
        }
    }
}

private fun LazyListScope.technologies(snapshot: TagSnapshot) {
    snapshot.details.forEach { detail ->
        item {
            SectionLabel(detail.technology.shortName + " · " + detail.technology.standard)
            val rows = techRows(detail, stringResource(R.string.inspector_yes), stringResource(R.string.inspector_no))
            Group { rows.forEachIndexed { i, (label, value) -> GroupItem(i, rows.size) { KeyValue(label, value, mono = value.isHexLike(), copyable = value.isHexLike()) } } }
        }
    }
}

private fun String.isHexLike() = length >= 2 && all { it.isDigit() || it in 'A'..'F' || it == ':' || it == ' ' }

private fun techRows(detail: TechDetail, yes: String, no: String): List<Pair<String, String>> = when (detail) {
    is TechDetail.NfcA -> listOf("ATQA" to detail.atqaHex, "SAK" to "%02X".format(detail.sak), "Max transceive" to "${detail.maxTransceiveLength} B") +
        listOfNotNull(detail.timeoutMs?.let { "Timeout" to "$it ms" })
    is TechDetail.NfcB -> listOf("Application data" to detail.applicationDataHex, "Protocol info" to detail.protocolInfoHex, "Max transceive" to "${detail.maxTransceiveLength} B")
    is TechDetail.NfcF -> listOf("Manufacturer (PMm)" to detail.manufacturerHex, "System code" to detail.systemCodeHex, "Max transceive" to "${detail.maxTransceiveLength} B") +
        listOfNotNull(detail.timeoutMs?.let { "Timeout" to "$it ms" })
    is TechDetail.NfcV -> listOfNotNull(
        "DSFID" to "%02X".format(detail.dsfId),
        "Response flags" to "%02X".format(detail.responseFlags),
        detail.afi?.let { "AFI" to "%02X".format(it) },
        detail.icReference?.let { "IC reference" to "%02X".format(it) },
        detail.blockCount?.let { "Blocks" to "$it of ${detail.blockSize} B" },
        "Max transceive" to "${detail.maxTransceiveLength} B",
    )
    is TechDetail.IsoDep -> listOfNotNull(
        detail.historicalBytesHex?.let { "Historical bytes" to it },
        detail.hiLayerResponseHex?.let { "Higher layer response" to it },
        "Extended length APDU" to if (detail.extendedLengthApdu) yes else no,
        "Max transceive" to "${detail.maxTransceiveLength} B",
    ) + listOfNotNull(detail.timeoutMs?.let { "Timeout" to "$it ms" })
    is TechDetail.Ndef -> listOf("Type" to detail.type, "Capacity" to "${detail.maxSize} B", "Writable" to if (detail.writable) yes else no, "Can be made read-only" to if (detail.canMakeReadOnly) yes else no)
    TechDetail.NdefFormatable -> listOf("Formatable for NDEF" to yes)
    is TechDetail.MifareUltralight -> listOfNotNull(
        "Android type" to detail.type,
        detail.productName?.let { "Product" to it },
        detail.versionHex?.let { "GET_VERSION" to it },
        detail.userMemoryBytes?.let { "User memory" to "$it B" },
    )
    is TechDetail.MifareClassic -> listOf(
        "Type" to detail.type,
        "Size" to "${detail.sizeBytes} B",
        "Sectors" to detail.sectorCount.toString(),
        "Blocks" to detail.blockCount.toString(),
        "Supported by this phone" to if (detail.deviceSupported) yes else no,
    )
    is TechDetail.NfcBarcode -> listOf("Type" to detail.type, "Barcode" to detail.barcodeHex)
}

private fun LazyListScope.ndef(snapshot: TagSnapshot) {
    val ndef = snapshot.ndef
    if (ndef == null) {
        item { GroupHint(stringResource(R.string.inspector_no_ndef)) }
        return
    }
    item {
        SectionLabel(stringResource(R.string.inspector_tab_ndef))
        val yes = stringResource(R.string.inspector_yes)
        val no = stringResource(R.string.inspector_no)
        val rows = listOf(
            stringResource(R.string.inspector_ndef_type) to ndef.type,
            stringResource(R.string.inspector_ndef_size) to Format.bytes(ndef.message?.byteLength ?: 0),
            stringResource(R.string.inspector_ndef_capacity) to Format.bytes(ndef.maxSize),
            stringResource(R.string.inspector_ndef_writable) to if (ndef.writable) yes else no,
            stringResource(R.string.inspector_ndef_lockable) to if (ndef.canMakeReadOnly) yes else no,
        )
        Group { rows.forEachIndexed { i, (k, v) -> GroupItem(i, rows.size) { KeyValue(k, v) } } }
        ndef.readError?.let { InlineBanner(title = it, tone = Tone.Negative, modifier = Modifier.padding(16.dp)) }
    }
    val message = ndef.message ?: return
    item {
        message.parseError?.let { InlineBanner(title = it, tone = Tone.Caution, modifier = Modifier.padding(16.dp)) }
        SectionLabel(stringResource(R.string.inspector_raw_message))
        HexView(HexDump.lines(message.rawHex).map { HexRow("%04X".format(it.offset), it.hex, it.ascii) }, Modifier.padding(horizontal = 16.dp))
    }
    message.records.forEach { record ->
        item {
            SectionLabel(stringResource(R.string.inspector_record, record.index + 1) + " · " + Labels.kindOf(record.decoded))
            val none = stringResource(R.string.inspector_none)
            val flags = listOfNotNull(
                "MB".takeIf { record.messageBegin },
                "ME".takeIf { record.messageEnd },
                "CF".takeIf { record.chunked },
                "SR".takeIf { record.shortRecord },
                "IL".takeIf { record.hasIdLength },
            ).joinToString(" ").ifEmpty { none }
            Group {
                GroupItem(0, 4) { KeyValue(stringResource(R.string.inspector_record_flags, "%02X".format(record.header), flags), stringResource(R.string.inspector_record_tnf) + ": " + record.tnf.name) }
                GroupItem(1, 4) { KeyValue(stringResource(R.string.inspector_record_type), record.typeHex.ifEmpty { none }, mono = true, copyable = record.typeHex.isNotEmpty()) }
                GroupItem(2, 4) { KeyValue(stringResource(R.string.inspector_record_id), record.idHex.ifEmpty { none }, mono = true) }
                GroupItem(3, 4) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.inspector_record_payload, Format.bytes(record.payloadLength)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        MonoBlock(Format.hexPairs(record.payloadHex, " ").ifEmpty { none })
                    }
                }
            }
        }
    }
}

private fun LazyListScope.memory(snapshot: TagSnapshot, state: InspectorUiState, viewModel: InspectorViewModel, onUnlock: () -> Unit) {
    if (snapshot.has(TagTechnology.MifareClassic)) {
        item { ClassicPanel(state, viewModel) }
    }
    if (state.canUnlock || state.copyAvailable) {
        item { MemoryActions(state, onUnlock = onUnlock, onCopy = viewModel::prepareCopy, onDismissUnlock = viewModel::dismissUnlockResult) }
    }
    val dump = snapshot.memory
    if (dump == null) {
        item { GroupHint(stringResource(R.string.inspector_no_memory)) }
        return
    }
    item {
        val context = LocalContext.current
        val memoryLabel = stringResource(R.string.inspector_memory_label)
        val read = dump.units.count { it.hex != null }
        val unit = stringResource(if (dump.kind == MemoryKind.Pages) R.string.inspector_memory_pages else R.string.inspector_memory_blocks)
        SectionLabel(stringResource(R.string.inspector_tab_memory))
        Row(Modifier.padding(horizontal = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.inspector_memory_summary, Format.number(read), Format.number(dump.totalUnits ?: dump.units.size), unit, Format.bytes(dump.unitSize)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { Clipboard.copy(context, memoryLabel, dumpText(dump)) }) {
                Text(stringResource(R.string.inspector_copy_memory))
            }
        }
        HexView(memoryRows(dump), Modifier.padding(horizontal = 16.dp))
    }
}

private fun dumpText(dump: MemoryDump): String = dump.units.joinToString("\n") { "%03d  %s".format(it.index, it.hex?.chunked(2)?.joinToString(" ") ?: "??") }

@Composable
private fun memoryRows(dump: MemoryDump): List<HexRow> {
    val unreadable = stringResource(R.string.inspector_unreadable)
    val roleNotes = mapOf(
        MemoryRole.Uid to stringResource(R.string.inspector_role_uid),
        MemoryRole.Lock to stringResource(R.string.inspector_role_lock),
        MemoryRole.CapabilityContainer to stringResource(R.string.inspector_role_cc),
        MemoryRole.Config to stringResource(R.string.inspector_role_config),
        MemoryRole.SectorTrailer to stringResource(R.string.inspector_role_trailer),
        MemoryRole.Manufacturer to stringResource(R.string.inspector_role_manufacturer),
    )
    return dump.units.map { unit -> row(unit, dump.unitSize, dump.kind, unreadable, roleNotes[unit.role]) }
}

private fun row(unit: MemoryUnit, size: Int, kind: MemoryKind, unreadable: String, note: String?): HexRow {
    val label = if (kind == MemoryKind.Sectors && unit.sector != null) "S%02d B%03d".format(unit.sector, unit.index) else "%03d".format(unit.index)
    val bytes = unit.hex?.let(Hex::decodeOrNull)
    val tone = when {
        bytes == null -> Tone.Negative
        unit.role == MemoryRole.Uid || unit.role == MemoryRole.Manufacturer -> Tone.Accent
        unit.role == MemoryRole.Lock || unit.role == MemoryRole.SectorTrailer || unit.role == MemoryRole.Config -> Tone.Caution
        unit.role == MemoryRole.CapabilityContainer -> Tone.Positive
        else -> Tone.Neutral
    }
    return HexRow(
        label = label,
        hex = bytes?.let { Hex.encode(it, " ") } ?: List(size) { "??" }.joinToString(" "),
        ascii = bytes?.let(HexDump::ascii) ?: ".".repeat(size),
        tone = tone,
        note = if (bytes == null) unreadable else note,
    )
}

@Composable
private fun ClassicPanel(state: InspectorUiState, viewModel: InspectorViewModel) {
    SectionLabel(stringResource(R.string.inspector_classic_title))
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.inspector_classic_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        when {
            !state.classicSupported -> InlineBanner(title = stringResource(R.string.inspector_classic_unsupported), tone = Tone.Caution)
            state.classicReading -> Row(Modifier.padding(16.dp)) { LoadingIndicator(Modifier.size(48.dp)) }
            else -> FilledTonalButton(onClick = viewModel::readClassic, enabled = state.canReadClassic, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.inspector_classic_read))
            }
        }
        when (val result = state.classicResult) {
            is ClassicReadResult.Read -> InlineBanner(title = pluralStringResource(R.plurals.inspector_classic_result, result.sectorsRead, result.sectorsRead, result.sectorsLocked), tone = Tone.Positive)
            is ClassicReadResult.Failed -> InlineBanner(title = stringResource(R.string.inspector_classic_failed, failureText(result.reason)), tone = Tone.Negative)
            null -> Unit
        }
    }
}

@Composable
private fun failureText(failure: ApduFailure): String = stringResource(
    when (failure) {
        ApduFailure.NoTag -> R.string.inspector_apdu_no_tag
        ApduFailure.NotIsoDep -> R.string.inspector_apdu_not_isodep
        ApduFailure.Unsupported -> R.string.inspector_apdu_unsupported
        ApduFailure.TagLost -> R.string.inspector_apdu_tag_lost
        ApduFailure.InvalidCommand -> R.string.inspector_apdu_invalid
        ApduFailure.TooLong -> R.string.inspector_apdu_too_long
        ApduFailure.IoError -> R.string.inspector_apdu_io
    },
)

@Composable
private fun MemoryActions(state: InspectorUiState, onUnlock: () -> Unit, onCopy: () -> Unit, onDismissUnlock: () -> Unit) {
    SectionLabel(stringResource(R.string.inspector_memory_actions))
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.canUnlock) {
            Text(
                stringResource(if (state.unlockUsesKey) R.string.inspector_unlock_key_hint else R.string.inspector_unlock_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            FilledTonalButton(onClick = onUnlock, enabled = !state.unlocking, modifier = Modifier.padding(horizontal = 16.dp)) {
                if (state.unlocking) {
                    LoadingIndicator(Modifier.size(20.dp))
                } else {
                    Icon(FieldIcons.Lock, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(if (state.unlockUsesKey) R.string.inspector_unlock_key else R.string.inspector_unlock))
                }
            }
        }
        state.unlockResult?.let { result ->
            val (tone, text) = unlockMessage(result)
            InlineBanner(title = text, tone = tone, onClick = onDismissUnlock)
        }
        if (state.copyAvailable) {
            FilledTonalButton(onClick = onCopy, modifier = Modifier.padding(horizontal = 16.dp)) {
                Icon(FieldIcons.Layers, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.inspector_clone))
            }
            Text(
                stringResource(R.string.inspector_clone_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun unlockMessage(result: UnlockResult): Pair<Tone, String> = when (result) {
    is UnlockResult.Unlocked -> if (result.newlyReadable > 0) {
        Tone.Positive to pluralStringResource(R.plurals.inspector_unlock_ok, result.newlyReadable, result.newlyReadable)
    } else {
        Tone.Neutral to stringResource(R.string.inspector_unlock_nothing_new)
    }
    UnlockResult.WrongSecret -> Tone.Negative to stringResource(R.string.inspector_unlock_wrong)
    UnlockResult.NothingToUnlock -> Tone.Caution to stringResource(R.string.inspector_unlock_nothing)
    UnlockResult.Unsupported -> Tone.Caution to stringResource(R.string.inspector_unlock_unsupported)
    UnlockResult.NoTag -> Tone.Caution to stringResource(R.string.inspector_unlock_notag)
    is UnlockResult.Failed -> Tone.Negative to stringResource(R.string.inspector_unlock_failed)
}

@Composable
private fun InspectorDialogs(state: InspectorUiState, viewModel: InspectorViewModel, unlockDialog: Boolean, onUnlockDialog: (Boolean) -> Unit) {
    if (unlockDialog && state.canUnlock) {
        val usesKey = state.unlockUsesKey
        var secret by remember { mutableStateOf("") }
        FieldDialog(
            title = stringResource(if (usesKey) R.string.inspector_unlock_key else R.string.inspector_unlock),
            icon = FieldIcons.Lock,
            onDismiss = { onUnlockDialog(false) },
            confirmLabel = stringResource(R.string.inspector_unlock_confirm),
            onConfirm = {
                viewModel.unlock(secret)
                onUnlockDialog(false)
            },
            confirmEnabled = isValidSecret(secret, usesKey),
            dismissLabel = stringResource(R.string.inspector_cancel),
        ) {
            Text(
                stringResource(if (usesKey) R.string.inspector_unlock_key_hint else R.string.inspector_unlock_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FieldTextField(
                value = secret,
                onValueChange = { secret = it },
                label = stringResource(if (usesKey) R.string.inspector_unlock_key_field else R.string.inspector_unlock_field),
                mono = true,
            )
        }
    }

    when (val copy = state.copy) {
        is CopyStage.Ready -> CopyConfirmDialog(copy.plan, onConfirm = viewModel::confirmCopy, onCancel = viewModel::cancelCopy)
        is CopyStage.Armed -> FieldDialog(
            title = stringResource(R.string.inspector_clone_hold_title),
            onDismiss = viewModel::cancelCopy,
            dismissLabel = stringResource(R.string.inspector_cancel),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                LoadingIndicator(Modifier.size(96.dp))
                Text(stringResource(R.string.inspector_clone_hold_body), style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        is CopyStage.Done -> CopyDoneDialog(copy.outcome, onDismiss = viewModel::dismissCopy)
        CopyStage.Idle -> Unit
    }
}

@Composable
private fun CopyConfirmDialog(plan: CopyPlan, onConfirm: () -> Unit, onCancel: () -> Unit) {
    FieldDialog(
        title = stringResource(R.string.inspector_clone_title),
        icon = FieldIcons.Layers,
        onDismiss = onCancel,
        confirmLabel = stringResource(R.string.inspector_clone_confirm),
        onConfirm = onConfirm,
        dismissLabel = stringResource(R.string.inspector_cancel),
    ) {
        Text(
            pluralStringResource(R.plurals.inspector_clone_body, plan.dataPages, plan.dataPages, Format.bytes(plan.dataBytes)),
            style = MaterialTheme.typography.bodyMedium,
        )
        plan.skipped.forEach { skip ->
            Text("•  " + skipText(skip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun skipText(skip: CopySkip): String = when (skip.reason) {
    CopySkipReason.Identity -> stringResource(R.string.inspector_clone_skip_identity)
    CopySkipReason.Configuration -> stringResource(R.string.inspector_clone_skip_config)
    CopySkipReason.Unreadable -> pluralStringResource(R.plurals.inspector_clone_skip_unreadable, skip.count, skip.count)
}

@Composable
private fun CopyDoneDialog(outcome: OperationOutcome, onDismiss: () -> Unit) {
    when (outcome) {
        is OperationOutcome.Success -> {
            val copy = outcome.copy
            val text = when {
                copy == null -> stringResource(R.string.inspector_clone_done_ok_plain)
                outcome.verification == Verification.Partial ->
                    stringResource(R.string.inspector_clone_done_partial, copy.verified, copy.written, copy.failedPages.joinToString(", "))
                else -> pluralStringResource(R.plurals.inspector_clone_done_ok, copy.verified, copy.verified)
            }
            FieldDialog(
                title = stringResource(R.string.inspector_clone_done_title),
                icon = FieldIcons.CheckCircle,
                text = text,
                onDismiss = onDismiss,
                dismissLabel = stringResource(R.string.inspector_close),
            )
        }
        is OperationOutcome.Failure -> FieldDialog(
            title = stringResource(R.string.inspector_clone_failed_title),
            icon = FieldIcons.Error,
            text = Labels.failure(outcome),
            onDismiss = onDismiss,
            dismissLabel = stringResource(R.string.inspector_close),
            destructive = true,
        )
    }
}

private fun isValidSecret(secret: String, usesKey: Boolean): Boolean {
    val size = if (usesKey) 6 else 4
    return secret.split(Regex("[\\s,]+")).filter { it.isNotBlank() }.mapNotNull(Hex::decodeOrNull).any { it.size == size }
}

private fun LazyListScope.apdu(state: InspectorUiState, viewModel: InspectorViewModel) {
    item {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.inspector_apdu_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!state.canSendApdu) InlineBanner(title = stringResource(R.string.inspector_apdu_unavailable), tone = Tone.Caution, icon = FieldIcons.Terminal)
            FieldTextField(
                value = state.command,
                onValueChange = viewModel::setCommand,
                label = stringResource(R.string.inspector_apdu_command),
                error = state.commandError,
                mono = true,
                enabled = state.canSendApdu,
            )
            Text(stringResource(R.string.inspector_apdu_presets), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ApduPreset.entries.forEach { preset ->
                    ChoicePill(preset.label, selected = state.command.replace(" ", "").equals(preset.hex, ignoreCase = true), onClick = { viewModel.setCommand(preset.hex) })
                }
            }
            ApduPreset.entries.firstOrNull { state.command.replace(" ", "").equals(it.hex, ignoreCase = true) }?.let {
                Text(it.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = viewModel::send,
                    enabled = state.canSendApdu && !state.sending && state.command.isNotBlank() && state.commandError == null,
                ) {
                    Icon(FieldIcons.Send, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.inspector_apdu_send))
                }
                OutlinedButton(
                    onClick = viewModel::probe,
                    enabled = state.canSendApdu && !state.sending,
                ) {
                    Icon(FieldIcons.Search, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.inspector_apdu_identify))
                }
            }
        }
    }
    if (state.console.isNotEmpty()) {
        item {
            val context = LocalContext.current
            val logLabel = stringResource(R.string.inspector_apdu_log_label)
            Row(Modifier.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionLabel(stringResource(R.string.inspector_apdu_log), Modifier.weight(1f))
                TextButton(onClick = { Clipboard.copy(context, logLabel, viewModel.consoleText()) }) {
                    Text(stringResource(R.string.inspector_apdu_copy_log))
                }
                TextButton(onClick = viewModel::clearConsole) { Text(stringResource(R.string.inspector_apdu_clear_log)) }
            }
        }
        item {
            Group {
                state.console.forEachIndexed { i, line ->
                    GroupItem(i, state.console.size) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            when (line) {
                                is ConsoleLine.Exchange -> {
                                    val e = line.exchange
                                    MonoBlock(">> " + Format.hexPairs(e.commandHex, " "))
                                    MonoBlock("<< " + Format.hexPairs(e.responseDataHex, " ") + (if (e.responseDataHex.isEmpty()) "" else " ") + "%02X %02X".format(e.sw1, e.sw2))
                                    StatusPill(stringResource(R.string.inspector_apdu_response, e.statusMeaning, e.durationMs.toInt()), tone = if (e.success) Tone.Positive else Tone.Caution)
                                }
                                is ConsoleLine.Failed -> {
                                    MonoBlock(">> " + line.command)
                                    StatusPill(stringResource(R.string.inspector_apdu_failed, line.result.detail ?: failureText(line.result.reason)), tone = Tone.Negative)
                                }
                                is ConsoleLine.Note -> Text(
                                    line.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
