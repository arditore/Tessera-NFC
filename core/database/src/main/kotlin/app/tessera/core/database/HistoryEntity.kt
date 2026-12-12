package app.tessera.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One row of the history. The metadata columns are plain; [uidCipher] and [snapshotCipher] are
 * AES-256-GCM ciphertext (see [FieldCipher]) and are null unless the owner allowed storing them.
 */
@Entity(tableName = "history", indices = [Index("scanned_at")])
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "scanned_at") val scannedAt: Long,
    val kind: String,
    /** TagTechnology names, comma separated. */
    val technologies: String,
    @ColumnInfo(name = "chip_name") val chipName: String?,
    val family: String,
    @ColumnInfo(name = "record_count") val recordCount: Int,
    /** Kinds of record, separated by [SEPARATOR]: labels such as "URI", never contents. */
    @ColumnInfo(name = "record_types") val recordTypes: String,
    @ColumnInfo(name = "ndef_bytes") val ndefBytes: Int?,
    val capacity: Int?,
    val writable: Boolean?,
    @ColumnInfo(name = "uid_cipher", typeAffinity = ColumnInfo.BLOB) val uidCipher: ByteArray?,
    @ColumnInfo(name = "snapshot_cipher", typeAffinity = ColumnInfo.BLOB) val snapshotCipher: ByteArray?,
) {
    // ByteArray fields: identity is the row id, which is all Room and the UI need.
    override fun equals(other: Any?): Boolean = other is HistoryEntity && other.id == id && other.scannedAt == scannedAt
    override fun hashCode(): Int = id.hashCode()

    companion object {
        const val SEPARATOR = "\u001F"
    }
}

/** The id and sealed snapshot of a row, for re-sealing snapshots without loading whole rows. */
data class SnapshotRow(
    val id: Long,
    @ColumnInfo(name = "snapshot_cipher", typeAffinity = ColumnInfo.BLOB) val snapshotCipher: ByteArray,
) {
    override fun equals(other: Any?): Boolean = other is SnapshotRow && other.id == id
    override fun hashCode(): Int = id.hashCode()
}
