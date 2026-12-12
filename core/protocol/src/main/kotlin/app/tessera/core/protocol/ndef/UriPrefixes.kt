package app.tessera.core.protocol.ndef

/**
 * The URI abbreviation table of the NFC Forum URI Record Type Definition: the first payload byte
 * stands for one of these prefixes, which saves bytes on small tags.
 */
object UriPrefixes {

    val table: List<String> = listOf(
        "", "http://www.", "https://www.", "http://", "https://", "tel:", "mailto:",
        "ftp://anonymous:anonymous@", "ftp://ftp.", "ftps://", "sftp://", "smb://", "nfs://",
        "ftp://", "dav://", "news:", "telnet://", "imap:", "rtsp://", "urn:", "pop:", "sip:",
        "sips:", "tftp:", "btspp://", "btl2cap://", "btgoep://", "tcpobex://", "irdaobex://",
        "file://", "urn:epc:id:", "urn:epc:tag:", "urn:epc:pat:", "urn:epc:raw:", "urn:epc:",
        "urn:nfc:",
    )

    fun prefixFor(code: Int): String? = table.getOrNull(code)

    /** The code of the longest prefix [uri] starts with, and what is left after it. */
    fun compress(uri: String): Pair<Int, String> {
        var best = 0
        for (code in 1 until table.size) {
            if (uri.startsWith(table[code]) && table[code].length > table[best].length) best = code
        }
        return best to uri.substring(table[best].length)
    }
}
