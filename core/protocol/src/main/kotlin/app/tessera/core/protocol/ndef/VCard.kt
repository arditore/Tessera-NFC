package app.tessera.core.protocol.ndef

/** A minimal vCard 3.0 (RFC 2426): the fields a contact tag usually carries. */
object VCard {
    const val MIME_TYPE = "text/vcard"

    fun encode(name: String, phone: String, email: String, organization: String, url: String): String = buildString {
        append("BEGIN:VCARD\r\nVERSION:3.0\r\n")
        // FN is required; N too in 3.0. The full name goes in N's family slot, which every
        // address book shows as typed, rather than guessing which word is the surname.
        append("FN:").append(escape(name)).append("\r\n")
        append("N:").append(escape(name)).append(";;;;\r\n")
        if (phone.isNotEmpty()) append("TEL:").append(escape(phone)).append("\r\n")
        if (email.isNotEmpty()) append("EMAIL:").append(escape(email)).append("\r\n")
        if (organization.isNotEmpty()) append("ORG:").append(escape(organization)).append("\r\n")
        if (url.isNotEmpty()) append("URL:").append(escape(url)).append("\r\n")
        append("END:VCARD\r\n")
    }

    private fun escape(value: String): String = value
        .replace("\\", "\\\\")
        .replace(",", "\\,")
        .replace(";", "\\;")
        .replace("\r\n", "\\n")
        .replace("\n", "\\n")
}
