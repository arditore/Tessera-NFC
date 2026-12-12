package app.tessera.core.model

import kotlinx.serialization.Serializable

/** Type Name Format, the three bits that say how to read a record's type (NFC Forum NDEF 1.0, 3.2.6). */
@Serializable
enum class Tnf(val value: Int) {
    Empty(0x00),
    WellKnown(0x01),
    MimeMedia(0x02),
    AbsoluteUri(0x03),
    External(0x04),
    Unknown(0x05),
    Unchanged(0x06),
    Reserved(0x07),
    ;

    companion object {
        fun of(value: Int): Tnf = entries.first { it.value == (value and 0x07) }
    }
}

/**
 * One record of an NDEF message, as read: the raw fields and the header flags exactly as they
 * were on the tag, plus what the record means once decoded.
 *
 * Bytes are kept as hex strings so the model can be compared, logged in tests and serialized
 * without ByteArray's identity equality getting in the way.
 */
@Serializable
data class NdefRecordInfo(
    val index: Int,
    /** Where the record's header byte sits in the message, for highlighting in the hex view. */
    val offset: Int,
    /** The record's total length on the tag, header included. */
    val length: Int,
    val header: Int,
    val tnf: Tnf,
    val typeHex: String,
    val idHex: String,
    val payloadHex: String,
    val payloadLength: Int,
    val decoded: DecodedPayload,
) {
    val messageBegin: Boolean get() = header and 0x80 != 0
    val messageEnd: Boolean get() = header and 0x40 != 0
    val chunked: Boolean get() = header and 0x20 != 0
    val shortRecord: Boolean get() = header and 0x10 != 0
    val hasIdLength: Boolean get() = header and 0x08 != 0
}

@Serializable
data class NdefMessageInfo(
    val records: List<NdefRecordInfo>,
    val byteLength: Int,
    val rawHex: String,
    /** Set when the bytes did not parse cleanly; [records] then holds what could be read before. */
    val parseError: String? = null,
)

/** What a record says, once its type is understood. */
@Serializable
sealed interface DecodedPayload {

    /** RTD Text: a language and a string. */
    @Serializable
    data class Text(val languageCode: String, val text: String, val utf16: Boolean) : DecodedPayload

    /** RTD URI, or an absolute-URI record. [prefixCode] is the abbreviation byte, when there was one. */
    @Serializable
    data class Uri(val uri: String, val prefixCode: Int? = null) : DecodedPayload

    /** RTD Smart Poster: a URI with titles and an optional action, carried as a nested message. */
    @Serializable
    data class SmartPoster(val uri: String?, val titles: List<Text>, val action: String?, val nested: List<NdefRecordInfo>) : DecodedPayload

    /** A MIME-typed payload. [text] is filled when the type is textual and the bytes decode as UTF-8. */
    @Serializable
    data class Mime(val mimeType: String, val text: String?) : DecodedPayload

    /**
     * Wi-Fi Simple Configuration (`application/vnd.wfa.wsc`). The network key is a password: it is
     * kept so it can be revealed on request, and the UI masks it by default.
     */
    @Serializable
    data class WifiCredential(
        val ssid: String?,
        val authentication: String?,
        val encryption: String?,
        val networkKey: String?,
    ) : DecodedPayload

    /** Android Application Record: the package Android opens for the tag. */
    @Serializable
    data class AndroidApp(val packageName: String) : DecodedPayload

    /** NFC Forum external type (`domain:type`). [text] when the payload is readable UTF-8. */
    @Serializable
    data class External(val type: String, val text: String?) : DecodedPayload

    /** TNF Empty: a placeholder record, as written to erase a tag. */
    @Serializable
    data object Empty : DecodedPayload

    /** Something this app does not interpret; the raw bytes are still shown. */
    @Serializable
    data class Opaque(val reason: String, val text: String? = null) : DecodedPayload
}
