package app.tessera.feature.history

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.tessera.core.model.HistoryEntry
import app.tessera.core.model.ScanKind
import app.tessera.core.navigation.HistoryDetailRoute
import app.tessera.core.navigation.HistoryRoute
import app.tessera.core.ui.component.BadgeShapes
import app.tessera.core.ui.component.ChoicePill
import app.tessera.core.ui.component.EmptyState
import app.tessera.core.ui.component.FieldDialog
import app.tessera.core.ui.component.FieldPage
import app.tessera.core.ui.component.Format
import app.tessera.core.ui.component.Group
import app.tessera.core.ui.component.GroupHint
import app.tessera.core.ui.component.GroupItem
import app.tessera.core.ui.component.IconBadge
import app.tessera.core.ui.component.InlineBanner
import app.tessera.core.ui.component.KeyValue
import app.tessera.core.ui.component.RecordList
import app.tessera.core.ui.component.SearchField
import app.tessera.core.ui.component.SectionLabel
import app.tessera.core.ui.component.SettingRow
import app.tessera.core.ui.component.StatusPill
import app.tessera.core.ui.component.Tone
import app.tessera.core.ui.icon.FieldIcons

fun NavGraphBuilder.historyScreens(onOpenEntry: (Long) -> Unit, onInspect: (Long) -> Unit, onOpenWriter: () -> Unit, onBack: () -> Unit) {
    composable<HistoryRoute> { HistoryScreen(onOpenEntry) }
    composable<HistoryDetailRoute> { HistoryDetailScreen(onBack = onBack, onInspect = onInspect, onOpenWriter = onOpenWriter) }
}

@Composable
internal fun HistoryScreen(onOpenEntry: (Long) -> Unit, viewModel: HistoryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    FieldPage(
        title = stringResource(R.string.history_title),
        actions = {
            if (state.totalCount > 0) {
                IconButton(onClick = viewModel::askClear) {
                    Icon(FieldIcons.Delete, contentDescription = stringResource(R.string.history_clear))
                }
            }
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when {
                        state.settings.privateMode -> InlineBanner(stringResource(R.string.history_private_title), body = stringResource(R.string.history_private_body), tone = Tone.Accent, icon = FieldIcons.Shield)
                        !state.settings.historyEnabled -> InlineBanner(stringResource(R.string.history_off_title), body = stringResource(R.string.history_off_body), tone = Tone.Caution, icon = FieldIcons.History)
                    }
                    if (state.totalCount > 0) {
                        SearchField(state.query.text, viewModel::setText, stringResource(R.string.history_search))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoicePill(stringResource(R.string.history_all), state.query.technology == null, { viewModel.setTechnology(null) })
                            state.technologies.forEach { tech ->
                                ChoicePill(tech.shortName, state.query.technology == tech, { viewModel.setTechnology(if (state.query.technology == tech) null else tech) })
                            }
                        }
                    }
                }
            }
            when {
                state.loading -> Unit
                state.totalCount == 0 -> item {
                    EmptyState(FieldIcons.History, stringResource(R.string.history_empty_title), body = stringResource(R.string.history_empty_body), polygon = BadgeShapes.history)
                }
                state.entries.isEmpty() -> item {
                    EmptyState(FieldIcons.Search, stringResource(R.string.history_no_match_title), body = stringResource(R.string.history_no_match_body))
                }
                else -> {
                    state.entries.groupBy { Format.day(context, it.scannedAt) }.forEach { (day, entries) ->
                        item(key = day) {
                            SectionLabel(day)
                            Group {
                                entries.forEachIndexed { i, entry ->
                                    GroupItem(i, entries.size, onClick = { onOpenEntry(entry.id) }) { EntryRow(entry) }
                                }
                            }
                        }
                    }
                    if (!state.settings.storeContents && !state.settings.storeIdentifiers) {
                        item { GroupHint(stringResource(R.string.history_metadata_only), Modifier.padding(top = 8.dp)) }
                    }
                }
            }
        }
    }
    if (state.confirmClear) {
        FieldDialog(
            title = stringResource(R.string.history_clear_title),
            text = stringResource(R.string.history_clear_body),
            icon = FieldIcons.Delete,
            confirmLabel = stringResource(R.string.history_clear_confirm),
            onConfirm = viewModel::clear,
            dismissLabel = stringResource(R.string.history_cancel),
            onDismiss = viewModel::dismissClear,
            destructive = true,
        )
    }
}

@Composable
private fun kindLabel(kind: ScanKind): String = stringResource(
    when (kind) {
        ScanKind.Read -> R.string.history_kind_read
        ScanKind.Write -> R.string.history_kind_write
        ScanKind.Erase -> R.string.history_kind_erase
        ScanKind.Format -> R.string.history_kind_format
    },
)

