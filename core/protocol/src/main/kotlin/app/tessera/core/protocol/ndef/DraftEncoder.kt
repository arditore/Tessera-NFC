package app.tessera.core.protocol.ndef

import app.tessera.core.common.Hex
import app.tessera.core.common.toHex
import app.tessera.core.model.DraftField
import app.tessera.core.model.DraftIssue
import app.tessera.core.model.DraftProblem
import app.tessera.core.model.DraftValidation
import app.tessera.core.model.NdefDraft
import app.tessera.core.model.PayloadFormat
import app.tessera.core.model.RecordDraft
import app.tessera.core.model.Tnf
import app.tessera.core.model.WifiAuth
import java.net.URI
import java.net.URISyntaxException

/**
 * Checks a draft field by field and, when nothing is wrong, encodes it into the exact NDEF bytes
 * that will be written. The same bytes are shown in the preview, compared with the tag's capacity
 * and compared again when the tag is read back: what is previewed is what is written.
 */
object DraftEncoder {

    /** Generous for a tag (the largest common ones hold under 8 KB) and safe for memory. */
    const val MAX_PAYLOAD = 32 * 1024

    private val LANGUAGE = Regex("^[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8})*$")
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
    private val MIME = Regex("^[a-z0-9][a-z0-9!#$&^_.+-]{0,126}/[a-z0-9][a-z0-9!#$&^_.+-]{0,126}$")
    private val DOMAIN = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")
    private val EXTERNAL_TYPE = Regex("^[a-z0-9][a-z0-9._-]*$")
    private val PACKAGE = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
    private val PHONE = Regex("^\\+?[0-9*#][0-9*#]{1,31}$")
    private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    private val HEX_KEY = Regex("^[0-9A-Fa-f]{64}$")
    private val DECIMAL = Regex("^-?[0-9]+(\\.[0-9]+)?$")

    fun validate(draft: NdefDraft): DraftValidation {
        if (draft.records.isEmpty()) {
            return DraftValidation(listOf(DraftIssue(null, DraftField.Message, DraftProblem.NoRecords)), null, null)
        }
        val issues = mutableListOf<DraftIssue>()
        val raws = draft.records.map { record ->
            val collector = Issues(record.id)
            val raw = encode(record, collector)
            issues += collector.list
            raw
        }
        if (issues.isNotEmpty() || raws.any { it == null }) return DraftValidation(issues, null, null)
        val bytes = NdefEncoder.encode(raws.filterNotNull())
        return DraftValidation(emptyList(), bytes.toHex(), bytes.size)
    }

    private class Issues(val recordId: String) {
        val list = mutableListOf<DraftIssue>()
        fun add(field: DraftField, problem: DraftProblem) {
            list += DraftIssue(recordId, field, problem)
        }
    }

    private fun encode(record: RecordDraft, issues: Issues): RawRecord? = when (record) {
        is RecordDraft.Text -> text(record, issues)
        is RecordDraft.Url -> url(record, issues)
        is RecordDraft.Uri -> uri(record, issues)
        is RecordDraft.Phone -> phone(record, issues)
        is RecordDraft.Email -> email(record, issues)
        is RecordDraft.Sms -> sms(record, issues)
        is RecordDraft.Geo -> geo(record, issues)
        is RecordDraft.Wifi -> wifi(record, issues)
        is RecordDraft.Contact -> contact(record, issues)
        is RecordDraft.Mime -> mime(record, issues)
        is RecordDraft.External -> external(record, issues)
        is RecordDraft.AndroidApp -> androidApp(record, issues)
        is RecordDraft.Custom -> custom(record, issues)
    }

    private fun text(record: RecordDraft.Text, issues: Issues): RawRecord? {
        val language = record.languageCode.trim()
        val languageBytes = language.toByteArray(Charsets.US_ASCII)
        if (!LANGUAGE.matches(language) || languageBytes.size > 0x3F) issues.add(DraftField.Language, DraftProblem.InvalidLanguage)
        if (record.text.isEmpty()) issues.add(DraftField.Text, DraftProblem.Empty)
        val textBytes = record.text.toByteArray(if (record.utf16) Charsets.UTF_16BE else Charsets.UTF_8)
        if (textBytes.size + languageBytes.size + 1 > MAX_PAYLOAD) issues.add(DraftField.Text, DraftProblem.TooLong)
        if (issues.list.isNotEmpty()) return null
        val status = (if (record.utf16) 0x80 else 0x00) or languageBytes.size
        return RawRecord(Tnf.WellKnown.value, "T".ascii(), payload = byteArrayOf(status.toByte()) + languageBytes + textBytes)
    }

