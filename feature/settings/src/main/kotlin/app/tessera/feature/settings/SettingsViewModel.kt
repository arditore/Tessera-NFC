package app.tessera.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tessera.core.domain.repository.HistoryRepository
import app.tessera.core.domain.repository.PrivacyRepository
import app.tessera.core.domain.repository.SettingsRepository
import app.tessera.core.domain.usecase.PruneHistoryUseCase
import app.tessera.core.domain.usecase.UpdateHistoryPolicyUseCase
import app.tessera.core.model.AccentPalette
import app.tessera.core.model.AppSettings
import app.tessera.core.model.PrivacyReport
import app.tessera.core.model.Retention
import app.tessera.core.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val report: PrivacyReport? = null,
    val policy: String? = null,
    val confirmClear: Boolean = false,
    val cleared: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val history: HistoryRepository,
    private val privacy: PrivacyRepository,
    private val policy: UpdateHistoryPolicyUseCase,
    private val prune: PruneHistoryUseCase,
) : ViewModel() {

    private val local = MutableStateFlow(SettingsUiState())

    val state: StateFlow<SettingsUiState> = combine(settingsRepository.settings, local) { s, l -> l.copy(settings = s) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    init {
        refreshReport()
        viewModelScope.launch { local.update { it.copy(policy = privacy.policyText()) } }
        // The report counts entries and bytes: keep it in step with the history.
        viewModelScope.launch { history.count().collect { refreshReport() } }
    }

    fun refreshReport() {
        viewModelScope.launch { local.update { it.copy(report = privacy.report()) } }
    }

    private fun edit(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun setThemeMode(mode: ThemeMode) = edit { it.copy(themeMode = mode) }
    fun setDynamicColor(on: Boolean) = edit { it.copy(dynamicColor = on) }
    fun setPalette(palette: AccentPalette) = edit { it.copy(palette = palette) }
    fun setBlackTheme(on: Boolean) = edit { it.copy(blackTheme = on) }
    fun setReadMemory(on: Boolean) = edit { it.copy(readMemory = on) }
    fun setSystemSounds(on: Boolean) = edit { it.copy(systemSounds = on) }
    fun setHaptics(on: Boolean) = edit { it.copy(haptics = on) }
    fun setMaskIdentifiers(on: Boolean) = edit { it.copy(maskIdentifiers = on) }
    fun setSecureScreen(on: Boolean) = edit { it.copy(secureScreen = on) }
    fun setPrivateMode(on: Boolean) = edit { it.copy(privateMode = on) }

    fun setRetention(retention: Retention) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(retention = retention) }
            prune()
            refreshReport()
        }
    }

    fun setHistoryEnabled(on: Boolean) {
        viewModelScope.launch { policy.setHistoryEnabled(on) }
    }

    /** Turning either off also removes what was kept so far, not only what comes next. */
    fun setStoreIdentifiers(on: Boolean) {
        viewModelScope.launch {
            policy.setStoreIdentifiers(on)
            refreshReport()
        }
    }

    fun setStoreContents(on: Boolean) {
        viewModelScope.launch {
            policy.setStoreContents(on)
            refreshReport()
        }
    }

    fun askClear() = local.update { it.copy(confirmClear = true) }
    fun dismissClear() = local.update { it.copy(confirmClear = false) }

    fun clearHistory() {
        local.update { it.copy(confirmClear = false) }
        viewModelScope.launch {
            history.clear()
            local.update { it.copy(cleared = true) }
            refreshReport()
        }
    }
}
