package app.tessera.feature.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import app.tessera.core.model.AccentPalette
import app.tessera.core.model.Retention
import app.tessera.core.model.ThemeMode
import app.tessera.core.navigation.SettingsPage
import app.tessera.core.navigation.SettingsPageRoute
import app.tessera.core.navigation.SettingsRoute
import app.tessera.core.ui.component.ChoicePill
import app.tessera.core.ui.component.FieldDialog
import app.tessera.core.ui.component.FieldPage
import app.tessera.core.ui.component.Format
import app.tessera.core.ui.component.Group
import app.tessera.core.ui.component.GroupHint
import app.tessera.core.ui.component.GroupItem
import app.tessera.core.ui.component.InlineBanner
import app.tessera.core.ui.component.KeyValue
import app.tessera.core.ui.component.SectionLabel
import app.tessera.core.ui.component.SettingRow
import app.tessera.core.ui.component.StatusPill
import app.tessera.core.ui.component.SwitchRow
import app.tessera.core.ui.component.Tone
import app.tessera.core.ui.icon.FieldIcons

fun NavGraphBuilder.settingsScreens(onOpenPage: (SettingsPage) -> Unit, onBack: () -> Unit) {
    composable<SettingsRoute> { SettingsHome(onOpenPage) }
    composable<SettingsPageRoute> { entry ->
        SettingsPageScreen(entry.toRoute<SettingsPageRoute>().page, onOpenPage, onBack)
    }
}

