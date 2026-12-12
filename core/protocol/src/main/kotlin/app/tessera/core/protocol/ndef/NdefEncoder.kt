package app.tessera.core.protocol.ndef

import java.io.ByteArrayOutputStream

/** A record to be encoded: its TNF and three byte fields. */
class RawRecord(val tnf: Int, val type: ByteArray = EMPTY, val id: ByteArray = EMPTY, val payload: ByteArray = EMPTY) {
    companion object {
        private val EMPTY = ByteArray(0)

        /** The record written to erase a tag: TNF Empty, no fields. Encodes to `D0 00 00`. */
        val Empty = RawRecord(tnf = 0)
    }
}

/**
 * Encodes records into an NDEF message, setting the flags NDEF requires: message begin on the
 * first record, message end on the last, the short-record form whenever a payload fits in one
 * length byte, and the ID-length flag only when there is an ID.
 */
object NdefEncoder {

    fun encode(records: List<RawRecord>): ByteArray {
        require(records.isNotEmpty()) { "An NDEF message has at least one record." }
        val out = ByteArrayOutputStream()
        records.forEachIndexed { index, record ->
            require(record.type.size <= 255) { "Type longer than 255 bytes." }
            require(record.id.size <= 255) { "ID longer than 255 bytes." }
            val shortRecord = record.payload.size <= 255
            var header = record.tnf and 0x07
            if (index == 0) header = header or 0x80
            if (index == records.lastIndex) header = header or 0x40
            if (shortRecord) header = header or 0x10
            if (record.id.isNotEmpty()) header = header or 0x08
            out.write(header)
            out.write(record.type.size)
            if (shortRecord) {
                out.write(record.payload.size)
            } else {
                val n = record.payload.size
                out.write(n ushr 24 and 0xFF)
                out.write(n ushr 16 and 0xFF)
                out.write(n ushr 8 and 0xFF)
                out.write(n and 0xFF)
            }
            if (record.id.isNotEmpty()) out.write(record.id.size)
            out.write(record.type)
            out.write(record.id)
            out.write(record.payload)
        }
        return out.toByteArray()
    }

    /** The message that erases a tag: one empty record. */
    fun emptyMessage(): ByteArray = encode(listOf(RawRecord.Empty))
}
