package app.tessera.core.common

/**
 * Hexadecimal, the way NFC tools write bytes: upper case, two digits a byte.
 *
 * Parsing is forgiving about what people paste (spaces, colons, dashes, `0x` prefixes, line
 * breaks) and strict about everything else: an odd number of digits or a non-hex character is
 * an error, never silently dropped, because a write or an APDU built from a half-understood
 * string would send bytes nobody typed.
 */
object Hex {

    private val DIGITS = "0123456789ABCDEF".toCharArray()

    fun encode(bytes: ByteArray, separator: String = ""): String {
        if (bytes.isEmpty()) return ""
        val out = StringBuilder(bytes.size * (2 + separator.length))
        bytes.forEachIndexed { i, b ->
            if (i > 0 && separator.isNotEmpty()) out.append(separator)
            val v = b.toInt() and 0xFF
            out.append(DIGITS[v ushr 4]).append(DIGITS[v and 0x0F])
        }
        return out.toString()
    }

    /** Parses [text], or explains why it cannot be parsed. */
    fun decode(text: String): HexParseResult {
        val cleaned = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                // A `0x` prefix before a byte, as in "0x00 0xA4".
                c == '0' && i + 1 < text.length && (text[i + 1] == 'x' || text[i + 1] == 'X') &&
                    (i == 0 || text[i - 1].isSeparator()) -> i += 2
                c.isSeparator() -> i++
                c.isHexDigit() -> {
                    cleaned.append(c)
                    i++
                }
                else -> return HexParseResult.Invalid(HexError.InvalidCharacter(c, i))
            }
        }
        if (cleaned.length % 2 != 0) return HexParseResult.Invalid(HexError.OddLength(cleaned.length))
        val bytes = ByteArray(cleaned.length / 2) { index ->
            ((Character.digit(cleaned[index * 2], 16) shl 4) or Character.digit(cleaned[index * 2 + 1], 16)).toByte()
        }
        return HexParseResult.Valid(bytes)
    }

    fun decodeOrNull(text: String): ByteArray? = (decode(text) as? HexParseResult.Valid)?.bytes

    private fun Char.isSeparator() = this == ' ' || this == ':' || this == '-' || this == '\n' || this == '\r' || this == '\t' || this == ','

    private fun Char.isHexDigit() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
}

sealed interface HexParseResult {
    class Valid(val bytes: ByteArray) : HexParseResult
    data class Invalid(val error: HexError) : HexParseResult
}

sealed interface HexError {
    data class InvalidCharacter(val char: Char, val position: Int) : HexError
    data class OddLength(val digits: Int) : HexError
}

fun ByteArray.toHex(separator: String = ""): String = Hex.encode(this, separator)

/** The unsigned value of a byte, 0 to 255. */
fun Byte.u(): Int = toInt() and 0xFF

/** `0x1F` style, for a single byte shown on its own. */
fun Int.toHexByte(): String = "0x" + Hex.encode(byteArrayOf(toByte()))
