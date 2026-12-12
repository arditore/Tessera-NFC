package app.tessera.core.protocol.ndef

import app.tessera.core.common.u

/** One record exactly as it sits in the message bytes. */
class ParsedRecord(
    val offset: Int,
    val length: Int,
    val header: Int,
    val type: ByteArray,
    val id: ByteArray,
    val payload: ByteArray,
) {
    val tnf: Int get() = header and 0x07
    val chunked: Boolean get() = header and 0x20 != 0
}

data class NdefParseError(val kind: Kind, val offset: Int) {
    enum class Kind { Empty, Truncated, MissingMessageBegin, MissingMessageEnd, TooManyRecords, TrailingData, PayloadTooLarge }

    fun describe(): String = when (kind) {
        Kind.Empty -> "The message is empty."
        Kind.Truncated -> "The message ends in the middle of a record (byte $offset)."
        Kind.MissingMessageBegin -> "The first record is not flagged as the message's beginning (byte $offset)."
        Kind.MissingMessageEnd -> "No record is flagged as the message's end; the bytes run out at $offset."
        Kind.TooManyRecords -> "More records than this app will parse; stopped at byte $offset."
        Kind.TrailingData -> "Bytes remain after the last record (from byte $offset)."
        Kind.PayloadTooLarge -> "A record claims a payload larger than the message (byte $offset)."
    }
}

class NdefParseResult(val records: List<ParsedRecord>, val error: NdefParseError?) {
    val ok: Boolean get() = error == null
}

/**
 * Parses an NDEF message (NFC Forum NDEF 1.0) without trusting it.
 *
 * Tags are written by anyone. A length field can claim four gigabytes, a message can stop in the
 * middle of a record, a first record can lack its begin flag. None of that throws here: parsing
 * stops at the first inconsistency and returns the records read so far with a description of what
 * was wrong and where, so the inspector can still show the rest.
 */
object NdefParser {

    private const val DEFAULT_MAX_RECORDS = 255

    fun parse(bytes: ByteArray, maxRecords: Int = DEFAULT_MAX_RECORDS): NdefParseResult {
        if (bytes.isEmpty()) return NdefParseResult(emptyList(), NdefParseError(NdefParseError.Kind.Empty, 0))
        val records = mutableListOf<ParsedRecord>()
        var pos = 0
        var firstProblem: NdefParseError? = null

        while (pos < bytes.size) {
            val start = pos
            val header = bytes[pos++].u()
            if (records.isEmpty() && header and 0x80 == 0 && firstProblem == null) {
                firstProblem = NdefParseError(NdefParseError.Kind.MissingMessageBegin, start)
            }
            val shortRecord = header and 0x10 != 0
            val hasId = header and 0x08 != 0

            fun truncated() = NdefParseResult(records, NdefParseError(NdefParseError.Kind.Truncated, start))

            if (pos >= bytes.size) return truncated()
            val typeLength = bytes[pos++].u()

            val payloadLength: Long
            if (shortRecord) {
                if (pos >= bytes.size) return truncated()
                payloadLength = bytes[pos++].u().toLong()
            } else {
                if (pos + 4 > bytes.size) return truncated()
                payloadLength = (bytes[pos].u().toLong() shl 24) or (bytes[pos + 1].u().toLong() shl 16) or
                    (bytes[pos + 2].u().toLong() shl 8) or bytes[pos + 3].u().toLong()
                pos += 4
            }

            val idLength = if (hasId) {
                if (pos >= bytes.size) return truncated()
                bytes[pos++].u()
            } else {
                0
            }

            // A length larger than the whole message is a lie, not a cut: say which.
            if (payloadLength > bytes.size) {
                return NdefParseResult(records, NdefParseError(NdefParseError.Kind.PayloadTooLarge, start))
            }
            val remaining = (bytes.size - pos).toLong()
            if (typeLength + idLength + payloadLength > remaining) return truncated()

            val type = bytes.copyOfRange(pos, pos + typeLength).also { pos += typeLength }
            val id = bytes.copyOfRange(pos, pos + idLength).also { pos += idLength }
            val payload = bytes.copyOfRange(pos, pos + payloadLength.toInt()).also { pos += payloadLength.toInt() }
            records += ParsedRecord(start, pos - start, header, type, id, payload)

            if (header and 0x40 != 0) {
                val error = firstProblem ?: if (pos < bytes.size) NdefParseError(NdefParseError.Kind.TrailingData, pos) else null
                return NdefParseResult(records, error)
            }
            if (records.size >= maxRecords) {
                return NdefParseResult(records, NdefParseError(NdefParseError.Kind.TooManyRecords, pos))
            }
        }
        return NdefParseResult(records, firstProblem ?: NdefParseError(NdefParseError.Kind.MissingMessageEnd, pos))
    }
}
