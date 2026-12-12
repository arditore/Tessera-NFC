package app.tessera.core.model

/** Whether the phone can read tags right now. */
enum class NfcAvailability {
    /** No NFC controller at all. */
    Unsupported,

    /** NFC is present but switched off in the system settings. */
    Disabled,

    /** Switching on or off; Android reports the transition. */
    Changing,

    Enabled,
}

data class NfcStatus(
    val availability: NfcAvailability,
    /** True while reader mode is active: the app is in front and NFC is on. */
    val listening: Boolean,
)

/** Something that happened between the phone and a tag. */
sealed interface TagEvent {
    /** A tag entered the field; reading has started. */
    data class Detected(val technologies: List<TagTechnology>) : TagEvent

    data class Read(val snapshot: TagSnapshot) : TagEvent

    data class ReadFailed(val reason: ReadFailure, val detail: String? = null) : TagEvent

    /** An armed operation (write, erase, format, verify) ran against a tag. */
    data class OperationFinished(val outcome: OperationOutcome) : TagEvent
}

enum class ReadFailure { TagLost, IoError, Unsupported }

/**
 * What the next tag should be used for, armed explicitly by the owner and only for one tag.
 * Nothing is written to a tag unless one of these is pending.
 */
sealed interface TagOperation {
    /** Write [messageHex], a complete NDEF message. [allowFormat] permits formatting a blank tag first. */
    data class Write(val messageHex: String, val recordCount: Int, val allowFormat: Boolean = true) : TagOperation

    /** Replace the message with a single empty record. */
    data object Erase : TagOperation

    /** Format a blank (NdefFormatable) tag with an empty message. */
    data object Format : TagOperation

    /** Read the NDEF message and compare it with [expectedHex], without writing anything. */
    data class Verify(val expectedHex: String) : TagOperation

    /**
     * Copy the raw data pages of a Type 2 tag (NTAG, Ultralight) onto the tag now in the field,
     * then read them back and compare. Only the data pages travel: the serial number, the lock and
     * capability pages and the configuration pages are part of each individual tag and are never
     * written, so the copy cannot change the destination's identity or lock it. [password] is the
     * destination's own password, needed only if the blank being written is itself protected.
     */
    data class CopyPages(val pages: List<PageWrite>, val password: ByteArray? = null) : TagOperation {
        override fun equals(other: Any?) = this === other
        override fun hashCode() = System.identityHashCode(this)
    }
}

/** One page to write during a copy: its index and its 4 bytes as hex. */
data class PageWrite(val index: Int, val hex: String)

/**
 * A password or key the owner supplies to reach memory that is theirs. Never guessed, never stored:
 * it is held only for the one authentication the owner just asked for.
 *
 * [password] is a 4-byte NTAG / Ultralight EV1 password (the PWD_AUTH command). [classicKeys] are
 * 6-byte MIFARE Classic keys, tried as key A then key B, in addition to the public ones.
 */
data class TagAuth(val password: ByteArray? = null, val classicKeys: List<ByteArray> = emptyList()) {
    override fun equals(other: Any?) = this === other
    override fun hashCode() = System.identityHashCode(this)
}

/** The result of authenticating with the owner's password or key and reading again. */
sealed interface UnlockResult {
    /** Authentication worked; [snapshot] carries the memory now readable, [newlyReadable] units more. */
    data class Unlocked(val snapshot: TagSnapshot, val newlyReadable: Int) : UnlockResult

    /** The tag refused the password or key. Nothing was read, nothing was changed. */
    data object WrongSecret : UnlockResult

    /** There is nothing on this tag that a password would unlock. */
    data object NothingToUnlock : UnlockResult

    /** This phone cannot talk to this tag's technology (for example MIFARE Classic without NXP). */
    data object Unsupported : UnlockResult

    data object NoTag : UnlockResult
    data class Failed(val reason: ApduFailure) : UnlockResult
}

data class PendingOperation(
    val operation: TagOperation,
    val armedAt: Long,
    /** An armed write that nobody followed through does not linger: it expires. */
    val expiresAt: Long,
)

sealed interface OperationOutcome {
    val operation: TagOperation

