package app.tessera.core.protocol.apdu

import app.tessera.core.common.u

/**
 * Ready-made commands for the APDU console: the NFC Forum Type 4 Tag sequence that reads an NDEF
 * file, step by step, and GET CHALLENGE.
 *
 * Deliberately nothing aimed at payment, identity or access cards: the console sends what the
 * owner types, and the card's own access control decides what it answers. No preset here reads a
 * credential.
 */
enum class ApduPreset(val label: String, val hex: String, val explanation: String) {
    SelectNdefApplication(
        "SELECT NDEF app",
        "00A4040007D276000085010100",
        "Selects the NFC Forum Type 4 Tag application (AID D2760000850101).",
    ),
    SelectCapabilityContainer(
        "SELECT CC",
        "00A4000C02E103",
        "Selects the capability container file (E103) of the NDEF application.",
    ),
    ReadCapabilityContainer(
        "READ CC",
        "00B000000F",
        "Reads the first 15 bytes of the selected file: the capability container after SELECT CC.",
    ),
    SelectNdefFile(
        "SELECT NDEF file",
        "00A4000C02E104",
        "Selects the NDEF file (E104, the usual identifier; the capability container gives the real one).",
    ),
    ReadNdefLength(
        "READ NLEN",
        "00B0000002",
        "Reads the two-byte NDEF message length from the selected NDEF file.",
    ),
    GetChallenge(
        "GET CHALLENGE",
        "0084000008",
        "Asks the card for 8 random bytes. Harmless, and supported by many cards.",
    ),
}

/** The capability container of a Type 4 Tag (NFC Forum T4T 5.1), decoded for the console. */
data class Type4CapabilityContainer(
    val length: Int,
    val mappingVersion: String,
    val maxReadSize: Int,
    val maxCommandSize: Int,
    val ndefFileId: String?,
    val ndefMaxSize: Int?,
    val readAccess: Int?,
    val writeAccess: Int?,
) {
    companion object {
        fun parse(data: ByteArray): Type4CapabilityContainer? {
            if (data.size < 7) return null
            val length = (data[0].u() shl 8) or data[1].u()
            val version = data[2].u()
            val tlvOk = data.size >= 15 && data[7].u() == 0x04 && data[8].u() >= 6
            return Type4CapabilityContainer(
                length = length,
                mappingVersion = "${version ushr 4}.${version and 0x0F}",
                maxReadSize = (data[3].u() shl 8) or data[4].u(),
                maxCommandSize = (data[5].u() shl 8) or data[6].u(),
                ndefFileId = if (tlvOk) "%02X%02X".format(data[9].u(), data[10].u()) else null,
                ndefMaxSize = if (tlvOk) (data[11].u() shl 8) or data[12].u() else null,
                readAccess = if (tlvOk) data[13].u() else null,
                writeAccess = if (tlvOk) data[14].u() else null,
            )
        }
    }
}
