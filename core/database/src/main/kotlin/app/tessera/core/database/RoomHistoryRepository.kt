package app.tessera.core.database

import android.content.Context
import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import app.tessera.core.common.IoDispatcher
import app.tessera.core.domain.repository.HistoryRepository
import app.tessera.core.domain.repository.HistoryStorageInfo
import app.tessera.core.domain.usecase.RecordScanUseCase
import app.tessera.core.model.HistoryEntry
import app.tessera.core.model.NewHistoryEntry
import app.tessera.core.model.ScanKind
import app.tessera.core.model.TagFamily
import app.tessera.core.model.TagTechnology
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * The history in Room. Deletions run with SQLite's `secure_delete` on, so deleted rows are
 * overwritten in the file rather than left in free pages; clearing everything also destroys the
 * data key and truncates the write-ahead log.
 */
@Singleton
class RoomHistoryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: HistoryDatabase,
    private val keys: HistoryKeyManager,
    @IoDispatcher private val io: CoroutineDispatcher,
) : HistoryRepository {

    private val dao = database.historyDao()

    override fun observe(): Flow<List<HistoryEntry>> = dao.observeAll()
        .map { rows ->
            val key = keys.existing()
            rows.map { it.toEntry(key) }
        }
        .flowOn(io)

    override fun count(): Flow<Int> = dao.observeCount()

    override suspend fun get(id: Long): HistoryEntry? = withContext(io) {
        dao.get(id)?.toEntry(keys.existing())
    }

    override suspend fun add(entry: NewHistoryEntry): Long = withContext(io) {
        val key = if (entry.uidHex != null || entry.snapshot != null) keys.getOrCreate() else null
        dao.insert(
            HistoryEntity(
                scannedAt = entry.scannedAt,
                kind = entry.kind.name,
                technologies = entry.technologies.joinToString(",") { it.name },
                chipName = entry.chipName,
                family = entry.family.name,
                recordCount = entry.recordCount,
                recordTypes = entry.recordTypes.joinToString(HistoryEntity.SEPARATOR),
                ndefBytes = entry.ndefBytes,
                capacity = entry.capacity,
                writable = entry.writable,
                uidCipher = entry.uidHex?.let { FieldCipher.seal(key!!, it.encodeToByteArray(), FieldCipher.FIELD_UID) },
                snapshotCipher = entry.snapshot?.let { FieldCipher.seal(key!!, SnapshotCodec.encode(it), FieldCipher.FIELD_SNAPSHOT) },
            ),
        )
    }

    override suspend fun delete(id: Long) = withContext(io) {
        database.withTransaction {
            secureDelete()
            dao.delete(id)
        }
    }

    override suspend fun clear() = withContext(io) {
        database.withTransaction {
            secureDelete()
            dao.deleteAll()
        }
        keys.destroy()
        compact()
    }

    override suspend fun deleteOlderThan(epochMillis: Long): Int = withContext(io) {
        database.withTransaction {
            secureDelete()
            dao.deleteOlderThan(epochMillis)
        }
    }

    override suspend fun forgetIdentifiers() = withContext(io) {
        val key = keys.existing()
        database.withTransaction {
            secureDelete()
            dao.clearIdentifiers()
            // A stored snapshot holds the identifier too; take it out of every one.
            for (row in dao.sealedSnapshots()) {
                val snapshot = key?.let { FieldCipher.open(it, row.snapshotCipher, FieldCipher.FIELD_SNAPSHOT) }
                    ?.let(SnapshotCodec::decode)
                val resealed = snapshot?.let {
                    FieldCipher.seal(key, SnapshotCodec.encode(RecordScanUseCase.withoutIdentifier(it)), FieldCipher.FIELD_SNAPSHOT)
                }
                dao.updateSnapshot(row.id, resealed)
            }
        }
        compact()
    }

    override suspend fun forgetContents() = withContext(io) {
        database.withTransaction {
            secureDelete()
            dao.clearSnapshots()
        }
        compact()
    }

    override suspend fun storageInfo(): HistoryStorageInfo = withContext(io) {
        HistoryStorageInfo(entries = dao.count(), databaseBytes = databaseBytes(), keyPresent = keys.isPresent())
    }

    private fun databaseBytes(): Long {
        val main = context.getDatabasePath(HistoryDatabase.NAME)
        return listOf(main, File(main.path + "-wal"), File(main.path + "-shm"), File(main.path + "-journal"))
            .filter(File::exists)
            .sumOf(File::length)
    }

    /** Applies to the connection running the current transaction, which is the one that deletes. */
    private fun secureDelete() {
        database.query(SimpleSQLiteQuery("PRAGMA secure_delete = 1")).use { it.moveToFirst() }
    }

    /** Moves the write-ahead log into the file and empties it, then rebuilds the file without free pages. */
    private fun compact() {
        val db = database.openHelper.writableDatabase
        db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        db.execSQL("VACUUM")
    }

    private fun HistoryEntity.toEntry(key: SecretKey?): HistoryEntry {
        val uid = uidCipher?.let { sealed -> key?.let { FieldCipher.open(it, sealed, FieldCipher.FIELD_UID) }?.decodeToString() }
        val snapshot = snapshotCipher?.let { sealed ->
            key?.let { FieldCipher.open(it, sealed, FieldCipher.FIELD_SNAPSHOT) }?.let(SnapshotCodec::decode)
        }
        return HistoryEntry(
            id = id,
            scannedAt = scannedAt,
            kind = runCatching { ScanKind.valueOf(kind) }.getOrDefault(ScanKind.Read),
            technologies = technologies.split(',').mapNotNull { name -> TagTechnology.entries.firstOrNull { it.name == name } },
            chipName = chipName,
            family = runCatching { TagFamily.valueOf(family) }.getOrDefault(TagFamily.Unknown),
            recordCount = recordCount,
            recordTypes = recordTypes.split(HistoryEntity.SEPARATOR).filter(String::isNotEmpty),
            ndefBytes = ndefBytes,
            capacity = capacity,
            writable = writable,
            uidHex = uid,
            snapshot = snapshot,
            contentUnreadable = (uidCipher != null && uid == null) || (snapshotCipher != null && snapshot == null),
        )
    }
}