    /** A web address. Typed without a scheme ("example.com"), it is taken as https. */
    fun normalizeUrl(input: String): String {
        val trimmed = input.trim()
        return if (SCHEME.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
    }

    private fun url(record: RecordDraft.Url, issues: Issues): RawRecord? {
        if (record.url.isBlank()) {
            issues.add(DraftField.Url, DraftProblem.Empty)
            return null
        }
        val url = normalizeUrl(record.url).withLowerCaseScheme()
        val valid = url.none { it.isWhitespace() } && try {
            val parsed = URI(url)
            (parsed.scheme == "http" || parsed.scheme == "https") && !parsed.rawAuthority.isNullOrBlank()
        } catch (_: URISyntaxException) {
            false
        }
        if (!valid) {
            issues.add(DraftField.Url, DraftProblem.InvalidUrl)
            return null
        }
        return uriRecord(url, issues, DraftField.Url)
    }

    private fun uri(record: RecordDraft.Uri, issues: Issues): RawRecord? {
        val value = record.uri.trim()
        if (value.isEmpty()) {
            issues.add(DraftField.Uri, DraftProblem.Empty)
            return null
        }
        if (!SCHEME.containsMatchIn(value) || value.any { it.isWhitespace() } || value.substringAfter(':').isEmpty()) {
            issues.add(DraftField.Uri, DraftProblem.InvalidUri)
            return null
        }
        return uriRecord(value.withLowerCaseScheme(), issues, DraftField.Uri)
    }

    private fun uriRecord(value: String, issues: Issues, field: DraftField): RawRecord? {
        val (code, rest) = UriPrefixes.compress(value)
        val payload = byteArrayOf(code.toByte()) + rest.toByteArray(Charsets.UTF_8)
        if (payload.size > MAX_PAYLOAD) {
            issues.add(field, DraftProblem.TooLong)
            return null
        }
        return RawRecord(Tnf.WellKnown.value, "U".ascii(), payload = payload)
    }

    /** Spaces, dots, dashes and brackets are for reading; the dialler wants the digits. */
    fun normalizePhone(input: String): String = input.filterNot { it == ' ' || it == '-' || it == '.' || it == '(' || it == ')' }

    private fun phoneOrNull(input: String, field: DraftField, issues: Issues): String? {
        val number = normalizePhone(input.trim())
        when {
            number.isEmpty() -> issues.add(field, DraftProblem.Empty)
            !PHONE.matches(number) -> issues.add(field, DraftProblem.InvalidPhone)
            else -> return number
        }
        return null
    }

    private fun phone(record: RecordDraft.Phone, issues: Issues): RawRecord? {
        val number = phoneOrNull(record.number, DraftField.Phone, issues) ?: return null
        return uriRecord("tel:$number", issues, DraftField.Phone)
    }

    private fun email(record: RecordDraft.Email, issues: Issues): RawRecord? {
        val address = record.address.trim()
        when {
            address.isEmpty() -> issues.add(DraftField.Email, DraftProblem.Empty)
            !EMAIL.matches(address) -> issues.add(DraftField.Email, DraftProblem.InvalidEmail)
        }
        if (issues.list.isNotEmpty()) return null
        val query = listOfNotNull(
            record.subject.takeIf { it.isNotBlank() }?.let { "subject=" + percentEncode(it) },
            record.body.takeIf { it.isNotBlank() }?.let { "body=" + percentEncode(it) },
        ).joinToString("&")
        return uriRecord("mailto:" + percentEncode(address, keep = "@.+") + (if (query.isEmpty()) "" else "?$query"), issues, DraftField.Email)
    }

    private fun sms(record: RecordDraft.Sms, issues: Issues): RawRecord? {
        val number = phoneOrNull(record.number, DraftField.Phone, issues) ?: return null
        val body = record.body.takeIf { it.isNotBlank() }?.let { "?body=" + percentEncode(it) }.orEmpty()
        return uriRecord("sms:$number$body", issues, DraftField.Phone)
    }

    private fun geo(record: RecordDraft.Geo, issues: Issues): RawRecord? {
        val lat = coordinate(record.latitude, 90.0, DraftField.Latitude, issues)
        val lon = coordinate(record.longitude, 180.0, DraftField.Longitude, issues)
        if (lat == null || lon == null) return null
        return uriRecord("geo:$lat,$lon", issues, DraftField.Latitude)
    }

    /** Accepts a comma as the decimal mark, as many keyboards type it; writes a dot, as RFC 5870 requires. */
    private fun coordinate(input: String, limit: Double, field: DraftField, issues: Issues): String? {
        val text = input.trim().replace(',', '.')
        if (text.isEmpty()) {
            issues.add(field, DraftProblem.Empty)
            return null
        }
        val value = text.toDoubleOrNull()
        if (value == null || value.isNaN() || value < -limit || value > limit || !DECIMAL.matches(text)) {
            issues.add(field, DraftProblem.InvalidCoordinate)
            return null
        }
        return text
    }

    private fun wifi(record: RecordDraft.Wifi, issues: Issues): RawRecord? {
        val ssid = record.ssid.toByteArray(Charsets.UTF_8)
        when {
            record.ssid.isEmpty() -> issues.add(DraftField.Ssid, DraftProblem.Empty)
            ssid.size > 32 -> issues.add(DraftField.Ssid, DraftProblem.InvalidSsid)
        }
        val open = record.authentication == WifiAuth.Open
        val key = if (open) ByteArray(0) else record.password.toByteArray(Charsets.UTF_8)
        if (!open) {
            val passphrase = record.password.length in 8..63 && record.password.all { it.code in 0x20..0x7E }
            if (record.password.isEmpty()) {
                issues.add(DraftField.Password, DraftProblem.Empty)
            } else if (!passphrase && !HEX_KEY.matches(record.password)) {
                issues.add(DraftField.Password, DraftProblem.InvalidPassword)
            }
        }
        if (issues.list.isNotEmpty()) return null
        return RawRecord(Tnf.MimeMedia.value, WifiSimpleConfig.MIME_TYPE.ascii(), payload = WifiSimpleConfig.encode(ssid, record.authentication, key))
    }

    private fun contact(record: RecordDraft.Contact, issues: Issues): RawRecord? {
        val name = record.name.trim()
        val phone = record.phone.trim()
        val email = record.email.trim()
        if (name.isEmpty() && phone.isEmpty() && email.isEmpty()) {
            issues.add(DraftField.Name, DraftProblem.NothingToSave)
            return null
        }
        if (phone.isNotEmpty() && !PHONE.matches(normalizePhone(phone))) issues.add(DraftField.Phone, DraftProblem.InvalidPhone)
        if (email.isNotEmpty() && !EMAIL.matches(email)) issues.add(DraftField.Email, DraftProblem.InvalidEmail)
        if (issues.list.isNotEmpty()) return null
        val payload = VCard.encode(name, phone, email, record.organization.trim(), record.url.trim()).toByteArray(Charsets.UTF_8)
        if (payload.size > MAX_PAYLOAD) {
            issues.add(DraftField.Name, DraftProblem.TooLong)
            return null
        }
        return RawRecord(Tnf.MimeMedia.value, VCard.MIME_TYPE.ascii(), payload = payload)
    }

    /** RFC 3986 percent-encoding of everything but unreserved characters (and [keep]). */
    private fun percentEncode(value: String, keep: String = ""): String = buildString {
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            val c = byte.toInt() and 0xFF
            val ch = c.toChar()
            if (ch.isLetterOrDigit() && c < 0x80 || ch in "-._~" || ch in keep) append(ch) else append('%').append("%02X".format(c))
        }
    }

