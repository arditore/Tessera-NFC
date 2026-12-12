package app.tessera.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY scanned_at DESC, id DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT COUNT(*) FROM history")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM history")
    suspend fun count(): Int

    @Query("SELECT * FROM history WHERE id = :id")
    suspend fun get(id: Long): HistoryEntity?

    @Insert
    suspend fun insert(entity: HistoryEntity): Long

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM history")
    suspend fun deleteAll()

    @Query("DELETE FROM history WHERE scanned_at < :before")
    suspend fun deleteOlderThan(before: Long): Int

    @Query("UPDATE history SET uid_cipher = NULL")
    suspend fun clearIdentifiers()

    @Query("UPDATE history SET snapshot_cipher = NULL")
    suspend fun clearSnapshots()

    @Query("SELECT id, snapshot_cipher FROM history WHERE snapshot_cipher IS NOT NULL")
    suspend fun sealedSnapshots(): List<SnapshotRow>

    @Query("UPDATE history SET snapshot_cipher = :cipher WHERE id = :id")
    suspend fun updateSnapshot(id: Long, cipher: ByteArray?)
}
