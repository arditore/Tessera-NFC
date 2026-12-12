package app.tessera.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.tessera.core.domain.copy.CopyMessageUseCase
import app.tessera.core.domain.repository.HistoryRepository
import app.tessera.core.domain.repository.SettingsRepository
import app.tessera.core.domain.usecase.ObserveHistoryUseCase
import app.tessera.core.model.AppSettings
import app.tessera.core.model.HistoryEntry
import app.tessera.core.model.HistoryQuery
import app.tessera.core.model.TagTechnology
import app.tessera.core.navigation.HistoryDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HistoryUiState(
    val loading: Boolean = true,
    val query: HistoryQuery = HistoryQuery(),
    val entries: List<HistoryEntry> = emptyList(),
    /** Technologies present in the whole history, for the filter pills. */
    val technologies: List<TagTechnology> = emptyList(),
    val totalCount: Int = 0,
    val settings: AppSettings = AppSettings(),
    val confirmClear: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val history: HistoryRepository,
    observeHistory: ObserveHistoryUseCase,
    settings: SettingsRepository,
) : ViewModel() {

    private val query = MutableStateFlow(HistoryQuery())
    private val confirmClear = MutableStateFlow(false)

    val state: StateFlow<HistoryUiState> = combine(
        query.flatMapLatest { observeHistory(it) },
        history.observe(),
        settings.settings,
        query,
        confirmClear,
    ) { filtered, all, prefs, q, confirm ->
        HistoryUiState(
            loading = false,
            query = q,
            entries = filtered,
            technologies = all.flatMap { it.technologies }.distinct().sortedBy { it.ordinal },
            totalCount = all.size,
            settings = prefs,
            confirmClear = confirm,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    fun setText(text: String) = query.update { it.copy(text = text) }

    fun setTechnology(technology: TagTechnology?) = query.update { it.copy(technology = technology) }

    fun askClear() = confirmClear.update { true }

    fun dismissClear() = confirmClear.update { false }

    /** Deletes every entry and destroys the history's key. */
    fun clear() {
        confirmClear.update { false }
        viewModelScope.launch { history.clear() }
    }
}

data class HistoryDetailUiState(
    val loading: Boolean = true,
    val entry: HistoryEntry? = null,
    val settings: AppSettings = AppSettings(),
    val confirmDelete: Boolean = false,
    val deleted: Boolean = false,
)

@HiltViewModel
class HistoryDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val history: HistoryRepository,
    settings: SettingsRepository,
    private val copyMessage: CopyMessageUseCase,
) : ViewModel() {

    private val id = savedState.toRoute<HistoryDetailRoute>().id
    private val local = MutableStateFlow(Pair(false, false))

    val state: StateFlow<HistoryDetailUiState> = combine(
        flow { emit(history.get(id)) },
        settings.settings,
        local,
    ) { entry, prefs, (confirm, deleted) ->
        HistoryDetailUiState(loading = false, entry = entry, settings = prefs, confirmDelete = confirm, deleted = deleted)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryDetailUiState())

    fun askDelete() = local.update { it.copy(first = true) }

    fun dismissDelete() = local.update { it.copy(first = false) }

    fun delete() {
        viewModelScope.launch {
            history.delete(id)
            local.update { false to true }
        }
    }

    fun copyToWriter(): Boolean {
        val entry = state.value.entry ?: return false
        val message = entry.snapshot?.ndef?.message ?: return false
        return copyMessage(message, entry.chipName ?: entry.family.label)
    }
}
