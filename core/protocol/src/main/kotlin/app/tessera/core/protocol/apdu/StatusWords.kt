package app.tessera.core.protocol.apdu

/** What a card's two status bytes mean (ISO/IEC 7816-4 5.6), in plain words. */
object StatusWords {

    fun describe(sw1: Int, sw2: Int): String {
        val sw = (sw1 shl 8) or sw2
        exact[sw]?.let { return it }
        return when (sw1) {
            0x61 -> "Success; $sw2 more bytes available with GET RESPONSE"
            0x6C -> "Wrong Le; the card has $sw2 bytes to return"
            0x63 -> if (sw2 and 0xF0 == 0xC0) "Verification failed, ${sw2 and 0x0F} tries left" else "Warning: the card's state changed"
            0x62 -> "Warning: the card's state is unchanged"
            0x64 -> "Execution error: the card's state is unchanged"
            0x65 -> "Execution error: the card's state changed"
            0x66 -> "Security-related error"
            0x67 -> "Wrong length"
            0x68 -> "Function in CLA not supported"
            0x69 -> "Command not allowed"
            0x6A -> "Wrong parameters"
            0x90 -> "Success, with a proprietary qualifier"
            else -> "Unknown status"
        }
    }

    private val exact = mapOf(
        0x9000 to "Success",
        0x6200 to "Warning: no information given",
        0x6281 to "Warning: part of the returned data may be corrupted",
        0x6282 to "Warning: end of file reached before Le bytes",
        0x6283 to "Warning: selected file deactivated",
        0x6284 to "Warning: file control information not formatted",
        0x6300 to "Verification failed",
        0x6400 to "Execution error",
        0x6581 to "Memory failure",
        0x6700 to "Wrong length",
        0x6881 to "Logical channel not supported",
        0x6882 to "Secure messaging not supported",
        0x6883 to "Last command of the chain expected",
        0x6884 to "Command chaining not supported",
        0x6981 to "Command incompatible with the file structure",
        0x6982 to "Security status not satisfied",
        0x6983 to "Authentication method blocked",
        0x6984 to "Referenced data not usable",
        0x6985 to "Conditions of use not satisfied",
        0x6986 to "Command not allowed: no current file",
        0x6987 to "Expected secure messaging data objects missing",
        0x6988 to "Incorrect secure messaging data objects",
        0x6A80 to "Incorrect parameters in the data field",
        0x6A81 to "Function not supported",
        0x6A82 to "File or application not found",
        0x6A83 to "Record not found",
        0x6A84 to "Not enough memory space in the file",
        0x6A85 to "Nc inconsistent with TLV structure",
        0x6A86 to "Incorrect parameters P1-P2",
        0x6A87 to "Nc inconsistent with P1-P2",
        0x6A88 to "Referenced data not found",
        0x6A89 to "File already exists",
        0x6A8A to "DF name already exists",
        0x6B00 to "Wrong parameters P1-P2",
        0x6D00 to "Instruction not supported",
        0x6E00 to "Class not supported",
        0x6F00 to "No precise diagnosis",
    )
}
