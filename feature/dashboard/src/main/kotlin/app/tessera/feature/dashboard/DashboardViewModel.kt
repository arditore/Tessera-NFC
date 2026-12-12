package app.tessera.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tessera.core.domain.repository.HistoryRepository
import app.tessera.core.domain.repository.NfcRepository
import app.tessera.core.domain.repository.PrivacyRepository
import app.tessera.core.domain.repository.SettingsRepository
import app.tessera.core.model.AppSettings
import app.tessera.core.model.DeviceCapabilities
import app.tessera.core.model.HistoryEntry
import app.tessera.core.model.NfcStatus
import app.tessera.core.model.TagSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

data class DashboardUiState(
    val status: NfcStatus? = null,
    val lastTag: TagSnapshot? = null,
    val recent: List<HistoryEntry> = emptyList(),
    val historyCount: Int = 0,
    val settings: AppSettings = AppSettings(),
    val capabilities: DeviceCapabilities? = null,
    /** From the package manager, not assumed: null until it has been asked. */
    val hasInternetPermission: Boolean? = null,
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val nfc: NfcRepository,
    history: HistoryRepository,
    settings: SettingsRepository,
    privacy: PrivacyRepository,
) : ViewModel() {

    private val internet = flow<Boolean?> {
        emit(null)
        emit(privacy.report().hasInternetPermission)
    }

    val state: StateFlow<DashboardUiState> = combine(
        nfc.status,
        nfc.lastSnapshot,
        history.observe(),
        settings.settings,
        internet,
    ) { status, last, entries, prefs, net ->
        DashboardUiState(
            status = status,
            lastTag = last,
            recent = entries.take(3),
            historyCount = entries.size,
            settings = prefs,
            capabilities = nfc.capabilities,
            hasInternetPermission = net,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    fun refresh() = nfc.refreshStatus()
}
