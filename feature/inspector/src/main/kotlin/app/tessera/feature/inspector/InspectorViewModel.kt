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

/** One line of the APDU console: an answer, why there was none, or a note from the auto-probe. */
sealed interface ConsoleLine {
    data class Exchange(val exchange: ApduExchange) : ConsoleLine
    data class Failed(val command: String, val result: ApduResult.Failed) : ConsoleLine
    data class Note(val text: String) : ConsoleLine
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

    /**
     * Runs a short, read-only discovery sequence and sums up what the card is, so the family and
     * standard interfaces are named without typing a command. It only asks: who are you, do you
     * answer the DESFire version query, do you carry a standard NDEF application. It never
     * authenticates and never guesses a secret.
     */
    fun probe() {
        if (local.value.sending) return
        local.update { it.copy(sending = true) }
        viewModelScope.launch {
            val lines = mutableListOf<ConsoleLine>()
            val findings = mutableListOf<String>()
            lines += ConsoleLine.Note("Identifying the card. Keep it still.")

            suspend fun step(label: String, commandHex: String): ApduResult {
                lines += ConsoleLine.Note(label)
                val result = sendApdu(commandHex)
                lines += when (result) {
                    is ApduResult.Exchanged -> ConsoleLine.Exchange(result.exchange)
                    is ApduResult.Failed -> ConsoleLine.Failed(commandHex, result)
                }
                return result
            }

            // Does the card answer an inter-industry command at all?
            step("Checking the card answers (GET CHALLENGE).", "0084000008")

            // MIFARE DESFire names itself through GetVersion, which needs no authentication.
            val version = step("Asking for a DESFire version.", "9060000000")
            findings += if (version is ApduResult.Exchanged && version.exchange.sw1 == 0x91 && version.exchange.sw2 == 0xAF) {
                val frames = mutableListOf(version.exchange.responseDataHex)
                var guard = 0
                while (guard++ < 3) {
                    val next = sendApdu("90AF000000")
                    if (next !is ApduResult.Exchanged) break
                    lines += ConsoleLine.Exchange(next.exchange)
                    frames += next.exchange.responseDataHex
                    if (!(next.exchange.sw1 == 0x91 && next.exchange.sw2 == 0xAF)) break
                }
                describeDesfire(frames)
            } else {
                "It is not a MIFARE DESFire card."
            }

            // The NFC Forum Type 4 application has one fixed identifier; selecting it needs no secret.
            val ndef = step("Looking for a standard NDEF application.", "00A4040007D276000085010100")
            findings += if (ndef is ApduResult.Exchanged && ndef.exchange.sw1 == 0x90 && ndef.exchange.sw2 == 0x00) {
                "It carries a standard NDEF application; open the NDEF tab to read it."
            } else {
                "It has no standard NDEF application: its data sits in a proprietary application whose identifier and keys only the issuer holds, so it cannot be read or copied here."
            }

            lines += ConsoleLine.Note("Summary\n" + findings.joinToString("\n"))
            local.update { it.copy(sending = false, console = lines + it.console) }
        }
    }

    /** Turns one to three DESFire GetVersion frames into a plain sentence; missing fields are skipped. */
    private fun describeDesfire(framesHex: List<String>): String {
        val frames = framesHex.mapNotNull(Hex::decodeOrNull)
        val hardware = frames.getOrNull(0)
        val software = frames.getOrNull(1)
        val uidFrame = frames.getOrNull(2)
        val generation = when (software?.getOrNull(3)?.toInt()?.and(0xFF)) {
            0x01 -> " EV1"
            0x12 -> " EV2"
            0x33 -> " EV3"
            else -> ""
        }
        return buildString {
            append("It is a MIFARE DESFire").append(generation)
            hardware?.getOrNull(5)?.let { append(", ").append(storageSize(it.toInt() and 0xFF)) }
            append(".")
            uidFrame?.takeIf { it.size >= 7 }?.let { append(" UID ").append(it.copyOfRange(0, 7).toHexUpper()).append(".") }
            uidFrame?.takeIf { it.size >= 14 }?.let { append(" Made week %02d of 20%02d.".format(bcd(it[12]), bcd(it[13]))) }
        }
    }

    private fun storageSize(code: Int): String {
        val bytes = 1 shl (code shr 1)
        val about = if (code and 1 == 1) "about " else ""
        return if (bytes >= 1024) "$about${bytes / 1024} KB" else "$about$bytes B"
    }

    private fun bcd(byte: Byte): Int = (byte.toInt() and 0xFF).let { (it shr 4) * 10 + (it and 0x0F) }

    private fun ByteArray.toHexUpper(): String = joinToString("") { "%02X".format(it) }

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
            is ConsoleLine.Note -> "# ${line.text}"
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
