package app.tessera.core.protocol.ndef

import app.tessera.core.common.toHex
import app.tessera.core.common.u
import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.NdefMessageInfo
import app.tessera.core.model.NdefRecordInfo
import app.tessera.core.model.Tnf

/**
 * Turns raw NDEF bytes into the model the screens show: every record with its header flags,
 * fields and offsets, plus what it means where this app understands its type.
 *
 * A record this app cannot interpret is still listed with its bytes; a malformed one says what is
 * wrong with it. Nothing here throws on tag data.
 */
object NdefInterpreter {

    /** Smart posters nest messages; a tag nesting them deeper than this is not worth following. */
    private const val MAX_DEPTH = 3

    fun interpret(bytes: ByteArray): NdefMessageInfo = interpret(bytes, depth = 0)

    private fun interpret(bytes: ByteArray, depth: Int): NdefMessageInfo {
        val parsed = NdefParser.parse(bytes)
        val records = parsed.records.mapIndexed { index, record -> describe(index, record, depth) }
        return NdefMessageInfo(
            records = records,
            byteLength = bytes.size,
            rawHex = bytes.toHex(),
            parseError = parsed.error?.describe(),
        )
    }

    private fun describe(index: Int, record: ParsedRecord, depth: Int): NdefRecordInfo = NdefRecordInfo(
        index = index,
        offset = record.offset,
        length = record.length,
        header = record.header,
        tnf = Tnf.of(record.tnf),
        typeHex = record.type.toHex(),
        idHex = record.id.toHex(),
        payloadHex = record.payload.toHex(),
        payloadLength = record.payload.size,
        decoded = decode(record, depth),
    )

    fun decode(record: ParsedRecord, depth: Int = 0): DecodedPayload {
        if (record.chunked) return DecodedPayload.Opaque("Chunked record: one part of a payload split across records.")
        return when (Tnf.of(record.tnf)) {
            Tnf.Empty -> DecodedPayload.Empty
            Tnf.WellKnown -> decodeWellKnown(record, depth)
            Tnf.MimeMedia -> decodeMime(record)
            Tnf.AbsoluteUri -> record.type.asciiOrNull()?.let { DecodedPayload.Uri(it) }
                ?: DecodedPayload.Opaque("Absolute URI record whose type is not ASCII.")
            Tnf.External -> decodeExternal(record)
            Tnf.Unknown -> DecodedPayload.Opaque("Unknown type: the payload's format is not declared.", record.payload.readableUtf8())
            Tnf.Unchanged -> DecodedPayload.Opaque("Continuation of a chunked payload.")
            Tnf.Reserved -> DecodedPayload.Opaque("Reserved type name format.")
        }
    }

    private fun decodeWellKnown(record: ParsedRecord, depth: Int): DecodedPayload {
        val type = record.type.asciiOrNull()
        return when (type) {
            "T" -> decodeText(record.payload) ?: DecodedPayload.Opaque("Malformed text record.")
            "U" -> decodeUri(record.payload) ?: DecodedPayload.Opaque("Malformed URI record.")
            "Sp" -> if (depth < MAX_DEPTH) decodeSmartPoster(record.payload, depth) else DecodedPayload.Opaque("Smart poster nested too deep.")
            "Hs", "Hr", "Hc", "Hi", "Hm" -> DecodedPayload.Opaque("Connection handover record (Bluetooth or Wi-Fi pairing).")
            "Sig" -> DecodedPayload.Opaque("Signature record.")
            "act" -> DecodedPayload.Opaque("Smart poster action.")
            "s", "t" -> DecodedPayload.Opaque("Smart poster size or type.", record.payload.readableUtf8())
            null -> DecodedPayload.Opaque("Well-known type that is not ASCII.")
            else -> DecodedPayload.Opaque("Well-known type \"$type\".", record.payload.readableUtf8())
        }
    }

    /** RTD Text: status byte (bit 7 UTF-16, bits 0-5 language length), language, text. */
    fun decodeText(payload: ByteArray): DecodedPayload.Text? {
        if (payload.isEmpty()) return null
        val status = payload[0].u()
        val utf16 = status and 0x80 != 0
        val languageLength = status and 0x3F
        if (1 + languageLength > payload.size) return null
        val language = payload.copyOfRange(1, 1 + languageLength).asciiOrNull() ?: return null
        val body = payload.copyOfRange(1 + languageLength, payload.size)
        // UTF-16 text may start with a byte-order mark; without one it is big-endian (RTD Text 3.2.1).
        val text = body.decodeStrict(if (utf16) Charsets.UTF_16 else Charsets.UTF_8) ?: return null
        return DecodedPayload.Text(language, text, utf16)
    }

    /** RTD URI: one abbreviation byte, then the rest of the URI in UTF-8. */
    fun decodeUri(payload: ByteArray): DecodedPayload.Uri? {
        if (payload.isEmpty()) return null
        val code = payload[0].u()
        val rest = payload.copyOfRange(1, payload.size).decodeStrict(Charsets.UTF_8) ?: return null
        val prefix = UriPrefixes.prefixFor(code) ?: return DecodedPayload.Uri(rest, prefixCode = null)
        return DecodedPayload.Uri(prefix + rest, prefixCode = code)
    }

    private fun decodeSmartPoster(payload: ByteArray, depth: Int): DecodedPayload {
        val nested = interpret(payload, depth + 1)
        if (nested.records.isEmpty()) return DecodedPayload.Opaque("Smart poster with no readable records.")
        val uri = nested.records.firstNotNullOfOrNull { (it.decoded as? DecodedPayload.Uri)?.uri }
        val titles = nested.records.mapNotNull { it.decoded as? DecodedPayload.Text }
        val action = nested.records.firstOrNull { it.tnf == Tnf.WellKnown && it.typeHex == "616374" }?.let { record ->
            when (record.payloadHex) {
                "00" -> "Do the action"
                "01" -> "Save for later"
                "02" -> "Open for editing"
                else -> null
            }
        }
        return DecodedPayload.SmartPoster(uri, titles, action, nested.records)
    }

    private fun decodeMime(record: ParsedRecord): DecodedPayload {
        val mime = record.type.asciiOrNull()?.lowercase() ?: return DecodedPayload.Opaque("MIME type that is not ASCII.")
        if (mime == WifiSimpleConfig.MIME_TYPE) {
            WifiSimpleConfig.parse(record.payload)?.let { return it }
        }
        val textual = mime.startsWith("text/") || mime.endsWith("+json") || mime.endsWith("+xml") ||
            mime in TEXTUAL_MIME
        return DecodedPayload.Mime(mime, if (textual) record.payload.readableUtf8() else null)
    }

    private fun decodeExternal(record: ParsedRecord): DecodedPayload {
        val type = record.type.asciiOrNull() ?: return DecodedPayload.Opaque("External type that is not ASCII.")
        if (type.equals(ANDROID_APP_TYPE, ignoreCase = true)) {
            record.payload.decodeStrict(Charsets.UTF_8)?.let { return DecodedPayload.AndroidApp(it) }
        }
        return DecodedPayload.External(type, record.payload.readableUtf8())
    }

    const val ANDROID_APP_TYPE = "android.com:pkg"

    private val TEXTUAL_MIME = setOf(
        "application/json", "application/xml", "application/javascript", "application/x-www-form-urlencoded",
    )
}