@Composable
internal fun SettingsHome(onOpenPage: (SettingsPage) -> Unit) {
    FieldPage(title = stringResource(R.string.settings_title)) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp)) {
            item {
                val pages = listOf(
                    Triple(SettingsPage.Appearance, R.string.settings_appearance to R.string.settings_appearance_summary, FieldIcons.Palette),
                    Triple(SettingsPage.Scanning, R.string.settings_scanning to R.string.settings_scanning_summary, FieldIcons.Nfc),
                    Triple(SettingsPage.History, R.string.settings_history to R.string.settings_history_summary, FieldIcons.Storage),
                    Triple(SettingsPage.Privacy, R.string.settings_privacy to R.string.settings_privacy_summary, FieldIcons.Shield),
                    Triple(SettingsPage.About, R.string.settings_about to R.string.settings_about_summary, FieldIcons.Info),
                )
                Group {
                    pages.forEachIndexed { i, (page, text, icon) ->
                        SettingRow(
                            title = stringResource(text.first),
                            summary = stringResource(text.second),
                            icon = icon,
                            index = i,
                            count = pages.size,
                            onClick = { onOpenPage(page) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsPageScreen(
    page: SettingsPage,
    onOpenPage: (SettingsPage) -> Unit,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(page) {
        if (page == SettingsPage.Privacy) viewModel.refreshReport()
        onPauseOrDispose { }
    }
    val title = stringResource(
        when (page) {
            SettingsPage.Appearance -> R.string.settings_appearance
            SettingsPage.Scanning -> R.string.settings_scanning
            SettingsPage.History -> R.string.settings_history
            SettingsPage.Privacy -> R.string.settings_privacy
            SettingsPage.PrivacyPolicy -> R.string.privacy_policy
            SettingsPage.Dependencies -> R.string.dependencies_title
            SettingsPage.About -> R.string.settings_about
        },
    )
    FieldPage(title = title, onBack = onBack) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            when (page) {
                SettingsPage.Appearance -> appearance(state, viewModel)
                SettingsPage.Scanning -> scanning(state, viewModel)
                SettingsPage.History -> history(state, viewModel)
                SettingsPage.Privacy -> privacy(state, onOpenPage)
                SettingsPage.PrivacyPolicy -> policy(state.policy)
                SettingsPage.Dependencies -> dependencies(state)
                SettingsPage.About -> about(onOpenPage)
            }
        }
    }
    if (state.confirmClear) {
        FieldDialog(
            title = stringResource(R.string.history_clear_title),
            text = stringResource(R.string.history_clear_body),
            icon = FieldIcons.Delete,
            confirmLabel = stringResource(R.string.history_clear_confirm),
            onConfirm = viewModel::clearHistory,
            dismissLabel = stringResource(R.string.history_cancel),
            onDismiss = viewModel::dismissClear,
            destructive = true,
        )
    }
}

private fun LazyListScope.appearance(state: SettingsUiState, viewModel: SettingsViewModel) {
    val s = state.settings
    item {
        SectionLabel(stringResource(R.string.appearance_theme))
        Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                ChoicePill(
                    label = stringResource(
                        when (mode) {
                            ThemeMode.System -> R.string.appearance_system
                            ThemeMode.Light -> R.string.appearance_light
                            ThemeMode.Dark -> R.string.appearance_dark
                        },
                    ),
                    selected = s.themeMode == mode,
                    onClick = { viewModel.setThemeMode(mode) },
                )
            }
        }
        Spacer(Modifier.size(16.dp))
        Group {
            val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            SwitchRow(
                title = stringResource(R.string.appearance_dynamic),
                summary = stringResource(if (dynamicAvailable) R.string.appearance_dynamic_summary else R.string.appearance_dynamic_unavailable),
                icon = FieldIcons.Palette,
                checked = s.dynamicColor && dynamicAvailable,
                onCheckedChange = viewModel::setDynamicColor,
                enabled = dynamicAvailable,
                index = 0,
                count = 2,
            )
            SwitchRow(
                title = stringResource(R.string.appearance_black),
                summary = stringResource(R.string.appearance_black_summary),
                icon = FieldIcons.DarkMode,
                checked = s.blackTheme,
                onCheckedChange = viewModel::setBlackTheme,
                index = 1,
                count = 2,
            )
        }
    }
    item {
        SectionLabel(stringResource(R.string.appearance_palette))
        Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentPalette.entries.forEach { palette ->
                ChoicePill(
                    label = paletteName(palette),
                    selected = s.palette == palette,
                    onClick = { viewModel.setPalette(palette) },
                    modifier = Modifier,
                )
            }
        }
        Row(Modifier.padding(horizontal = 32.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccentPalette.entries.forEach { palette ->
                Box(Modifier.size(24.dp).clip(CircleShape).background(Color.hsl(palette.hue, 0.55f * palette.chroma, 0.45f)))
            }
        }
        GroupHint(stringResource(R.string.appearance_palette_hint))
    }
}

@Composable
private fun paletteName(palette: AccentPalette): String = stringResource(
    when (palette) {
        AccentPalette.Iris -> R.string.palette_iris
        AccentPalette.Lagoon -> R.string.palette_lagoon
        AccentPalette.Moss -> R.string.palette_moss
        AccentPalette.Dusk -> R.string.palette_dusk
        AccentPalette.Slate -> R.string.palette_slate
        AccentPalette.Ember -> R.string.palette_ember
    },
)

private fun LazyListScope.scanning(state: SettingsUiState, viewModel: SettingsViewModel) {
    val s = state.settings
    item {
        Spacer(Modifier.size(8.dp))
        Group {
            SwitchRow(stringResource(R.string.scanning_read_memory), s.readMemory, viewModel::setReadMemory, 0, 5, summary = stringResource(R.string.scanning_read_memory_summary), icon = FieldIcons.Memory)
            SwitchRow(stringResource(R.string.scanning_sounds), s.systemSounds, viewModel::setSystemSounds, 1, 5, summary = stringResource(R.string.scanning_sounds_summary), icon = FieldIcons.VolumeUp)
            SwitchRow(stringResource(R.string.scanning_haptics), s.haptics, viewModel::setHaptics, 2, 5, summary = stringResource(R.string.scanning_haptics_summary), icon = FieldIcons.Vibration)
            SwitchRow(stringResource(R.string.scanning_mask), s.maskIdentifiers, viewModel::setMaskIdentifiers, 3, 5, summary = stringResource(R.string.scanning_mask_summary), icon = FieldIcons.VisibilityOff)
            SwitchRow(stringResource(R.string.scanning_secure), s.secureScreen, viewModel::setSecureScreen, 4, 5, summary = stringResource(R.string.scanning_secure_summary), icon = FieldIcons.Lock)
        }
    }
}

@Composable
private fun retentionName(retention: Retention): String = stringResource(
    when (retention) {
        Retention.OneDay -> R.string.history_retention_day
        Retention.OneWeek -> R.string.history_retention_week
        Retention.OneMonth -> R.string.history_retention_month
        Retention.ThreeMonths -> R.string.history_retention_quarter
        Retention.Forever -> R.string.history_retention_forever
    },
)

private fun LazyListScope.history(state: SettingsUiState, viewModel: SettingsViewModel) {
    val s = state.settings
    item {
        Spacer(Modifier.size(8.dp))
        Group {
            SwitchRow(stringResource(R.string.history_private), s.privateMode, viewModel::setPrivateMode, 0, 1, summary = stringResource(R.string.history_private_summary), icon = FieldIcons.Shield)
        }
        Spacer(Modifier.size(16.dp))
        Group {
            val enabled = s.historyEnabled && !s.privateMode
            SwitchRow(stringResource(R.string.history_enabled), s.historyEnabled, viewModel::setHistoryEnabled, 0, 3, summary = stringResource(R.string.history_enabled_summary), icon = FieldIcons.History, enabled = !s.privateMode)
            SwitchRow(stringResource(R.string.history_identifiers), s.storeIdentifiers, viewModel::setStoreIdentifiers, 1, 3, summary = stringResource(R.string.history_identifiers_summary), icon = FieldIcons.Tag, enabled = enabled)
            SwitchRow(stringResource(R.string.history_contents), s.storeContents, viewModel::setStoreContents, 2, 3, summary = stringResource(R.string.history_contents_summary), icon = FieldIcons.Description, enabled = enabled)
        }
        GroupHint(stringResource(R.string.history_storage_hint))
    }
    item {
        SectionLabel(stringResource(R.string.history_retention))
        Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Retention.entries.forEach { r -> ChoicePill(retentionName(r), s.retention == r, { viewModel.setRetention(r) }) }
        }
    }
    item {
        Spacer(Modifier.size(24.dp))
        val storage = state.report?.storage
        Group {
            SettingRow(
                title = stringResource(R.string.history_clear),
                summary = storage?.let { pluralStringResource(R.plurals.history_clear_summary, it.historyEntries, it.historyEntries, Format.size(it.databaseBytes)) },
                icon = FieldIcons.Delete,
                titleColor = MaterialTheme.colorScheme.error,
                index = 0,
                count = 1,
                onClick = viewModel::askClear,
            )
        }
        if (state.cleared) {
            InlineBanner(stringResource(R.string.history_cleared), tone = Tone.Positive, modifier = Modifier.padding(16.dp))
        }
    }
}

private fun LazyListScope.privacy(state: SettingsUiState, onOpenPage: (SettingsPage) -> Unit) {
    val report = state.report ?: return
    item {
        SectionLabel(stringResource(R.string.privacy_network))
        Group {
            SettingRow(
                title = stringResource(if (report.hasInternetPermission) R.string.privacy_online else R.string.privacy_offline),
                summary = stringResource(if (report.hasInternetPermission) R.string.privacy_online_summary else R.string.privacy_offline_summary),
                icon = if (report.hasInternetPermission) FieldIcons.Warning else FieldIcons.CloudOff,
                index = 0,
                count = 2,
                trailing = { StatusPill(if (report.hasInternetPermission) "INTERNET" else "Offline", tone = if (report.hasInternetPermission) Tone.Negative else Tone.Positive) },
            )
            SettingRow(
                title = stringResource(if (report.hasNetworkStatePermission) R.string.privacy_network_state_present else R.string.privacy_network_state_absent),
                summary = if (report.hasNetworkStatePermission) null else stringResource(R.string.privacy_network_state_absent_summary),
                icon = FieldIcons.Airplane,
                index = 1,
                count = 2,
            )
        }
    }
    item {
        SectionLabel(stringResource(R.string.privacy_trackers))
        val audit = report.audit
        Group {
            when {
                audit == null -> SettingRow(stringResource(R.string.privacy_trackers_unknown), 0, 2, summary = stringResource(R.string.privacy_trackers_unknown_summary), icon = FieldIcons.Warning)
                audit.violations.isEmpty() -> SettingRow(
                    stringResource(R.string.privacy_trackers_none),
                    0,
                    2,
                    summary = pluralStringResource(R.plurals.privacy_trackers_none_summary, audit.dependencies.size, audit.dependencies.size, audit.rulesChecked),
                    icon = FieldIcons.CheckCircle,
                )
                else -> SettingRow(
                    pluralStringResource(R.plurals.privacy_trackers_found, audit.violations.size, audit.violations.size),
                    0,
                    2,
                    summary = audit.violations.joinToString("\n"),
                    icon = FieldIcons.Error,
                    titleColor = MaterialTheme.colorScheme.error,
                )
            }
            SettingRow(stringResource(R.string.privacy_see_dependencies), 1, 2, icon = FieldIcons.Extension, onClick = { onOpenPage(SettingsPage.Dependencies) }, trailing = { Icon(FieldIcons.ChevronRight, contentDescription = null) })
        }
    }
    item {
        SectionLabel(stringResource(R.string.privacy_permissions))
        Group {
            report.permissions.forEachIndexed { i, permission ->
                val (title, explanation) = when {
                    permission.name == "android.permission.NFC" ->
                        stringResource(R.string.privacy_permission_nfc_title) to stringResource(R.string.privacy_permission_nfc)
                    permission.name.endsWith("DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") ->
                        stringResource(R.string.privacy_permission_receiver_title) to stringResource(R.string.privacy_permission_receiver)
                    else -> permission.name.substringAfterLast('.') to stringResource(R.string.privacy_permission_other)
                }
                SettingRow(
                    title = title,
                    // The exact name as Android reports it, so the line can be checked.
                    summary = explanation + "\n" + permission.name,
                    index = i,
                    count = report.permissions.size,
                    trailing = {
                        StatusPill(
                            stringResource(if (permission.granted) R.string.privacy_permission_granted else R.string.privacy_permission_denied),
                            tone = if (permission.granted) Tone.Neutral else Tone.Caution,
                        )
                    },
                )
            }
        }
    }
    item {
        SectionLabel(stringResource(R.string.privacy_storage))
        val storage = report.storage
        val s = state.settings
        val on = stringResource(R.string.privacy_on)
        val off = stringResource(R.string.privacy_off)
        val rows = listOf(
            stringResource(R.string.privacy_history_entries) to pluralStringResource(R.plurals.privacy_history_entries_value, storage.historyEntries, storage.historyEntries, Format.size(storage.databaseBytes)),
            stringResource(R.string.privacy_settings_file) to if (storage.settingsBytes > 0) Format.size(storage.settingsBytes) else stringResource(R.string.privacy_settings_defaults),
            stringResource(R.string.privacy_key) to stringResource(if (storage.encryptionKeyPresent) R.string.privacy_key_present else R.string.privacy_key_absent),
            stringResource(R.string.privacy_retention) to retentionName(s.retention),
            stringResource(R.string.privacy_private_mode) to if (s.privateMode) on else off,
            stringResource(R.string.privacy_backup) to stringResource(R.string.privacy_backup_value),
        )
        Group { rows.forEachIndexed { i, (k, v) -> GroupItem(i, rows.size) { KeyValue(k, v) } } }
    }
    item {
        Spacer(Modifier.size(16.dp))
        Group {
            SettingRow(stringResource(R.string.privacy_manage_history), 0, 2, icon = FieldIcons.Storage, onClick = { onOpenPage(SettingsPage.History) }, trailing = { Icon(FieldIcons.ChevronRight, contentDescription = null) })
            SettingRow(
                stringResource(R.string.privacy_policy),
                1,
                2,
                summary = stringResource(R.string.privacy_policy_summary),
                icon = FieldIcons.Description,
                onClick = { onOpenPage(SettingsPage.PrivacyPolicy) },
                trailing = { Icon(FieldIcons.ChevronRight, contentDescription = null) },
            )
        }
    }
}

private fun LazyListScope.policy(text: String?) {
    if (text == null) {
        item { GroupHint(stringResource(R.string.policy_missing)) }
        return
    }
    items(Markdown.blocks(text)) { block -> MarkdownBlock(block) }
}

private fun LazyListScope.dependencies(state: SettingsUiState) {
    val audit = state.report?.audit
    item { GroupHint(stringResource(R.string.dependencies_summary), Modifier.padding(bottom = 16.dp)) }
    if (audit == null) {
        item { GroupHint(stringResource(R.string.dependencies_none)) }
        return
    }
    item {
        Group {
            audit.dependencies.forEachIndexed { i, dependency ->
                GroupItem(i, audit.dependencies.size) {
                    Text(dependency, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
        }
    }
}

private fun LazyListScope.about(onOpenPage: (SettingsPage) -> Unit) {
    item {
        val context = LocalContext.current
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        val rows = listOf(
            stringResource(R.string.about_version) to version,
            stringResource(R.string.about_package) to context.packageName,
            stringResource(R.string.about_licence) to stringResource(R.string.about_licence_value),
            stringResource(R.string.about_purpose) to stringResource(R.string.about_purpose_value),
            stringResource(R.string.about_design) to stringResource(R.string.about_design_value),
        )
        Spacer(Modifier.size(8.dp))
        Group { rows.forEachIndexed { i, (k, v) -> GroupItem(i, rows.size) { KeyValue(k, v) } } }
        Spacer(Modifier.size(16.dp))
        Group {
            SettingRow(stringResource(R.string.privacy_policy), 0, 2, icon = FieldIcons.Description, onClick = { onOpenPage(SettingsPage.PrivacyPolicy) }, trailing = { Icon(FieldIcons.ChevronRight, contentDescription = null) })
            SettingRow(stringResource(R.string.dependencies_title), 1, 2, icon = FieldIcons.Extension, onClick = { onOpenPage(SettingsPage.Dependencies) }, trailing = { Icon(FieldIcons.ChevronRight, contentDescription = null) })
        }
    }
}

@Composable
private fun MarkdownBlock(block: Markdown.Block) {
    val modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
    when (block) {
        is Markdown.Block.Heading -> Text(
            block.text,
            style = when (block.level) {
                1 -> MaterialTheme.typography.headlineSmall
                2 -> MaterialTheme.typography.titleLarge
                else -> MaterialTheme.typography.titleMedium
            },
            color = if (block.level == 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
            modifier = modifier.padding(top = 20.dp, bottom = 8.dp),
        )
        is Markdown.Block.Paragraph -> Text(block.text, style = MaterialTheme.typography.bodyLarge, modifier = modifier.padding(vertical = 6.dp))
        is Markdown.Block.Bullet -> Row(modifier.padding(start = 8.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.Top) {
            Text("•", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(10.dp))
            Column { Text(block.text, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}
