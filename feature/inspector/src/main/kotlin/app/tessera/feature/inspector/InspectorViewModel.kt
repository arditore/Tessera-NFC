package app.tessera.feature.inspector

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.tessera.core.common.Hex
import app.tessera.core.domain.copy.BuildCopyPlanUseCase
import app.tessera.core.domain.copy.CopyMessageUseCase
import app.tessera.core.domain.copy.CopyPlan
import app.tessera.core.domain.copy.TagReport
import app.tessera.core.domain.repository.HistoryRepository
import app.tessera.core.domain.repository.NfcRepository
import app.tessera.core.domain.repository.SettingsRepository
import app.tessera.core.domain.usecase.SendApduUseCase
import app.tessera.core.model.ApduExchange
import app.tessera.core.model.ApduResult
import app.tessera.core.model.AppSettings
import app.tessera.core.model.ClassicReadResult
import app.tessera.core.model.OperationOutcome
import app.tessera.core.model.TagAuth
import app.tessera.core.model.TagEvent
import app.tessera.core.model.TagOperation
import app.tessera.core.model.TagSnapshot
import app.tessera.core.model.TagTechnology
import app.tessera.core.model.UnlockResult
import app.tessera.core.navigation.InspectorRoute
import app.tessera.core.navigation.LIVE
import app.tessera.core.protocol.apdu.ApduParse
import app.tessera.core.protocol.apdu.CommandApduParser
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One line of the APDU console: an answer, or why there was none. */
sealed interface ConsoleLine {
    data class Exchange(val exchange: ApduExchange) : ConsoleLine
    data class Failed(val command: String, val result: ApduResult.Failed) : ConsoleLine
}

/** Where a page copy is: nothing, confirming, waiting for the destination tag, or finished. */
sealed interface CopyStage {
    data object Idle : CopyStage
    data class Ready(val plan: CopyPlan) : CopyStage
    data class Armed(val plan: CopyPlan) : CopyStage
    data class Done(val outcome: OperationOutcome) : CopyStage
}

data class InspectorUiState(
    val loading: Boolean = true,
    val live: Boolean = true,
    val snapshot: TagSnapshot? = null,
    /** For a history entry whose contents were not kept. */
    val contentNotStored: Boolean = false,
    val liveTagAvailable: Boolean = false,
    val classicSupported: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val command: String = "",
    val commandError: String? = null,
    val sending: Boolean = false,
    val console: List<ConsoleLine> = emptyList(),
    val classicReading: Boolean = false,
    val classicResult: ClassicReadResult? = null,
    val unlocking: Boolean = false,
    val unlockResult: UnlockResult? = null,
    val copyAvailable: Boolean = false,
    val copy: CopyStage = CopyStage.Idle,
) {
    val canSendApdu: Boolean get() = live && liveTagAvailable && snapshot?.has(TagTechnology.IsoDep) == true
    val canReadClassic: Boolean get() = live && liveTagAvailable && classicSupported && snapshot?.has(TagTechnology.MifareClassic) == true

    /** A password or key can be entered only for the tag in the field, on a technology that takes one. */
    val canUnlock: Boolean get() = live && liveTagAvailable && snapshot != null &&
        (snapshot.has(TagTechnology.MifareUltralight) || (snapshot.has(TagTechnology.MifareClassic) && classicSupported))

    /** True when the inspected tag uses a MIFARE Classic key rather than an NTAG password. */
    val unlockUsesKey: Boolean get() = snapshot?.has(TagTechnology.MifareUltralight) != true && snapshot?.has(TagTechnology.MifareClassic) == true
}

