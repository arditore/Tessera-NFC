package app.tessera.core.model

import kotlinx.serialization.Serializable

/** How a payload field is typed in: as text (written UTF-8) or as hex bytes. */
@Serializable
enum class PayloadFormat { Text, Hex }

/**
 * A record being composed in the writer. Saved across process death as JSON, so a long message
 * typed in is not lost when Android reclaims the app in the background.
 */
@Serializable
sealed interface RecordDraft {
    val id: String

    @Serializable
    data class Text(override val id: String, val text: String = "", val languageCode: String = "en", val utf16: Boolean = false) : RecordDraft

    /** A web address; the scheme defaults to https when left out. */
    @Serializable
    data class Url(override val id: String, val url: String = "") : RecordDraft

    /** Any URI: tel:, mailto:, sms:, geo:, a custom scheme... */
    @Serializable
    data class Uri(override val id: String, val uri: String = "") : RecordDraft

    @Serializable
    data class Mime(
        override val id: String,
        val mimeType: String = "text/plain",
        val payload: String = "",
        val format: PayloadFormat = PayloadFormat.Text,
    ) : RecordDraft

    /** NFC Forum external type: `domain:type`, lower case. */
    @Serializable
    data class External(
        override val id: String,
        val domain: String = "",
        val type: String = "",
        val payload: String = "",
        val format: PayloadFormat = PayloadFormat.Text,
    ) : RecordDraft

    /** Android Application Record: makes Android open (or offer to install) a package. */
    @Serializable
    data class AndroidApp(override val id: String, val packageName: String = "") : RecordDraft

    /** A phone number, written as a `tel:` URI: tapping the tag offers to call it. */
    @Serializable
    data class Phone(override val id: String, val number: String = "") : RecordDraft

    /** An email to compose, written as a `mailto:` URI. */
    @Serializable
    data class Email(override val id: String, val address: String = "", val subject: String = "", val body: String = "") : RecordDraft

    /** A text message to compose, written as an `sms:` URI. */
    @Serializable
    data class Sms(override val id: String, val number: String = "", val body: String = "") : RecordDraft

    /** A place, written as a `geo:` URI that map apps open. Degrees, decimal. */
    @Serializable
    data class Geo(override val id: String, val latitude: String = "", val longitude: String = "") : RecordDraft

    /**
     * A Wi-Fi network, in the Wi-Fi Alliance's format (`application/vnd.wfa.wsc`): Android offers
     * to join it when the tag is tapped. The password is written to the tag in clear, as the
     * format requires; anyone who reads the tag can read it.
     */
    @Serializable
    data class Wifi(
        override val id: String,
        val ssid: String = "",
        val authentication: WifiAuth = WifiAuth.Wpa2Personal,
        val password: String = "",
    ) : RecordDraft

    /** A contact card (vCard 3.0, `text/vcard`): tapping the tag offers to save the contact. */
    @Serializable
    data class Contact(
        override val id: String,
        val name: String = "",
        val phone: String = "",
        val email: String = "",
        val organization: String = "",
        val url: String = "",
    ) : RecordDraft

    /** Any record, field by field, for people who know exactly which bytes they want. */
    @Serializable
    data class Custom(
        override val id: String,
        val tnf: Tnf = Tnf.Unknown,
        val type: String = "",
        val typeFormat: PayloadFormat = PayloadFormat.Text,
        val recordIdHex: String = "",
        val payload: String = "",
        val format: PayloadFormat = PayloadFormat.Hex,
    ) : RecordDraft
}

/** Wi-Fi security, with the Wi-Fi Simple Configuration authentication and encryption codes it is written as. */
@Serializable
enum class WifiAuth(val authType: Int, val encryptionType: Int) {
    Open(0x0001, 0x0001),
    Wpa2Personal(0x0020, 0x0008),
    WpaWpa2Personal(0x0022, 0x000C),
}

enum class RecordKind { Text, Url, Uri, Phone, Email, Sms, Geo, Wifi, Contact, Mime, External, AndroidApp, Custom }

val RecordDraft.kind: RecordKind
    get() = when (this) {
        is RecordDraft.Text -> RecordKind.Text
        is RecordDraft.Url -> RecordKind.Url
        is RecordDraft.Uri -> RecordKind.Uri
        is RecordDraft.Phone -> RecordKind.Phone
        is RecordDraft.Email -> RecordKind.Email
        is RecordDraft.Sms -> RecordKind.Sms
        is RecordDraft.Geo -> RecordKind.Geo
        is RecordDraft.Wifi -> RecordKind.Wifi
        is RecordDraft.Contact -> RecordKind.Contact
        is RecordDraft.Mime -> RecordKind.Mime
        is RecordDraft.External -> RecordKind.External
        is RecordDraft.AndroidApp -> RecordKind.AndroidApp
        is RecordDraft.Custom -> RecordKind.Custom
    }

@Serializable
data class NdefDraft(val records: List<RecordDraft> = emptyList())

/** The result of checking a draft: what is wrong, and what it encodes to when nothing is. */
data class DraftValidation(
    val issues: List<DraftIssue>,
    /** The complete NDEF message, when the draft is valid. */
    val messageHex: String?,
    val encodedSize: Int?,
) {
    val isValid: Boolean get() = issues.isEmpty() && messageHex != null

    fun issuesFor(recordId: String): List<DraftIssue> = issues.filter { it.recordId == recordId }
}

data class DraftIssue(val recordId: String?, val field: DraftField, val problem: DraftProblem)

enum class DraftField {
    Message, Text, Language, Url, Uri, MimeType, Payload, Domain, Type, PackageName, RecordId,
    Phone, Email, Subject, Body, Latitude, Longitude, Ssid, Password, Name, Organization,
}

enum class DraftProblem {
    NoRecords,
    Empty,
    InvalidUrl,
    InvalidUri,
    InvalidMimeType,
    InvalidHex,
    InvalidLanguage,
    InvalidDomain,
    InvalidType,
    InvalidPackageName,
    /** The TNF says the type must be empty (Empty, Unknown, Unchanged). */
    MustBeEmpty,
    /** A record field is longer than NDEF can carry. */
    TooLong,
    /** Unchanged and Reserved TNFs are not for standalone records. */
    ReservedTnf,
    InvalidPhone,
    InvalidEmail,
    /** Not a number of degrees in range (latitude -90 to 90, longitude -180 to 180). */
    InvalidCoordinate,
    /** WPA passphrases are 8 to 63 characters (or 64 hex digits). */
    InvalidPassword,
    /** An SSID is at most 32 bytes. */
    InvalidSsid,
    /** A contact needs at least a name, a phone number or an email address. */
    NothingToSave,
}
