package app.tessera.core.protocol.ndef

import app.tessera.core.common.u
import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.WifiAuth

/**
 * Wi-Fi Simple Configuration credentials (`application/vnd.wfa.wsc`), the format phones write
 * when sharing a Wi-Fi network on a tag: TLVs with two-byte types and lengths.
 *
 * Only the fields worth showing are read. The network key is a password; it is returned so the
 * inspector can reveal it on request, and every screen masks it until then.
 */
object WifiSimpleConfig {

    const val MIME_TYPE = "application/vnd.wfa.wsc"

    private const val CREDENTIAL = 0x100E
    private const val SSID = 0x1045
    private const val AUTH_TYPE = 0x1003
    private const val ENCRYPTION_TYPE = 0x100F
    private const val NETWORK_KEY = 0x1027
    private const val NETWORK_INDEX = 0x1026
    private const val MAC_ADDRESS = 0x1020
    private const val VERSION = 0x104A
    private const val VENDOR_EXTENSION = 0x1049

    /**
     * A credential as Android's own Wi-Fi sharing writes it: version 1.0, the credential (network
     * index, SSID, authentication, encryption, key, broadcast MAC address) and the WFA vendor
     * extension announcing version 2.0.
     */
    fun encode(ssid: ByteArray, auth: WifiAuth, key: ByteArray): ByteArray {
        val credential = tlv(NETWORK_INDEX, byteArrayOf(1)) +
            tlv(SSID, ssid) +
            tlv(AUTH_TYPE, short(auth.authType)) +
            tlv(ENCRYPTION_TYPE, short(auth.encryptionType)) +
            tlv(NETWORK_KEY, key) +
            tlv(MAC_ADDRESS, ByteArray(6) { 0xFF.toByte() })
        val wfaVersion2 = byteArrayOf(0x00, 0x37, 0x2A, 0x00, 0x01, 0x20)
        return tlv(VERSION, byteArrayOf(0x10)) + tlv(CREDENTIAL, credential) + tlv(VENDOR_EXTENSION, wfaVersion2)
    }

    private fun tlv(type: Int, value: ByteArray): ByteArray = short(type) + short(value.size) + value

    private fun short(value: Int): ByteArray = byteArrayOf((value shr 8).toByte(), value.toByte())

    fun parse(payload: ByteArray): DecodedPayload.WifiCredential? {
        val top = tlvs(payload) ?: return null
        val credential = top[CREDENTIAL]?.let(::tlvs) ?: top
        val ssid = credential[SSID]?.let { it.decodeStrict(Charsets.UTF_8) ?: String(it, Charsets.ISO_8859_1) }
        val auth = credential[AUTH_TYPE]?.toShort()?.let(::authName)
        val encryption = credential[ENCRYPTION_TYPE]?.toShort()?.let(::encryptionName)
        val key = credential[NETWORK_KEY]?.let { it.decodeStrict(Charsets.UTF_8) ?: String(it, Charsets.ISO_8859_1) }
        if (ssid == null && auth == null && key == null) return null
        return DecodedPayload.WifiCredential(ssid, auth, encryption, key)
    }

    private fun tlvs(bytes: ByteArray): Map<Int, ByteArray>? {
        val out = mutableMapOf<Int, ByteArray>()
        var pos = 0
        while (pos + 4 <= bytes.size) {
            val type = (bytes[pos].u() shl 8) or bytes[pos + 1].u()
            val length = (bytes[pos + 2].u() shl 8) or bytes[pos + 3].u()
            pos += 4
            if (pos + length > bytes.size) return if (out.isEmpty()) null else out
            out.putIfAbsent(type, bytes.copyOfRange(pos, pos + length))
            pos += length
        }
        return out.takeIf { it.isNotEmpty() }
    }

    private fun ByteArray.toShort(): Int? = if (size == 2) (this[0].u() shl 8) or this[1].u() else null

    private fun authName(value: Int): String = when (value) {
        0x0001 -> "Open"
        0x0002 -> "WPA-Personal"
        0x0004 -> "Shared"
        0x0008 -> "WPA-Enterprise"
        0x0010 -> "WPA2-Enterprise"
        0x0020 -> "WPA2-Personal"
        0x0022 -> "WPA/WPA2-Personal"
        else -> "0x%04X".format(value)
    }

    private fun encryptionName(value: Int): String = when (value) {
        0x0001 -> "None"
        0x0002 -> "WEP"
        0x0004 -> "TKIP"
        0x0008 -> "AES"
        0x000C -> "AES/TKIP"
        else -> "0x%04X".format(value)
    }
}
