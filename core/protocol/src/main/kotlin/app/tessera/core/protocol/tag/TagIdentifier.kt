package app.tessera.core.protocol.tag

import app.tessera.core.common.Hex
import app.tessera.core.common.u
import app.tessera.core.model.TagFamily
import app.tessera.core.model.TagIdentification
import app.tessera.core.model.TagTechnology

/** A chip known by its GET_VERSION answer, with the sizes the hex view and the capacity need. */
data class KnownProduct(val name: String, val totalPages: Int, val userBytes: Int)

/** Everything Android told us about a tag that helps to name it. */
data class IdentificationInput(
    val uid: ByteArray?,
    val technologies: List<TagTechnology>,
    val atqa: ByteArray? = null,
    val sak: Int? = null,
    /** The eight bytes an NTAG or Ultralight EV1 returns to GET_VERSION (0x60). */
    val ultralightVersion: ByteArray? = null,
    /** Android's MIFARE Ultralight type: 1 Ultralight, 2 Ultralight C, -1 unknown. */
    val ultralightType: Int? = null,
    /** Android's MIFARE Classic type and size, when that technology is present. */
    val classicSizeBytes: Int? = null,
    val classicType: Int? = null,
    val ndefType: String? = null,
    val felicaSystemCode: ByteArray? = null,
)

/**
 * Works out what a tag is from what was read passively, and says how it knows.
 *
 * Every rule here comes from published data sheets and application notes (NXP AN10833 for
 * ATQA/SAK, the NTAG and Ultralight EV1 data sheets for GET_VERSION, the ISO/IEC 7816-6
 * manufacturer register). When the evidence does not pin a chip down, the name stays empty and
 * only the family is given; a confident wrong answer would be worse than none.
 */
object TagIdentifier {

    fun identify(input: IdentificationInput): TagIdentification {
        val manufacturer = manufacturerOf(input)
        val techs = input.technologies

        input.ultralightVersion?.let(::productFromVersion)?.let { product ->
            return TagIdentification(product.name, manufacturer ?: "NXP Semiconductors", TagFamily.Type2, "GET_VERSION")
        }

        if (TagTechnology.MifareClassic in techs) {
            val name = when (input.classicSizeBytes) {
                320 -> "MIFARE Classic Mini"
                1024 -> "MIFARE Classic 1K"
                2048 -> "MIFARE Classic 2K"
                4096 -> "MIFARE Classic 4K"
                else -> "MIFARE Classic"
            }
            val variant = when (input.classicType) {
                1 -> "$name (MIFARE Plus)"
                2 -> "$name (MIFARE Pro)"
                else -> name
            }
            return TagIdentification(variant, manufacturer ?: "NXP Semiconductors", TagFamily.MifareClassic, "Android MIFARE Classic type and size")
        }

        if (TagTechnology.NfcV in techs) {
            return TagIdentification(nfcvChip(input.uid), manufacturer, TagFamily.Type5, if (manufacturer != null) "UID manufacturer byte" else null)
        }

        if (TagTechnology.NfcF in techs) {
            val lite = input.felicaSystemCode?.let { Hex.encode(it) } == "88B4"
            return TagIdentification(if (lite) "FeliCa Lite" else "FeliCa", manufacturer ?: "Sony", TagFamily.Type3, "NFC-F system code")
        }

        if (TagTechnology.MifareUltralight in techs) {
            val name = when (input.ultralightType) {
                1 -> "MIFARE Ultralight family"
                2 -> "MIFARE Ultralight C"
                else -> null
            }
            return TagIdentification(name, manufacturer, TagFamily.Type2, "Android MIFARE Ultralight type")
        }

        val sak = input.sak
        val atqa = input.atqa?.let { Hex.encode(it) }
        if (input.ndefType == "org.nfcforum.ndef.type1" || atqa == "0C00") {
            return TagIdentification("Topaz / Jewel", manufacturer, TagFamily.Type1, "ATQA $atqa")
        }
        if (TagTechnology.IsoDep in techs) {
            return TagIdentification(null, manufacturer, TagFamily.Type4, sak?.let { "SAK 0x%02X: ISO/IEC 14443-4".format(it) } ?: "ISO-DEP")
        }
        if (sak != null) {
            classifySak(sak)?.let { (name, family) ->
                return TagIdentification(name, manufacturer, family, "SAK 0x%02X".format(sak))
            }
        }
        return TagIdentification(null, manufacturer, TagFamily.Unknown, null)
    }

