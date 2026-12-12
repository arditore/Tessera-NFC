package app.tessera.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tessera.core.domain.copy.CopyMessageUseCase
import app.tessera.core.domain.copy.TagReport
import app.tessera.core.domain.repository.NfcRepository
import app.tessera.core.domain.repository.SettingsRepository
import app.tessera.core.model.AppSettings
import app.tessera.core.model.NfcStatus
import app.tessera.core.model.ReadFailure
import app.tessera.core.model.TagEvent
import app.tessera.core.model.TagSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReaderUiState(
    val status: NfcStatus? = null,
    val snapshot: TagSnapshot? = null,
    /** True between a tag's arrival and the end of its read. */
    val reading: Boolean = false,
    val failure: ReadFailure? = null,
    /** True while a write is armed: the next tag goes to the writer, not here. */
    val writeArmed: Boolean = false,
    val settings: AppSettings = AppSettings(),
    /** Bumped on every completed read, so the screen can give one haptic tick per tag. */
    val readCount: Int = 0,
)

@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val nfc: NfcRepository,
    settingsRepository: SettingsRepository,
    private val copyMessage: CopyMessageUseCase,
) : ViewModel() {

    private val transient = MutableStateFlow(Transient())

    private data class Transient(val reading: Boolean = false, val failure: ReadFailure? = null, val readCount: Int = 0)

    val state: StateFlow<ReaderUiState> = combine(
        nfc.status,
        nfc.lastSnapshot,
        nfc.pendingOperation,
        settingsRepository.settings,
        transient,
    ) { status, snapshot, pending, settings, t ->
        ReaderUiState(status, snapshot, t.reading, t.failure, pending != null, settings, t.readCount)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReaderUiState())

    init {
        viewModelScope.launch {
            nfc.events.collect { event ->
                when (event) {
                    is TagEvent.Detected -> if (nfc.pendingOperation.value == null) transient.update { it.copy(reading = true, failure = null) }
                    is TagEvent.Read -> transient.update { it.copy(reading = false, failure = null, readCount = it.readCount + 1) }
                    is TagEvent.ReadFailed -> transient.update { it.copy(reading = false, failure = event.reason) }
                    is TagEvent.OperationFinished -> transient.update { it.copy(reading = false) }
                }
            }
        }
    }

    fun dismissFailure() = transient.update { it.copy(failure = null) }

    /** Forgets the tag on screen (memory only; the history is not touched). */
    fun clear() {
        nfc.clearSession()
        transient.update { Transient(readCount = it.readCount) }
    }

    /** Hands the message to the writer; true when there was something to copy. */
    fun copyToWriter(): Boolean {
        val snapshot = state.value.snapshot ?: return false
        val message = snapshot.ndef?.message ?: return false
        return copyMessage(message, snapshot.identification.chipName ?: snapshot.identification.family.label)
    }

    fun report(): String? = state.value.snapshot?.let { TagReport.text(it, includeIdentifier = true) }
}
