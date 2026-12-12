package app.tessera.core.model

/** What a history entry records. */
enum class ScanKind { Read, Write, Erase, Format }

/**
 * One line of the scan history.
 *
 * The metadata (time, technologies, chip, sizes, which kinds of record) is always there. The
 * identifier and the tag's contents are there only if the owner turned on storing them, and are
 * then kept encrypted with a key that never leaves the Android Keystore.
 */
data class HistoryEntry(
    val id: Long,
    val scannedAt: Long,
    val kind: ScanKind,
    val technologies: List<TagTechnology>,
    val chipName: String?,
    val family: TagFamily,
    val recordCount: Int,
    /** Kinds of record ("URI", "Text"...), never their contents. */
    val recordTypes: List<String>,
    val ndefBytes: Int?,
    val capacity: Int?,
    val writable: Boolean?,
    val uidHex: String?,
    val snapshot: TagSnapshot?,
    /** True when content was stored but can no longer be decrypted (the key was reset). */
    val contentUnreadable: Boolean = false,
)

/** What the history is asked to keep; built by `RecordScanUseCase` from what the settings allow. */
data class NewHistoryEntry(
    val scannedAt: Long,
    val kind: ScanKind,
    val technologies: List<TagTechnology>,
    val chipName: String?,
    val family: TagFamily,
    val recordCount: Int,
    val recordTypes: List<String>,
    val ndefBytes: Int?,
    val capacity: Int?,
    val writable: Boolean?,
    val uidHex: String?,
    val snapshot: TagSnapshot?,
)

data class HistoryQuery(val text: String = "", val technology: TagTechnology? = null)