@HiltViewModel
class InspectorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val nfc: NfcRepository,
    history: HistoryRepository,
    settings: SettingsRepository,
    private val sendApdu: SendApduUseCase,
    private val copyMessage: CopyMessageUseCase,
    private val buildCopyPlan: BuildCopyPlanUseCase,
) : ViewModel() {

    private val historyId = savedState.toRoute<InspectorRoute>().historyId
    private val local = MutableStateFlow(Local())

    private data class Local(
        val command: String = "",
        val sending: Boolean = false,
        val console: List<ConsoleLine> = emptyList(),
        val classicReading: Boolean = false,
        val classicResult: ClassicReadResult? = null,
        val unlocking: Boolean = false,
        val unlockResult: UnlockResult? = null,
        val copy: CopyStage = CopyStage.Idle,
    )

    private sealed interface Source {
        data object Loading : Source
        data class Ready(val snapshot: TagSnapshot?, val notStored: Boolean) : Source
    }

    private val source: Flow<Source> = if (historyId == LIVE) {
        nfc.lastSnapshot.map { Source.Ready(it, notStored = false) }
    } else {
        flow {
            emit(Source.Loading)
            val entry = history.get(historyId)
            emit(Source.Ready(entry?.snapshot, notStored = entry != null && entry.snapshot == null))
        }
    }

    val state: StateFlow<InspectorUiState> = combine(source, nfc.liveTagAvailable, settings.settings, local) { src, live, prefs, l ->
        val parsedError = l.command.takeIf { it.isNotBlank() }?.let { (CommandApduParser.parse(it) as? ApduParse.Invalid)?.detail }
        InspectorUiState(
            loading = src is Source.Loading,
            live = historyId == LIVE,
            snapshot = (src as? Source.Ready)?.snapshot,
            contentNotStored = (src as? Source.Ready)?.notStored == true,
            liveTagAvailable = live,
            classicSupported = nfc.capabilities.mifareClassic,
            settings = prefs,
            command = l.command,
            commandError = parsedError,
            sending = l.sending,
            console = l.console,
            classicReading = l.classicReading,
            classicResult = l.classicResult,
            unlocking = l.unlocking,
            unlockResult = l.unlockResult,
            copyAvailable = (src as? Source.Ready)?.snapshot?.let { buildCopyPlan(it) != null } == true,
            copy = l.copy,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InspectorUiState())

    init {
        // A page copy is armed here; its result comes back through the shared event stream.
        viewModelScope.launch {
            nfc.events.collect { event ->
                if (event is TagEvent.OperationFinished && event.outcome.operation is TagOperation.CopyPages) {
                    local.update { it.copy(copy = CopyStage.Done(event.outcome)) }
                }
            }
        }
    }

    fun setCommand(text: String) = local.update { it.copy(command = text) }

    /** Sends the typed command to the card in front of the phone; only a well-formed APDU goes out. */
    fun send() {
        val command = local.value.command
        if (command.isBlank() || local.value.sending) return
        local.update { it.copy(sending = true) }
        viewModelScope.launch {
            val line = when (val result = sendApdu(command)) {
                is ApduResult.Exchanged -> ConsoleLine.Exchange(result.exchange)
                is ApduResult.Failed -> ConsoleLine.Failed(command.trim(), result)
            }
            local.update { it.copy(sending = false, console = listOf(line) + it.console) }
        }
    }

    fun clearConsole() = local.update { it.copy(console = emptyList()) }

    /** Reads the MIFARE Classic sectors that open with Android's public keys, on request only. */
    fun readClassic() {
        if (local.value.classicReading) return
        local.update { it.copy(classicReading = true, classicResult = null) }
        viewModelScope.launch {
            val result = nfc.readClassicWithPublicKeys()
            local.update { it.copy(classicReading = false, classicResult = result) }
        }
    }

    fun consoleText(): String = local.value.console.reversed().joinToString("\n") { line ->
        when (line) {
            is ConsoleLine.Exchange -> ">> ${line.exchange.commandHex}\n<< ${line.exchange.responseDataHex} %02X%02X (${line.exchange.statusMeaning})".format(line.exchange.sw1, line.exchange.sw2)
            is ConsoleLine.Failed -> ">> ${line.command}\n!! ${line.result.reason.name}${line.result.detail?.let { " ($it)" } ?: ""}"
        }
    }

    fun report(): String? = state.value.snapshot?.let { TagReport.text(it, includeIdentifier = true) }

    fun copyToWriter(): Boolean {
        val snapshot = state.value.snapshot ?: return false
        val message = snapshot.ndef?.message ?: return false
        return copyMessage(message, snapshot.identification.chipName ?: snapshot.identification.family.label)
    }

    /**
     * Authenticates the tag in the field with the owner's password (NTAG, Ultralight) or key(s)
     * (MIFARE Classic) and reads the memory it protects. One attempt; the result says what opened.
     */
    fun unlock(secret: String) {
        val snapshot = state.value.snapshot ?: return
        if (local.value.unlocking) return
        val auth = buildAuth(snapshot, secret) ?: return
        local.update { it.copy(unlocking = true, unlockResult = null) }
        viewModelScope.launch {
            val result = nfc.unlock(auth)
            local.update { it.copy(unlocking = false, unlockResult = result) }
        }
    }

    fun dismissUnlockResult() = local.update { it.copy(unlockResult = null) }

    private fun buildAuth(snapshot: TagSnapshot, secret: String): TagAuth? {
        val values = secret.split(Regex("[\\s,]+")).filter { it.isNotBlank() }.mapNotNull(Hex::decodeOrNull)
        return when {
            snapshot.has(TagTechnology.MifareUltralight) -> values.firstOrNull { it.size == PASSWORD_BYTES }?.let { TagAuth(password = it) }
            snapshot.has(TagTechnology.MifareClassic) -> values.filter { it.size == CLASSIC_KEY_BYTES }.ifEmpty { null }?.let { TagAuth(classicKeys = it) }
            else -> null
        }
    }

    /** Builds the copy plan and asks the owner to confirm before anything is armed. */
    fun prepareCopy() {
        val snapshot = state.value.snapshot ?: return
        val plan = buildCopyPlan(snapshot) ?: return
        local.update { it.copy(copy = CopyStage.Ready(plan)) }
    }

    /** Arms the copy: the next tag held to the phone is written, then read back and compared. */
    fun confirmCopy() {
        val stage = local.value.copy as? CopyStage.Ready ?: return
        nfc.arm(stage.plan.operation)
        local.update { it.copy(copy = CopyStage.Armed(stage.plan)) }
    }

    fun cancelCopy() {
        nfc.disarm()
        local.update { it.copy(copy = CopyStage.Idle) }
    }

    fun dismissCopy() = local.update { it.copy(copy = CopyStage.Idle) }

    private companion object {
        const val PASSWORD_BYTES = 4
        const val CLASSIC_KEY_BYTES = 6
    }
}
