package app.tessera.feature.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.tessera.core.model.NfcAvailability
import app.tessera.core.navigation.DashboardRoute
import app.tessera.core.ui.component.FieldPage
import app.tessera.core.ui.component.Format
import app.tessera.core.ui.component.Group
import app.tessera.core.ui.component.KeyValue
import app.tessera.core.ui.component.GroupItem
import app.tessera.core.ui.component.NfcStatusBanner
import app.tessera.core.ui.component.ScanAnimation
import app.tessera.core.ui.component.SectionLabel
import app.tessera.core.ui.component.SettingRow
import app.tessera.core.ui.component.StatusPill
import app.tessera.core.ui.component.Tone
import app.tessera.core.ui.icon.FieldIcons

/** Where the dashboard can send the owner. */
class DashboardActions(
    val onRead: () -> Unit,
    val onWrite: () -> Unit,
    val onInspect: () -> Unit,
    val onHistory: () -> Unit,
    val onOpenEntry: (Long) -> Unit,
    val onPrivacy: () -> Unit,
)

fun NavGraphBuilder.dashboardScreen(actions: DashboardActions) {
    composable<DashboardRoute> { DashboardScreen(actions) }
}

@Composable
internal fun DashboardScreen(actions: DashboardActions, viewModel: DashboardViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    FieldPage(title = stringResource(R.string.dashboard_title)) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            item { StatusHero(state) }
            item {
                SectionLabel(stringResource(R.string.dashboard_actions))
                Group {
                    val count = if (state.lastTag != null) 3 else 2
                    SettingRow(stringResource(R.string.dashboard_read), index = 0, count = count, summary = stringResource(R.string.dashboard_read_summary), icon = FieldIcons.Nfc, onClick = actions.onRead, trailing = { Chevron() })
                    SettingRow(stringResource(R.string.dashboard_write), index = 1, count = count, summary = stringResource(R.string.dashboard_write_summary), icon = FieldIcons.Edit, onClick = actions.onWrite, trailing = { Chevron() })
                    if (state.lastTag != null) {
                        SettingRow(stringResource(R.string.dashboard_inspect), index = 2, count = count, summary = stringResource(R.string.dashboard_inspect_summary), icon = FieldIcons.Memory, onClick = actions.onInspect, trailing = { Chevron() })
                    }
                }
            }
            state.lastTag?.let { tag ->
                item {
                    SectionLabel(stringResource(R.string.dashboard_last_tag))
                    Group {
                        val records = tag.ndef?.message?.records?.size
                        SettingRow(
                            title = tag.identification.chipName ?: tag.identification.family.label,
                            summary = if (records != null) {
                                pluralStringResource(R.plurals.dashboard_last_tag_records, records, records, Format.time(tag.scannedAt))
                            } else {
                                stringResource(R.string.dashboard_last_tag_no_ndef, Format.time(tag.scannedAt))
                            },
                            icon = FieldIcons.Tag,
                            index = 0,
                            count = 1,
                            onClick = actions.onInspect,
                            trailing = { Chevron() },
                        )
                    }
                }
            }
            if (state.recent.isNotEmpty()) {
                item {
                    SectionLabel(stringResource(R.string.dashboard_recent))
                    Group {
                        val count = state.recent.size + 1
                        state.recent.forEachIndexed { i, entry ->
                            SettingRow(
                                title = entry.chipName ?: entry.family.label,
                                summary = Format.dateTime(entry.scannedAt) + (if (entry.recordTypes.isEmpty()) "" else " · " + entry.recordTypes.joinToString(", ")),
                                icon = FieldIcons.History,
                                index = i,
                                count = count,
                                onClick = { actions.onOpenEntry(entry.id) },
                            )
                        }
                        SettingRow(stringResource(R.string.dashboard_see_all, state.historyCount), index = count - 1, count = count, onClick = actions.onHistory, trailing = { Chevron() })
                    }
                }
            }
            item { PrivacySummary(state, actions.onPrivacy) }
            item { DeviceSummary(state) }
        }
    }
}

@Composable
private fun Chevron() = Icon(FieldIcons.ChevronRight, contentDescription = null)

@Composable
private fun StatusHero(state: DashboardUiState) {
    val availability = state.status?.availability
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (availability != null && availability != NfcAvailability.Enabled) {
            NfcStatusBanner(availability)
        } else {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    ScanAnimation(listening = state.status?.listening == true, size = 96.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.dashboard_ready), style = MaterialTheme.typography.titleLarge)
                        Text(
                            stringResource(if (state.status?.listening == true) R.string.dashboard_ready_body else R.string.dashboard_paused),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacySummary(state: DashboardUiState, onPrivacy: () -> Unit) {
    SectionLabel(stringResource(R.string.dashboard_privacy))
    Group {
        val internet = state.hasInternetPermission
        SettingRow(
            title = stringResource(
                when (internet) {
                    null -> R.string.dashboard_checking
                    false -> R.string.dashboard_offline
                    true -> R.string.dashboard_online
                },
            ),
            summary = when (internet) {
                null -> null
                false -> stringResource(R.string.dashboard_offline_summary)
                true -> stringResource(R.string.dashboard_online_summary)
            },
            icon = if (internet == true) FieldIcons.Warning else FieldIcons.CloudOff,
            index = 0,
            count = 2,
            onClick = onPrivacy,
            trailing = { Chevron() },
        )
        SettingRow(
            title = stringResource(
                when {
                    state.settings.privateMode -> R.string.dashboard_private_on
                    state.settings.historyEnabled -> R.string.dashboard_history_on
                    else -> R.string.dashboard_history_off
                },
            ),
            icon = FieldIcons.Shield,
            index = 1,
            count = 2,
            onClick = onPrivacy,
            trailing = { Chevron() },
        )
    }
}

@Composable
private fun DeviceSummary(state: DashboardUiState) {
    val caps = state.capabilities ?: return
    SectionLabel(stringResource(R.string.dashboard_device))
    val supported = stringResource(R.string.dashboard_supported)
    val notSupported = stringResource(R.string.dashboard_not_supported)
    val rows = buildList<@Composable () -> Unit> {
        add { KeyValue("Android", stringResource(R.string.dashboard_android, caps.androidRelease, caps.sdkInt)) }
        add { CapabilityRow(stringResource(R.string.dashboard_hce), caps.hostCardEmulation, supported, notSupported) }
        add { CapabilityRow(stringResource(R.string.dashboard_classic), caps.mifareClassic, supported, notSupported) }
        caps.secureNfcSupported?.let { secure ->
            add {
                val value = when {
                    !secure -> notSupported
                    caps.secureNfcEnabled == true -> stringResource(R.string.dashboard_on)
                    else -> stringResource(R.string.dashboard_off_short)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.dashboard_secure_nfc), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    StatusPill(value, tone = if (secure && caps.secureNfcEnabled == true) Tone.Positive else Tone.Neutral)
                }
            }
        }
    }
    Group { rows.forEachIndexed { i, row -> GroupItem(i, rows.size) { row() } } }
}

@Composable
private fun CapabilityRow(label: String, supported: Boolean, yes: String, no: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        StatusPill(if (supported) yes else no, tone = if (supported) Tone.Positive else Tone.Neutral, icon = if (supported) FieldIcons.Check else null)
    }
}
