package app.tessera.core.protocol.ndef

import app.tessera.core.common.Hex
import app.tessera.core.model.NdefDraft
import app.tessera.core.model.PayloadFormat
import app.tessera.core.model.RecordDraft
import app.tessera.core.model.Tnf
import java.util.UUID

/**
 * Turns a message read from one tag into a draft for another: every record kept field for field
 * (TNF, type, ID and payload as bytes), so what is written is the same message, and each record
 * can still be looked at or edited before it is.
 *
 * Only the NDEF message is copied. A tag's identifier, its lock bits and anything behind a key are
 * not part of it and are never copied.
 */
object MessageCopy {

    /** Null when the bytes hold no complete record to copy. */
    fun toDraft(rawMessage: ByteArray, newId: () -> String = { UUID.randomUUID().toString() }): NdefDraft? {
        val parsed = NdefParser.parse(rawMessage)
        if (parsed.records.isEmpty()) return null
        val records = parsed.records.map { record ->
            val tnf = Tnf.of(record.tnf)
            // Unchanged belongs to a chunk that the parser has already followed; a standalone
            // copy of it would be invalid, so it is written as unknown data.
            val safeTnf = if (tnf == Tnf.Unchanged || tnf == Tnf.Reserved) Tnf.Unknown else tnf
            RecordDraft.Custom(
                id = newId(),
                tnf = safeTnf,
                type = if (safeTnf == Tnf.Unknown || safeTnf == Tnf.Empty) "" else Hex.encode(record.type),
                typeFormat = PayloadFormat.Hex,
                recordIdHex = if (safeTnf == Tnf.Empty) "" else Hex.encode(record.id),
                payload = if (safeTnf == Tnf.Empty) "" else Hex.encode(record.payload),
                format = PayloadFormat.Hex,
            )
        }
        return NdefDraft(records)
    }
}
