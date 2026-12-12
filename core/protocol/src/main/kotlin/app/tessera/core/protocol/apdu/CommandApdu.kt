package app.tessera.core.protocol.apdu

import app.tessera.core.common.Hex
import app.tessera.core.common.HexError
import app.tessera.core.common.HexParseResult
import app.tessera.core.common.u

/** The four ISO/IEC 7816-4 command cases: whether the command carries data, expects data, both or neither. */
enum class ApduCase { Case1, Case2, Case3, Case4 }

/** A command APDU broken into its fields. */
class CommandApdu(
    val bytes: ByteArray,
    val cla: Int,
    val ins: Int,
    val p1: Int,
    val p2: Int,
    val case: ApduCase,
    val extended: Boolean,
    val data: ByteArray,
    /** Expected response length; 256 (or 65 536 in extended form) when encoded as zero. */
    val le: Int?,
) {
    val instructionName: String? get() = Instructions.nameOf(ins)
}

sealed interface ApduParse {
    class Valid(val apdu: CommandApdu) : ApduParse
    data class Invalid(val reason: Reason, val detail: String) : ApduParse

    enum class Reason { NotHex, TooShort, LengthMismatch, TooLong }
}

/**
 * Parses a command typed in hex and checks its structure against ISO/IEC 7816-4 5.1 before it is
 * sent: a typo in a length byte otherwise reaches the card, which answers 6700 at best.
 */
object CommandApduParser {

    /** Short and extended APDUs both stay well under this; a longer paste is a mistake. */
    const val MAX_LENGTH = 65_544

    fun parse(text: String): ApduParse = when (val hex = Hex.decode(text)) {
        is HexParseResult.Invalid -> ApduParse.Invalid(
            ApduParse.Reason.NotHex,
            when (val e = hex.error) {
                is HexError.InvalidCharacter -> "'${e.char}' at position ${e.position + 1} is not a hex digit."
                is HexError.OddLength -> "${e.digits} hex digits: bytes take two each."
            },
        )
        is HexParseResult.Valid -> parse(hex.bytes)
    }

    fun parse(bytes: ByteArray): ApduParse {
        if (bytes.size < 4) return ApduParse.Invalid(ApduParse.Reason.TooShort, "A command needs at least CLA, INS, P1 and P2 (4 bytes).")
        if (bytes.size > MAX_LENGTH) return ApduParse.Invalid(ApduParse.Reason.TooLong, "Longer than any APDU can be.")
        val cla = bytes[0].u()
        val ins = bytes[1].u()
        val p1 = bytes[2].u()
        val p2 = bytes[3].u()
        val body = bytes.copyOfRange(4, bytes.size)
        fun valid(case: ApduCase, extended: Boolean, data: ByteArray, le: Int?) =
            ApduParse.Valid(CommandApdu(bytes, cla, ins, p1, p2, case, extended, data, le))

        if (body.isEmpty()) return valid(ApduCase.Case1, false, ByteArray(0), null)
        if (body.size == 1) return valid(ApduCase.Case2, false, ByteArray(0), body[0].u().let { if (it == 0) 256 else it })

        val first = body[0].u()
        if (first != 0) {
            val lc = first
            return when (body.size) {
                1 + lc -> valid(ApduCase.Case3, false, body.copyOfRange(1, 1 + lc), null)
                2 + lc -> valid(ApduCase.Case4, false, body.copyOfRange(1, 1 + lc), body[1 + lc].u().let { if (it == 0) 256 else it })
                else -> ApduParse.Invalid(
                    ApduParse.Reason.LengthMismatch,
                    "Lc says $lc data bytes, but ${body.size - 1} bytes follow it (expected $lc, or ${lc + 1} with Le).",
                )
            }
        }

        // A zero first byte opens the extended form (three-byte Lc or Le).
        if (body.size == 3) {
            val le = (body[1].u() shl 8) or body[2].u()
            return valid(ApduCase.Case2, true, ByteArray(0), if (le == 0) 65_536 else le)
        }
        if (body.size < 3) return ApduParse.Invalid(ApduParse.Reason.LengthMismatch, "An extended length needs three bytes after P2.")
        val lc = (body[1].u() shl 8) or body[2].u()
        if (lc == 0) return ApduParse.Invalid(ApduParse.Reason.LengthMismatch, "An extended Lc cannot be zero.")
        return when (body.size) {
            3 + lc -> valid(ApduCase.Case3, true, body.copyOfRange(3, 3 + lc), null)
            5 + lc -> {
                val le = (body[3 + lc].u() shl 8) or body[4 + lc].u()
                valid(ApduCase.Case4, true, body.copyOfRange(3, 3 + lc), if (le == 0) 65_536 else le)
            }
            else -> ApduParse.Invalid(
                ApduParse.Reason.LengthMismatch,
                "Extended Lc says $lc data bytes, but ${body.size - 3} bytes follow it.",
            )
        }
    }
}

/** Names of the common inter-industry instructions (ISO/IEC 7816-4 table 4), for the console log. */
object Instructions {
    fun nameOf(ins: Int): String? = when (ins) {
        0x0E -> "ERASE BINARY"
        0x20 -> "VERIFY"
        0x22 -> "MANAGE SECURITY ENVIRONMENT"
        0x24 -> "CHANGE REFERENCE DATA"
        0x2A -> "PERFORM SECURITY OPERATION"
        0x44 -> "ACTIVATE FILE"
        0x70 -> "MANAGE CHANNEL"
        0x82 -> "EXTERNAL AUTHENTICATE"
        0x84 -> "GET CHALLENGE"
        0x86, 0x87 -> "GENERAL AUTHENTICATE"
        0x88 -> "INTERNAL AUTHENTICATE"
        0xA4 -> "SELECT"
        0xB0, 0xB1 -> "READ BINARY"
        0xB2, 0xB3 -> "READ RECORD"
        0xC0 -> "GET RESPONSE"
        0xC2, 0xC3 -> "ENVELOPE"
        0xCA, 0xCB -> "GET DATA"
        0xD6, 0xD7 -> "UPDATE BINARY"
        0xDA, 0xDB -> "PUT DATA"
        0xDC, 0xDD -> "UPDATE RECORD"
        0xE2 -> "APPEND RECORD"
        else -> null
    }
}