    data class Success(
        override val operation: TagOperation,
        val bytes: Int,
        val capacity: Int?,
        val verification: Verification,
        val formatted: Boolean = false,
        val snapshot: TagSnapshot? = null,
        /** Present for a page copy: how much was transferred and read back. */
        val copy: CopyOutcome? = null,
    ) : OperationOutcome

    data class Failure(
        override val operation: TagOperation,
        val reason: OperationFailure,
        val required: Int? = null,
        val available: Int? = null,
        val detail: String? = null,
    ) : OperationOutcome
}

enum class Verification {
    /** The message was read back from the tag and matched byte for byte. */
    Verified,

    /**
     * Android cannot read back a tag it has just formatted without a new tap (the tag's list of
     * technologies is fixed when it is discovered). The write call succeeded; verifying needs the
     * tag to be tapped again.
     */
    NeedsRescan,

    /** A copy where some pages were written and read back, but not all. See [CopyOutcome]. */
    Partial,
}

/**
 * What a page copy actually did, so success is never claimed for more than happened.
 *
 * [written] pages were sent, [verified] were read back identical. [failedPages] names the pages the
 * destination refused or returned differently (for example pages its own layout does not have).
 */
data class CopyOutcome(val written: Int, val verified: Int, val failedPages: List<Int>)

enum class OperationFailure {
    ReadOnly,
    TooLarge,
    /** Neither NDEF nor formatable for NDEF. */
    NotNdefCapable,
    /** Erasing or verifying needs an NDEF tag; this one is blank. */
    NotFormatted,
    /** Formatting is for blank tags; this one already holds NDEF. */
    AlreadyFormatted,
    TagLost,
    IoError,
    InvalidMessage,
    FormatFailed,
    /** The write call returned, but reading back gave different bytes. */
    VerificationMismatch,
    Expired,
    /** A page copy was asked for on a tag whose pages cannot be written this way. */
    NotCopyable,
    /** The destination is protected and the password given for it was refused. */
    WrongSecret,
}

/** One command and its answer on an ISO-DEP channel. */
data class ApduExchange(
    val commandHex: String,
    val responseDataHex: String,
    val sw1: Int,
    val sw2: Int,
    val statusMeaning: String,
    val durationMs: Long,
    val at: Long,
) {
    val statusWord: Int get() = (sw1 shl 8) or sw2
    val success: Boolean get() = sw1 == 0x90 && sw2 == 0x00 || sw1 == 0x61
}

sealed interface ApduResult {
    data class Exchanged(val exchange: ApduExchange) : ApduResult
    data class Failed(val reason: ApduFailure, val detail: String? = null) : ApduResult
}

enum class ApduFailure {
    /** No tag has been read in this session. */
    NoTag,
    /** The last tag does not speak ISO-DEP (or, for a sector read, is not MIFARE Classic). */
    NotIsoDep,
    /** This phone's controller cannot talk MIFARE Classic. */
    Unsupported,
    /** The tag is no longer in the field. */
    TagLost,
    /** The command is not a well-formed APDU. */
    InvalidCommand,
    /** Longer than the tag accepts in one frame. */
    TooLong,
    IoError,
}

/**
 * Reading a MIFARE Classic tag's sectors with the three public keys Android itself defines
 * (factory default, MAD and NFC Forum). A sector keyed with anything else stays unread: no other
 * key is ever tried.
 */
sealed interface ClassicReadResult {
    data class Read(val dump: MemoryDump, val sectorsRead: Int, val sectorsLocked: Int) : ClassicReadResult
    data class Failed(val reason: ApduFailure) : ClassicReadResult
}

/** What this phone's NFC hardware and software can do. Read once from the system. */
data class DeviceCapabilities(
    val hasNfc: Boolean,
    val hostCardEmulation: Boolean,
    val hostCardEmulationNfcF: Boolean,
    val offHostUicc: Boolean,
    val offHostEse: Boolean,
    /** NXP's MIFARE Classic support; only phones with an NXP controller have it. */
    val mifareClassic: Boolean,
    /** Null where the Android version cannot tell (before 10). */
    val secureNfcSupported: Boolean?,
    val secureNfcEnabled: Boolean?,
    /** Null where the Android version cannot tell (before 15). */
    val observeModeSupported: Boolean?,
    val androidRelease: String,
    val sdkInt: Int,
)
