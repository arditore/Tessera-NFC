package app.tessera.core.protocol.tag

import app.tessera.core.common.u
import app.tessera.core.model.MemoryRole

/** The capability container in page 3 of a Type 2 tag (NFC Forum T2T 6.1). */
data class Type2CapabilityContainer(
    val version: String,
    /** The NDEF data area, in bytes (the CC stores it divided by 8). */
    val dataAreaBytes: Int,
    val readOnly: Boolean,
) {
    companion object {
        /** [page3] is the four bytes of page 3; anything not starting with the NDEF magic E1 is not a CC. */
        fun parse(page3: ByteArray): Type2CapabilityContainer? {
            if (page3.size < 4 || page3[0].u() != 0xE1) return null
            val version = page3[1].u()
            return Type2CapabilityContainer(
                version = "${version ushr 4}.${version and 0x0F}",
                dataAreaBytes = page3[2].u() * 8,
                // Low nibble: write access, 0x0 granted, anything else (0xF in practice) refused.
                readOnly = page3[3].u() and 0x0F != 0,
            )
        }
    }
}

object Type2Layout {

    /** Pages read with one READ command. */
    const val PAGES_PER_READ = 4
    const val PAGE_SIZE = 4

    /**
     * What page [index] holds: pages 0-1 the serial number, page 2 its check byte and the static
     * lock bytes, page 3 the capability container, then user data, then configuration (dynamic
     * lock bytes, CFG, password) up to [totalPages].
     */
    fun roleOf(index: Int, dataAreaBytes: Int?, totalPages: Int?): MemoryRole {
        val dataEnd = dataAreaBytes?.let { 4 + it / PAGE_SIZE }
        return when {
            index <= 1 -> MemoryRole.Uid
            index == 2 -> MemoryRole.Lock
            index == 3 -> MemoryRole.CapabilityContainer
            dataEnd != null && index >= dataEnd && (totalPages == null || index < totalPages) -> MemoryRole.Config
            else -> MemoryRole.Data
        }
    }

    /**
     * Finds the NDEF message TLV (type 0x03) in a Type 2 tag's data area (page 4 onwards) and
     * returns its value: the raw NDEF bytes. Used when Android itself refuses to parse a tag's
     * message, so that the inspector can still show what is there and what is wrong with it.
     *
     * TLVs (NFC Forum T2T 2.3): NULL (0x00) has no length, Terminator (0xFE) ends the area, the
     * others carry a one-byte length, or 0xFF followed by a two-byte length.
     */
    fun extractNdefTlv(dataArea: ByteArray): ByteArray? {
        var pos = 0
        while (pos < dataArea.size) {
            val type = dataArea[pos].u()
            if (type == 0x00) {
                pos++
                continue
            }
            if (type == 0xFE) return null
            if (pos + 1 >= dataArea.size) return null
            var length = dataArea[pos + 1].u()
            var valueStart = pos + 2
            if (length == 0xFF) {
                if (pos + 3 >= dataArea.size) return null
                length = (dataArea[pos + 2].u() shl 8) or dataArea[pos + 3].u()
                valueStart = pos + 4
            }
            if (type == 0x03) {
                val end = minOf(valueStart + length, dataArea.size)
                return dataArea.copyOfRange(valueStart, end)
            }
            pos = valueStart + length
        }
        return null
    }

    /**
     * How many pages to read when GET_VERSION gave no answer: Android's own type for the
     * original Ultralight (16 pages) and Ultralight C (48), or the data area from the CC plus the
     * four header pages. Reading further on those chips wraps around to page 0.
     */
    fun fallbackPageCount(ultralightType: Int?, cc: Type2CapabilityContainer?): Int? = when {
        ultralightType == 1 && (cc == null || cc.dataAreaBytes <= 48) -> 16
        ultralightType == 2 -> 48
        cc != null -> 4 + cc.dataAreaBytes / PAGE_SIZE
        else -> null
    }
}
