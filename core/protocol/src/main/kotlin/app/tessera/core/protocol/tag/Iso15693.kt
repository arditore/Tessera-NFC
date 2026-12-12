package app.tessera.core.protocol.tag

import app.tessera.core.common.u

/** What GET SYSTEM INFORMATION returned. Every field is optional in the standard. */
data class Iso15693SystemInfo(
    val dsfId: Int?,
    val afi: Int?,
    val blockCount: Int?,
    val blockSize: Int?,
    val icReference: Int?,
)

/**
 * ISO/IEC 15693-3 read commands, built for Android's NfcV.transceive (which adds the CRC).
 * Only reads: GET SYSTEM INFORMATION and READ SINGLE BLOCK.
 *
 * Commands are addressed to the tag's UID when one is given, so no other tag in the field
 * answers; a few tags refuse addressed mode, and are asked again without the UID.
 */
object Iso15693 {

    /** High data rate, addressed. */
    private const val FLAGS_ADDRESSED = 0x22

    /** High data rate, not addressed: whichever tag is in the field answers. */
    private const val FLAGS_UNADDRESSED = 0x02
    private const val GET_SYSTEM_INFO = 0x2B
    private const val READ_SINGLE_BLOCK = 0x20

    fun getSystemInfo(uid: ByteArray?): ByteArray = header(GET_SYSTEM_INFO, uid)

    fun readSingleBlock(uid: ByteArray?, block: Int): ByteArray = header(READ_SINGLE_BLOCK, uid) + byteArrayOf(block.toByte())

    private fun header(command: Int, uid: ByteArray?): ByteArray =
        if (uid != null) {
            byteArrayOf(FLAGS_ADDRESSED.toByte(), command.toByte()) + uid
        } else {
            byteArrayOf(FLAGS_UNADDRESSED.toByte(), command.toByte())
        }

    /** True when the response's error flag is set (its second byte is then the error code). */
    fun isError(response: ByteArray): Boolean = response.isEmpty() || response[0].u() and 0x01 != 0

    fun parseSystemInfo(response: ByteArray): Iso15693SystemInfo? {
        // flags, info flags, 8-byte UID, then the optional fields the info flags announce.
        if (isError(response) || response.size < 10) return null
        val info = response[1].u()
        var pos = 10
        fun next(): Int? = if (pos < response.size) response[pos++].u() else null
        val dsfId = if (info and 0x01 != 0) next() else null
        val afi = if (info and 0x02 != 0) next() else null
        var blockCount: Int? = null
        var blockSize: Int? = null
        if (info and 0x04 != 0) {
            blockCount = next()?.plus(1)
            blockSize = next()?.let { (it and 0x1F) + 1 }
        }
        val ic = if (info and 0x08 != 0) next() else null
        return Iso15693SystemInfo(dsfId, afi, blockCount, blockSize, ic)
    }

    /** The block's data, without the flags byte; null when the tag answered with an error. */
    fun blockData(response: ByteArray): ByteArray? =
        if (isError(response) || response.size < 2) null else response.copyOfRange(1, response.size)
}
