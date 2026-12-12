package app.tessera.core.domain.repository

import app.tessera.core.model.ApduResult
import app.tessera.core.model.AppSettings
import app.tessera.core.model.ClassicReadResult
import app.tessera.core.model.DeviceCapabilities
import app.tessera.core.model.HistoryEntry
import app.tessera.core.model.NewHistoryEntry
import app.tessera.core.model.NfcStatus
import app.tessera.core.model.PendingOperation
import app.tessera.core.model.PrivacyReport
import app.tessera.core.model.TagAuth
import app.tessera.core.model.TagEvent
import app.tessera.core.model.TagOperation
import app.tessera.core.model.TagSnapshot
import app.tessera.core.model.UnlockResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The phone's NFC controller, as the rest of the app sees it.
 *
 * Tags are discovered by the hardware, not requested, so reading is a stream of [events]. Writing
 * is the opposite: nothing touches a tag unless an operation has been [arm]ed by the owner, and an
 * armed operation is consumed by the next tag (or expires).
 */
interface NfcRepository {
    val status: StateFlow<NfcStatus>
    val events: SharedFlow<TagEvent>

    /** The last tag read in this session; memory only, never written anywhere by this repository. */
    val lastSnapshot: StateFlow<TagSnapshot?>
    val pendingOperation: StateFlow<PendingOperation?>

    /** True while the last tag can still be talked to: an APDU or a sector read can be attempted. */
    val liveTagAvailable: StateFlow<Boolean>
    val capabilities: DeviceCapabilities

    fun arm(operation: TagOperation, timeoutMillis: Long = DEFAULT_ARM_TIMEOUT_MILLIS)
    fun disarm()

    /** Sends one APDU to the last tag over ISO-DEP. */
    suspend fun transceive(command: ByteArray): ApduResult

    /** Reads the last MIFARE Classic tag with Android's public keys only. See [ClassicReadResult]. */
    suspend fun readClassicWithPublicKeys(): ClassicReadResult

    /**
     * Authenticates the tag in the field with a password or key the owner supplies for their own
     * tag, then reads the memory it protects. Reads only; nothing is written.
     */
    suspend fun unlock(auth: TagAuth): UnlockResult

    /** Forgets the last snapshot and the live tag, as private mode does when the app leaves the screen. */
    fun clearSession()

    /** Asks the system again whether NFC is on (after the owner comes back from the settings). */
    fun refreshStatus()

    companion object {
        const val DEFAULT_ARM_TIMEOUT_MILLIS = 120_000L
    }
}

/** Facts about where the history lives, for the Privacy screen. */
data class HistoryStorageInfo(val entries: Int, val databaseBytes: Long, val keyPresent: Boolean)

interface HistoryRepository {
    fun observe(): Flow<List<HistoryEntry>>
    fun count(): Flow<Int>
    suspend fun get(id: Long): HistoryEntry?
    suspend fun add(entry: NewHistoryEntry): Long
    suspend fun delete(id: Long)

    /** Deletes everything and destroys the encryption key, so no leftover page can be decrypted. */
    suspend fun clear()
    suspend fun deleteOlderThan(epochMillis: Long): Int

    /** Removes the stored identifiers from every entry (when the owner stops allowing them). */
    suspend fun forgetIdentifiers()

    /** Removes the stored contents from every entry (when the owner stops allowing them). */
    suspend fun forgetContents()
    suspend fun storageInfo(): HistoryStorageInfo
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

interface PrivacyRepository {
    suspend fun report(): PrivacyReport

    /** PRIVACY.md as shipped in this APK. */
    suspend fun policyText(): String?
}
