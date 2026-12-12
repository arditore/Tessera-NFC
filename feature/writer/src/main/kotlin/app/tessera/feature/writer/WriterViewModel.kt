package app.tessera.feature.writer

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tessera.core.common.Hex
import app.tessera.core.domain.copy.DraftHandoff
import app.tessera.core.domain.repository.NfcRepository
import app.tessera.core.domain.repository.SettingsRepository
import app.tessera.core.domain.usecase.ArmWriteUseCase
import app.tessera.core.domain.usecase.ValidateDraftUseCase
import app.tessera.core.model.DraftValidation
import app.tessera.core.model.NdefDraft
import app.tessera.core.model.NdefMessageInfo
import app.tessera.core.model.NfcAvailability
import app.tessera.core.model.OperationOutcome
import app.tessera.core.model.PendingOperation
import app.tessera.core.model.RecordDraft
import app.tessera.core.model.RecordKind
import app.tessera.core.model.TagEvent
import app.tessera.core.model.TagOperation
import app.tessera.core.protocol.ndef.NdefInterpreter
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** What the owner is being asked to confirm before anything is armed. */
enum class Confirmation { Write, Erase, Format }

/** The last tag read, as far as the writer cares: does the message fit, can it be written. */
data class KnownTag(val name: String, val capacity: Int, val writable: Boolean)

data class WriterUiState(
    val draft: NdefDraft = NdefDraft(),
    val validation: DraftValidation = DraftValidation(emptyList(), null, null),
    /** The encoded message, decoded again: exactly what a reader will see. */
    val preview: NdefMessageInfo? = null,
    val knownTag: KnownTag? = null,
    val availability: NfcAvailability = NfcAvailability.Enabled,
    val pending: PendingOperation? = null,
    val outcome: OperationOutcome? = null,
    val confirmation: Confirmation? = null,
    val copiedFrom: String? = null,
    val haptics: Boolean = true,
)

