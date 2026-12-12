package app.tessera.core.model

import kotlinx.serialization.Serializable

/**
 * Everything one tap read from a tag, frozen at that moment.
 *
 * Held in memory for the screens. It reaches storage only through the history, and only in the
 * parts the owner allowed: see `RecordScanUseCase`.
 */
@Serializable
data class TagSnapshot(
    /** Random, generated per read; identifies this snapshot, never the tag. */
    val id: String,
    val scannedAt: Long,
    /**
     * The identifier Android reports for the tag. Some cards (passports, bank cards, many phones'
     * emulated cards) give a new random one on every tap, so it does not always identify a tag.
     */
    val uidHex: String?,
    val technologies: List<TagTechnology>,
    val identification: TagIdentification,
    val details: List<TechDetail>,
    val ndef: NdefInfo?,
    val memory: MemoryDump?,
    val warnings: List<ReadWarning> = emptyList(),
    val readDurationMs: Long = 0,
) {
    fun has(technology: TagTechnology): Boolean = technology in technologies

    inline fun <reified T : TechDetail> detail(): T? = details.filterIsInstance<T>().firstOrNull()
}

/** What the tag most likely is, and how that was worked out. */
@Serializable
data class TagIdentification(
    /** A chip name such as "NTAG215", when the evidence pins it down. */
    val chipName: String?,
    val manufacturer: String?,
    val family: TagFamily,
    /** The evidence: "GET_VERSION", "SAK 0x08", "UID manufacturer byte"... */
    val basis: String?,
)

/** NFC Forum tag types, plus MIFARE Classic, which is not one. */
@Serializable
enum class TagFamily(val label: String) {
    Type1("NFC Forum Type 1"),
    Type2("NFC Forum Type 2"),
    Type3("NFC Forum Type 3"),
    Type4("NFC Forum Type 4"),
    Type5("NFC Forum Type 5"),
    MifareClassic("MIFARE Classic"),
    Unknown("Unknown"),
}

@Serializable
data class NdefInfo(
    /** Android's tag type string, e.g. `org.nfcforum.ndef.type2`. */
    val type: String,
    /** The largest NDEF message the tag can hold, in bytes. */
    val maxSize: Int,
    val writable: Boolean,
    val canMakeReadOnly: Boolean,
    /** Null when the tag is formatted for NDEF but holds no message. */
    val message: NdefMessageInfo?,
    val readError: String? = null,
)

/** Raw memory, where the technology lets it be read without any key. */
@Serializable
data class MemoryDump(
    val kind: MemoryKind,
    /** Bytes per page or block. */
    val unitSize: Int,
    val units: List<MemoryUnit>,
    /** How many units the chip has, when known; more than [units] when reading stopped early. */
    val totalUnits: Int? = null,
)

@Serializable
enum class MemoryKind { Pages, Blocks, Sectors }

@Serializable
data class MemoryUnit(
    val index: Int,
    /** Null when the unit could not be read (protected, or past the end). */
    val hex: String?,
    val role: MemoryRole = MemoryRole.Data,
    /** For MIFARE Classic: the sector the block belongs to. */
    val sector: Int? = null,
)

/** What a page or block is for, in a Type 2 layout, so the hex view can label it. */
@Serializable
enum class MemoryRole { Uid, Lock, CapabilityContainer, Data, Config, SectorTrailer, Manufacturer }

@Serializable
data class ReadWarning(val code: WarningCode, val detail: String? = null)

@Serializable
enum class WarningCode {
    /** The tag said it holds NDEF, but reading the message failed. */
    NdefReadFailed,
    /** Memory reading stopped before the end: the rest is protected or out of range. */
    MemoryPartiallyRead,
    /** The tag left the field before every technology was read. */
    TagLostDuringRead,
    /** A technology's details could not be read. */
    TechnologyFailed,
    /** MIFARE Classic needs an NXP controller; this phone reports it cannot read it. */
    ClassicUnsupportedByDevice,
    /** The NDEF bytes were malformed; what could be parsed is shown. */
    NdefMalformed,
}

/** Per-technology details, as Android exposes them. */
@Serializable
sealed interface TechDetail {
    val technology: TagTechnology

    @Serializable
    data class NfcA(val atqaHex: String, val sak: Int, val maxTransceiveLength: Int, val timeoutMs: Int?) : TechDetail {
        override val technology get() = TagTechnology.NfcA
    }

    @Serializable
    data class NfcB(val applicationDataHex: String, val protocolInfoHex: String, val maxTransceiveLength: Int) : TechDetail {
        override val technology get() = TagTechnology.NfcB
    }

    @Serializable
    data class NfcF(val manufacturerHex: String, val systemCodeHex: String, val maxTransceiveLength: Int, val timeoutMs: Int?) : TechDetail {
        override val technology get() = TagTechnology.NfcF
    }

    @Serializable
    data class NfcV(
        val dsfId: Int,
        val responseFlags: Int,
        val maxTransceiveLength: Int,
        val blockSize: Int? = null,
        val blockCount: Int? = null,
        val icReference: Int? = null,
        val afi: Int? = null,
    ) : TechDetail {
        override val technology get() = TagTechnology.NfcV
    }

    @Serializable
    data class IsoDep(
        val historicalBytesHex: String?,
        val hiLayerResponseHex: String?,
        val extendedLengthApdu: Boolean,
        val maxTransceiveLength: Int,
        val timeoutMs: Int?,
    ) : TechDetail {
        override val technology get() = TagTechnology.IsoDep
    }

    @Serializable
    data class Ndef(val type: String, val maxSize: Int, val writable: Boolean, val canMakeReadOnly: Boolean) : TechDetail {
        override val technology get() = TagTechnology.Ndef
    }

    @Serializable
    data object NdefFormatable : TechDetail {
        override val technology get() = TagTechnology.NdefFormatable
    }

    @Serializable
    data class MifareUltralight(
        val type: String,
        val versionHex: String? = null,
        val productName: String? = null,
        val userMemoryBytes: Int? = null,
    ) : TechDetail {
        override val technology get() = TagTechnology.MifareUltralight
    }

    @Serializable
    data class MifareClassic(
        val type: String,
        val sizeBytes: Int,
        val sectorCount: Int,
        val blockCount: Int,
        val deviceSupported: Boolean,
    ) : TechDetail {
        override val technology get() = TagTechnology.MifareClassic
    }

    @Serializable
    data class NfcBarcode(val type: String, val barcodeHex: String) : TechDetail {
        override val technology get() = TagTechnology.NfcBarcode
    }
}