    /** NXP AN10833: the SAK byte classifies ISO/IEC 14443-A chips. */
    fun classifySak(sak: Int): Pair<String?, TagFamily>? = when (sak) {
        0x00 -> "MIFARE Ultralight / NTAG family" to TagFamily.Type2
        0x08 -> "MIFARE Classic 1K" to TagFamily.MifareClassic
        0x09 -> "MIFARE Classic Mini" to TagFamily.MifareClassic
        0x18 -> "MIFARE Classic 4K" to TagFamily.MifareClassic
        0x10 -> "MIFARE Plus 2K (SL2)" to TagFamily.MifareClassic
        0x11 -> "MIFARE Plus 4K (SL2)" to TagFamily.MifareClassic
        0x20 -> null to TagFamily.Type4
        0x28 -> "SmartMX with MIFARE Classic 1K" to TagFamily.Type4
        0x38 -> "SmartMX with MIFARE Classic 4K" to TagFamily.Type4
        else -> null
    }

    /**
     * NTAG and MIFARE Ultralight EV1 GET_VERSION: byte 1 vendor, 2 product type, 3 subtype,
     * 6 storage size. Sizes are the data sheets' user memory and total page count.
     */
    fun productFromVersion(version: ByteArray): KnownProduct? {
        if (version.size < 8 || version[1].u() != 0x04) return null
        val type = version[2].u()
        val subtype = version[3].u()
        val storage = version[6].u()
        return when (type) {
            0x04 -> when {
                subtype == 0x05 && storage == 0x13 -> KnownProduct("NTAG I2C 1k", 231, 888)
                subtype == 0x05 && storage == 0x15 -> KnownProduct("NTAG I2C 2k", 231, 1904)
                storage == 0x0B -> KnownProduct("NTAG210", 20, 48)
                storage == 0x0E -> KnownProduct("NTAG212", 41, 128)
                storage == 0x0F -> KnownProduct("NTAG213", 45, 144)
                storage == 0x11 -> KnownProduct("NTAG215", 135, 504)
                storage == 0x13 -> KnownProduct("NTAG216", 231, 888)
                else -> null
            }
            0x03 -> when (storage) {
                0x0B -> KnownProduct("MIFARE Ultralight EV1 (MF0UL11)", 20, 48)
                0x0E -> KnownProduct("MIFARE Ultralight EV1 (MF0UL21)", 41, 128)
                else -> null
            }
            else -> null
        }
    }

    private fun manufacturerOf(input: IdentificationInput): String? {
        val uid = input.uid ?: return null
        return when {
            // ISO/IEC 15693: the UID arrives least significant byte first; E0 then the manufacturer.
            TagTechnology.NfcV in input.technologies && uid.size == 8 && uid[7].u() == 0xE0 -> MANUFACTURERS[uid[6].u()]
            // ISO/IEC 14443-A double and triple size UIDs start with the manufacturer code. Four-byte
            // UIDs do not: they are NUIDs or random (0x08), so nothing is read from them.
            TagTechnology.NfcA in input.technologies && (uid.size == 7 || uid.size == 10) -> MANUFACTURERS[uid[0].u()]
            else -> null
        }
    }

    private fun nfcvChip(uid: ByteArray?): String? {
        if (uid == null || uid.size != 8 || uid[7].u() != 0xE0) return null
        return when (uid[6].u()) {
            0x04 -> when (uid[5].u()) {
                0x01 -> "NXP ICODE SLI / SLIX"
                0x02 -> "NXP ICODE SLI-S / SLIX-S"
                0x03 -> "NXP ICODE SLI-L / SLIX-L"
                else -> "NXP ICODE"
            }
            0x07 -> "TI Tag-it HF-I"
            0x02 -> "ST ISO 15693 (ST25 / LRi)"
            0x16 -> "EM Microelectronic ISO 15693"
            else -> null
        }
    }

    /** ISO/IEC 7816-6 IC manufacturer register: only the entries this app can vouch for. */
    private val MANUFACTURERS = mapOf(
        0x01 to "Motorola",
        0x02 to "STMicroelectronics",
        0x03 to "Hitachi",
        0x04 to "NXP Semiconductors",
        0x05 to "Infineon Technologies",
        0x06 to "Cylink",
        0x07 to "Texas Instruments",
        0x08 to "Fujitsu",
        0x09 to "Matsushita",
        0x0A to "NEC",
        0x0B to "Oki Electric",
        0x0C to "Toshiba",
        0x0D to "Mitsubishi Electric",
        0x0E to "Samsung",
        0x0F to "Hynix",
        0x10 to "LG Semiconductors",
        0x12 to "INSIDE Secure",
        0x15 to "Atmel",
        0x16 to "EM Microelectronic-Marin",
        0x1A to "Sony",
    )
}