@HiltViewModel
class WriterViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val nfc: NfcRepository,
    private val validate: ValidateDraftUseCase,
    private val armWrite: ArmWriteUseCase,
    private val handoff: DraftHandoff,
    settings: SettingsRepository,
) : ViewModel() {

    private val local = MutableStateFlow(Local(draft = restoreDraft()))

    private data class Local(
        val draft: NdefDraft,
        val outcome: OperationOutcome? = null,
        val confirmation: Confirmation? = null,
        val copiedFrom: String? = null,
        /** The message last armed, so "write another tag" and "verify" reuse the confirmed bytes. */
        val lastArmedHex: String? = null,
    )

    val state: StateFlow<WriterUiState> = combine(
        local,
        nfc.lastSnapshot.map { s -> s?.ndef?.let { KnownTag(s.identification.chipName ?: s.identification.family.label, it.maxSize, it.writable) } },
        nfc.status,
        nfc.pendingOperation,
        settings.settings,
    ) { l, tag, status, pending, prefs ->
        val validation = validate(l.draft)
        WriterUiState(
            draft = l.draft,
            validation = validation,
            preview = validation.messageHex?.let(Hex::decodeOrNull)?.let(NdefInterpreter::interpret),
            knownTag = tag,
            availability = status.availability,
            pending = pending,
            outcome = l.outcome,
            confirmation = l.confirmation,
            copiedFrom = l.copiedFrom,
            haptics = prefs.haptics,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WriterUiState(draft = local.value.draft))

    init {
        takeHandoff()
        viewModelScope.launch {
            nfc.events.collect { event ->
                if (event is TagEvent.OperationFinished) local.update { it.copy(outcome = event.outcome) }
            }
        }
    }

    /**
     * Takes a message sent by "Copy to another tag", if one is waiting. Called again each time the
     * screen is shown, since the writer may already exist further back in the navigation.
     */
    fun takeHandoff() {
        handoff.take()?.let { offer ->
            setDraft(offer.draft)
            local.update { it.copy(copiedFrom = offer.source.orEmpty(), outcome = null) }
        }
    }

    fun add(kind: RecordKind) = editDraft { it + newRecord(kind) }

    fun update(record: RecordDraft) = editDraft { list -> list.map { if (it.id == record.id) record else it } }

    fun remove(id: String) = editDraft { list -> list.filterNot { it.id == id } }

    fun move(id: String, delta: Int) = editDraft { list ->
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) list else list.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun clearDraft() = setDraft(NdefDraft())

    fun dismissCopied() = local.update { it.copy(copiedFrom = null) }

    fun request(confirmation: Confirmation) {
        if (confirmation == Confirmation.Write && !state.value.validation.isValid) return
        local.update { it.copy(confirmation = confirmation, outcome = null) }
    }

    fun dismissConfirmation() = local.update { it.copy(confirmation = null) }

    /** The owner confirmed: arm the operation for the next tag. Nothing touches a tag before this. */
    fun confirm() {
        when (local.value.confirmation) {
            Confirmation.Write -> {
                val validation = state.value.validation
                if (armWrite(validation, local.value.draft.records.size)) {
                    local.update { it.copy(lastArmedHex = validation.messageHex) }
                }
            }
            Confirmation.Erase -> nfc.arm(TagOperation.Erase)
            Confirmation.Format -> nfc.arm(TagOperation.Format)
            null -> Unit
        }
        local.update { it.copy(confirmation = null) }
    }

    /** Writes the message just written to one more tag, with the same confirmed bytes. */
    fun writeAgain() {
        val hex = local.value.lastArmedHex ?: return
        local.update { it.copy(outcome = null) }
        nfc.arm(TagOperation.Write(hex, local.value.draft.records.size))
    }

    /** After a format-and-write, reads the tag on the next tap and compares it with what was sent. */
    fun verify() {
        val hex = local.value.lastArmedHex ?: return
        local.update { it.copy(outcome = null) }
        nfc.arm(TagOperation.Verify(hex))
    }

    /** Arms the failed operation again, after the owner chose to retry. */
    fun retry() {
        val failed = local.value.outcome as? OperationOutcome.Failure ?: return
        local.update { it.copy(outcome = null) }
        nfc.arm(failed.operation)
    }

    fun cancelPending() = nfc.disarm()

    fun dismissOutcome() = local.update { it.copy(outcome = null) }

    private fun editDraft(transform: (List<RecordDraft>) -> List<RecordDraft>) = setDraft(NdefDraft(transform(local.value.draft.records)))

    private fun setDraft(draft: NdefDraft) {
        local.update { it.copy(draft = draft) }
        savedState[KEY_DRAFT] = json.encodeToString(NdefDraft.serializer(), draft)
    }

    private fun restoreDraft(): NdefDraft = savedState.get<String>(KEY_DRAFT)?.let {
        try {
            json.decodeFromString(NdefDraft.serializer(), it)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    } ?: NdefDraft(listOf(newRecord(RecordKind.Url)))

    private companion object {
        const val KEY_DRAFT = "draft"
        val json = Json {
            ignoreUnknownKeys = true
            // Two record kinds have a field called "type".
            classDiscriminator = "#class"
        }

        fun newRecord(kind: RecordKind): RecordDraft {
            val id = UUID.randomUUID().toString()
            return when (kind) {
                RecordKind.Text -> RecordDraft.Text(id, languageCode = java.util.Locale.getDefault().language.ifEmpty { "en" })
                RecordKind.Url -> RecordDraft.Url(id)
                RecordKind.Uri -> RecordDraft.Uri(id)
                RecordKind.Phone -> RecordDraft.Phone(id)
                RecordKind.Email -> RecordDraft.Email(id)
                RecordKind.Sms -> RecordDraft.Sms(id)
                RecordKind.Geo -> RecordDraft.Geo(id)
                RecordKind.Wifi -> RecordDraft.Wifi(id)
                RecordKind.Contact -> RecordDraft.Contact(id)
                RecordKind.Mime -> RecordDraft.Mime(id)
                RecordKind.External -> RecordDraft.External(id)
                RecordKind.AndroidApp -> RecordDraft.AndroidApp(id)
                RecordKind.Custom -> RecordDraft.Custom(id)
            }
        }
    }
}
