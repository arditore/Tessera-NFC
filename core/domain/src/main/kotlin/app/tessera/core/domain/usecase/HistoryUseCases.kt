package app.tessera.core.domain.usecase

import app.tessera.core.common.Clock
import app.tessera.core.domain.repository.HistoryRepository
import app.tessera.core.domain.repository.SettingsRepository
import app.tessera.core.model.AppSettings
import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.HistoryEntry
import app.tessera.core.model.HistoryQuery
import app.tessera.core.model.MemoryRole
import app.tessera.core.model.NdefRecordInfo
import app.tessera.core.model.NewHistoryEntry
import app.tessera.core.model.ScanKind
import app.tessera.core.model.TagSnapshot
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Decides what of a scan is kept, and keeps only that.
 *
 * - Private mode, or history turned off: nothing at all.
 * - Otherwise the metadata (time, technologies, chip, sizes, kinds of record).
 * - The identifier only if "store identifiers" is on; the contents only if "store contents" is.
 *
 * When contents are kept but identifiers are not, the identifier is also taken out of the stored
 * snapshot, including the memory pages that spell it out (a Type 2 tag's first pages are its
 * serial number), so the one switch cannot be undone by the other.
 */
class RecordScanUseCase @Inject constructor(
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
) {
    suspend operator fun invoke(snapshot: TagSnapshot, kind: ScanKind = ScanKind.Read): Boolean {
        val current = settings.settings.first()
        val entry = entryFor(snapshot, kind, current) ?: return false
        history.add(entry)
        return true
    }

    companion object {
        /** Pure, so the policy can be tested without a database. Null means: keep nothing. */
        fun entryFor(snapshot: TagSnapshot, kind: ScanKind, settings: AppSettings): NewHistoryEntry? {
            if (settings.privateMode || !settings.historyEnabled) return null
            val records = snapshot.ndef?.message?.records.orEmpty()
            return NewHistoryEntry(
                scannedAt = snapshot.scannedAt,
                kind = kind,
                technologies = snapshot.technologies,
                chipName = snapshot.identification.chipName,
                family = snapshot.identification.family,
                recordCount = records.size,
                recordTypes = records.map { recordKindLabel(it) }.distinct(),
                ndefBytes = snapshot.ndef?.message?.byteLength,
                capacity = snapshot.ndef?.maxSize,
                writable = snapshot.ndef?.writable,
                uidHex = if (settings.storeIdentifiers) snapshot.uidHex else null,
                snapshot = if (settings.storeContents) {
                    if (settings.storeIdentifiers) snapshot else withoutIdentifier(snapshot)
                } else {
                    null
                },
            )
        }

        fun withoutIdentifier(snapshot: TagSnapshot): TagSnapshot = snapshot.copy(
            uidHex = null,
            memory = snapshot.memory?.let { dump ->
                dump.copy(
                    units = dump.units.map { unit ->
                        if (unit.role == MemoryRole.Uid || unit.role == MemoryRole.Manufacturer || unit.role == MemoryRole.Lock) unit.copy(hex = null) else unit
                    },
                )
            },
        )

        /** The kind of a record, never its content: "URI", not the address. */
        fun recordKindLabel(record: NdefRecordInfo): String = when (record.decoded) {
            is DecodedPayload.Text -> "Text"
            is DecodedPayload.Uri -> "URI"
            is DecodedPayload.SmartPoster -> "Smart poster"
            is DecodedPayload.Mime -> "MIME"
            is DecodedPayload.WifiCredential -> "Wi-Fi"
            is DecodedPayload.AndroidApp -> "Android app"
            is DecodedPayload.External -> "External"
            DecodedPayload.Empty -> "Empty"
            is DecodedPayload.Opaque -> "Other"
        }
    }
}

/** Deletes what is older than the retention period the owner chose. Run when the app starts. */
class PruneHistoryUseCase @Inject constructor(
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    suspend operator fun invoke(): Int {
        val days = settings.settings.first().retention.days
        if (days <= 0) return 0
        return history.deleteOlderThan(clock.now() - days * DAY_MILLIS)
    }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}

/**
 * Changes to the history settings that must reach what is already stored: switching off "store
 * identifiers" removes the identifiers kept so far, not only future ones, and the same for
 * contents. Otherwise the switch would describe the future while the past stayed on the phone.
 */
class UpdateHistoryPolicyUseCase @Inject constructor(
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
) {
    suspend fun setHistoryEnabled(enabled: Boolean) = settings.update { it.copy(historyEnabled = enabled) }

    suspend fun setStoreIdentifiers(store: Boolean) {
        settings.update { it.copy(storeIdentifiers = store) }
        if (!store) history.forgetIdentifiers()
    }

    suspend fun setStoreContents(store: Boolean) {
        settings.update { it.copy(storeContents = store) }
        if (!store) history.forgetContents()
    }
}

class ObserveHistoryUseCase @Inject constructor(private val history: HistoryRepository) {

    operator fun invoke(query: HistoryQuery): Flow<List<HistoryEntry>> =
        history.observe().map { entries -> entries.filter { matches(it, query) } }

    companion object {
        /**
         * Every word of the query must appear somewhere in what is stored for the entry: chip,
         * technologies, kinds of record, and, when the owner kept them, the identifier and the
         * decoded contents. Case does not matter.
         */
        fun matches(entry: HistoryEntry, query: HistoryQuery): Boolean {
            if (query.technology != null && query.technology !in entry.technologies) return false
            val words = query.text.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return true
            val haystack = buildString {
                append(entry.chipName.orEmpty()).append(' ')
                append(entry.family.label).append(' ')
                entry.technologies.forEach { append(it.shortName).append(' ').append(it.name).append(' ') }
                entry.recordTypes.forEach { append(it).append(' ') }
                entry.uidHex?.let { append(it).append(' ') }
                entry.snapshot?.ndef?.message?.records?.forEach { append(searchableText(it)).append(' ') }
            }.lowercase()
            return words.all { it in haystack }
        }

        private fun searchableText(record: NdefRecordInfo): String = when (val d = record.decoded) {
            is DecodedPayload.Text -> d.text
            is DecodedPayload.Uri -> d.uri
            is DecodedPayload.SmartPoster -> listOfNotNull(d.uri).plus(d.titles.map { it.text }).joinToString(" ")
            is DecodedPayload.Mime -> d.mimeType + " " + d.text.orEmpty()
            is DecodedPayload.WifiCredential -> d.ssid.orEmpty()
            is DecodedPayload.AndroidApp -> d.packageName
            is DecodedPayload.External -> d.type + " " + d.text.orEmpty()
            else -> ""
        }
    }
}
