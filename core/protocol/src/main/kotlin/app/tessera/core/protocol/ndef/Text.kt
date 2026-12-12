package app.tessera.core.protocol.ndef

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Strict decoding: bytes that are not valid in the charset give null, not replacement characters. */
internal fun ByteArray.decodeStrict(charset: Charset): String? = try {
    charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(this))
        .toString()
} catch (_: CharacterCodingException) {
    null
}

/** Valid UTF-8 with no control characters other than line breaks and tabs: worth showing as text. */
internal fun ByteArray.readableUtf8(): String? {
    val text = decodeStrict(Charsets.UTF_8) ?: return null
    return text.takeIf { s -> s.none { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' } }
}

/** ASCII only (record types are ASCII by definition); anything else gives null. */
internal fun ByteArray.asciiOrNull(): String? =
    if (all { it in 0x20..0x7E }) String(this, Charsets.US_ASCII) else null
