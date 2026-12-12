package app.tessera.core.protocol

import app.tessera.core.common.Hex

/** One line of a hex dump: where it starts, its bytes, and their printable ASCII. */
data class HexLine(val offset: Int, val hex: String, val ascii: String)

object HexDump {

    fun lines(hex: String, bytesPerLine: Int = 8): List<HexLine> {
        val bytes = Hex.decodeOrNull(hex) ?: return emptyList()
        return lines(bytes, bytesPerLine)
    }

    fun lines(bytes: ByteArray, bytesPerLine: Int = 8): List<HexLine> =
        (bytes.indices step bytesPerLine).map { start ->
            val chunk = bytes.copyOfRange(start, minOf(start + bytesPerLine, bytes.size))
            HexLine(start, Hex.encode(chunk, " "), ascii(chunk))
        }

    /** Printable ASCII as itself, everything else as a dot, the way every hex editor shows it. */
    fun ascii(bytes: ByteArray): String = buildString(bytes.size) {
        bytes.forEach { b -> append(if (b in 0x20..0x7E) b.toInt().toChar() else '.') }
    }
}