@Composable
private fun EntryRow(entry: HistoryEntry) {
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(if (entry.kind == ScanKind.Read) FieldIcons.Nfc else FieldIcons.Edit)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.chipName ?: entry.family.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(
                    Format.time(entry.scannedAt),
                    if (entry.recordCount > 0) pluralStringResource(R.plurals.history_records, entry.recordCount, entry.recordCount) else stringResource(R.string.history_no_ndef),
                ).plus(entry.recordTypes).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        StatusPill(kindLabel(entry.kind), tone = if (entry.kind == ScanKind.Read) Tone.Neutral else Tone.Accent)
    }
}

@Composable
internal fun HistoryDetailScreen(
    onBack: () -> Unit,
    onInspect: (Long) -> Unit,
    onOpenWriter: () -> Unit,
    viewModel: HistoryDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }
    val entry = state.entry
    FieldPage(
        title = entry?.let { it.chipName ?: it.family.label } ?: stringResource(R.string.history_detail_title),
        subtitle = entry?.let { Format.dateTime(it.scannedAt) },
        onBack = onBack,
        actions = {
            if (entry != null) {
                IconButton(onClick = viewModel::askDelete) {
                    Icon(FieldIcons.Delete, contentDescription = stringResource(R.string.history_detail_delete))
                }
            }
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            if (!state.loading && entry == null) {
                item { EmptyState(FieldIcons.History, stringResource(R.string.history_detail_missing)) }
            }
            if (entry != null) {
                item {
                    val yes = stringResource(R.string.history_detail_yes)
                    val no = stringResource(R.string.history_detail_no)
                    val rows = buildList {
                        add(stringResource(R.string.history_detail_when) to Format.dateTime(entry.scannedAt))
                        add(stringResource(R.string.history_detail_kind) to kindLabel(entry.kind))
                        add(stringResource(R.string.history_detail_type) to entry.family.label)
                        entry.chipName?.let { add(stringResource(R.string.history_detail_chip) to it) }
                        add(stringResource(R.string.history_detail_techs) to entry.technologies.joinToString(", ") { it.shortName })
                        if (entry.capacity != null) {
                            add(stringResource(R.string.history_detail_size) to stringResource(R.string.history_detail_size_value, Format.bytes(entry.ndefBytes ?: 0), Format.bytes(entry.capacity ?: 0)))
                        }
                        entry.writable?.let { add(stringResource(R.string.history_detail_writable) to if (it) yes else no) }
                    }
                    SectionLabel(stringResource(R.string.history_detail_title))
                    Group {
                        val uid = entry.uidHex
                        val count = rows.size + if (uid != null) 1 else 0
                        rows.forEachIndexed { i, (k, v) -> GroupItem(i, count) { KeyValue(k, v) } }
                        if (uid != null) {
                            GroupItem(rows.size, count) {
                                KeyValue(stringResource(R.string.history_detail_uid), Format.hexPairs(uid), mono = true, copyable = true, masked = state.settings.maskIdentifiers)
                            }
                        }
                    }
                }
                item {
                    val records = entry.snapshot?.ndef?.message?.records.orEmpty()
                    SectionLabel(stringResource(R.string.history_detail_records))
                    when {
                        entry.contentUnreadable -> InlineBanner(stringResource(R.string.history_detail_unreadable), tone = Tone.Caution, icon = FieldIcons.Lock, modifier = Modifier.padding(horizontal = 16.dp))
                        entry.snapshot == null -> GroupHint(stringResource(R.string.history_detail_not_kept))
                        records.isNotEmpty() -> RecordList(records)
                    }
                }
                if (entry.snapshot != null) {
                    item {
                        Spacer(Modifier.padding(top = 16.dp))
                        Group {
                            val canCopy = !entry.snapshot?.ndef?.message?.records.isNullOrEmpty()
                            val count = if (canCopy) 2 else 1
                            SettingRow(stringResource(R.string.history_detail_inspect), index = 0, count = count, icon = FieldIcons.Memory, onClick = { onInspect(entry.id) })
                            if (canCopy) {
                                SettingRow(
                                    stringResource(R.string.history_detail_copy),
                                    index = 1,
                                    count = count,
                                    icon = FieldIcons.Layers,
                                    onClick = { if (viewModel.copyToWriter()) onOpenWriter() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (state.confirmDelete) {
        FieldDialog(
            title = stringResource(R.string.history_detail_delete_title),
            text = stringResource(R.string.history_detail_delete_body),
            icon = FieldIcons.Delete,
            confirmLabel = stringResource(R.string.history_detail_delete),
            onConfirm = viewModel::delete,
            dismissLabel = stringResource(R.string.history_cancel),
            onDismiss = viewModel::dismissDelete,
            destructive = true,
        )
    }
}