    private fun mime(record: RecordDraft.Mime, issues: Issues): RawRecord? {
        val type = record.mimeType.trim().lowercase()
        if (type.isEmpty()) {
            issues.add(DraftField.MimeType, DraftProblem.Empty)
        } else if (!MIME.matches(type) || type.length > 255) {
            issues.add(DraftField.MimeType, DraftProblem.InvalidMimeType)
        }
        val payload = payload(record.payload, record.format, issues)
        if (issues.list.isNotEmpty() || payload == null) return null
        return RawRecord(Tnf.MimeMedia.value, type.ascii(), payload = payload)
    }

    private fun external(record: RecordDraft.External, issues: Issues): RawRecord? {
        val domain = record.domain.trim().lowercase()
        val type = record.type.trim().lowercase()
        if (domain.isEmpty()) issues.add(DraftField.Domain, DraftProblem.Empty) else if (!DOMAIN.matches(domain)) issues.add(DraftField.Domain, DraftProblem.InvalidDomain)
        if (type.isEmpty()) issues.add(DraftField.Type, DraftProblem.Empty) else if (!EXTERNAL_TYPE.matches(type)) issues.add(DraftField.Type, DraftProblem.InvalidType)
        val full = "$domain:$type"
        if (full.length > 255) issues.add(DraftField.Type, DraftProblem.TooLong)
        val payload = payload(record.payload, record.format, issues)
        if (issues.list.isNotEmpty() || payload == null) return null
        return RawRecord(Tnf.External.value, full.ascii(), payload = payload)
    }

    private fun androidApp(record: RecordDraft.AndroidApp, issues: Issues): RawRecord? {
        val name = record.packageName.trim()
        if (name.isEmpty()) {
            issues.add(DraftField.PackageName, DraftProblem.Empty)
            return null
        }
        if (!PACKAGE.matches(name) || name.length > 255) {
            issues.add(DraftField.PackageName, DraftProblem.InvalidPackageName)
            return null
        }
        return RawRecord(Tnf.External.value, NdefInterpreter.ANDROID_APP_TYPE.ascii(), payload = name.toByteArray(Charsets.UTF_8))
    }

    private fun custom(record: RecordDraft.Custom, issues: Issues): RawRecord? {
        if (record.tnf == Tnf.Unchanged || record.tnf == Tnf.Reserved) {
            issues.add(DraftField.Type, DraftProblem.ReservedTnf)
            return null
        }
        val type = when (record.typeFormat) {
            PayloadFormat.Text -> record.type.toByteArray(Charsets.US_ASCII).takeIf { record.type.all { it.code in 0x20..0x7E } }
            PayloadFormat.Hex -> Hex.decodeOrNull(record.type)
        }
        if (type == null) issues.add(DraftField.Type, DraftProblem.InvalidType)
        val id = Hex.decodeOrNull(record.recordIdHex)
        if (id == null) issues.add(DraftField.RecordId, DraftProblem.InvalidHex)
        val payload = payload(record.payload, record.format, issues)
        if (type == null || id == null || payload == null) return null

        when (record.tnf) {
            Tnf.Empty -> {
                if (type.isNotEmpty()) issues.add(DraftField.Type, DraftProblem.MustBeEmpty)
                if (id.isNotEmpty()) issues.add(DraftField.RecordId, DraftProblem.MustBeEmpty)
                if (payload.isNotEmpty()) issues.add(DraftField.Payload, DraftProblem.MustBeEmpty)
            }
            Tnf.Unknown -> if (type.isNotEmpty()) issues.add(DraftField.Type, DraftProblem.MustBeEmpty)
            else -> if (type.isEmpty()) issues.add(DraftField.Type, DraftProblem.Empty)
        }
        if (type.size > 255) issues.add(DraftField.Type, DraftProblem.TooLong)
        if (id.size > 255) issues.add(DraftField.RecordId, DraftProblem.TooLong)
        if (issues.list.isNotEmpty()) return null
        return RawRecord(record.tnf.value, type, id, payload)
    }

    private fun payload(value: String, format: PayloadFormat, issues: Issues): ByteArray? {
        val bytes = when (format) {
            PayloadFormat.Text -> value.toByteArray(Charsets.UTF_8)
            PayloadFormat.Hex -> Hex.decodeOrNull(value) ?: run {
                issues.add(DraftField.Payload, DraftProblem.InvalidHex)
                return null
            }
        }
        if (bytes.size > MAX_PAYLOAD) {
            issues.add(DraftField.Payload, DraftProblem.TooLong)
            return null
        }
        return bytes
    }

    /** Schemes are case-insensitive (RFC 3986 3.1); lower case is their canonical form and lets the prefix table match. */
    private fun String.withLowerCaseScheme(): String {
        val colon = indexOf(':')
        return if (colon > 0) substring(0, colon).lowercase() + substring(colon) else this
    }

    private fun String.ascii(): ByteArray = toByteArray(Charsets.US_ASCII)
}
