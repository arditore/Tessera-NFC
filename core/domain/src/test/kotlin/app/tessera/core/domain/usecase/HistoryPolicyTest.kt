package app.tessera.core.domain.usecase

import app.tessera.core.common.Clock
import app.tessera.core.domain.repository.HistoryRepository
import app.tessera.core.domain.repository.HistoryStorageInfo
import app.tessera.core.domain.repository.SettingsRepository
import app.tessera.core.model.AppSettings
import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.HistoryEntry
import app.tessera.core.model.HistoryQuery
import app.tessera.core.model.MemoryDump
import app.tessera.core.model.MemoryKind
import app.tessera.core.model.MemoryRole
import app.tessera.core.model.MemoryUnit
import app.tessera.core.model.NdefInfo
import app.tessera.core.model.NdefMessageInfo
import app.tessera.core.model.NdefRecordInfo
import app.tessera.core.model.NewHistoryEntry
import app.tessera.core.model.Retention
import app.tessera.core.model.ScanKind
import app.tessera.core.model.TagFamily
import app.tessera.core.model.TagIdentification
import app.tessera.core.model.TagSnapshot
import app.tessera.core.model.TagTechnology
import app.tessera.core.model.Tnf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryPolicyTest {

    private val snapshot = TagSnapshot(
        id = "s1",
        scannedAt = 1_000L,
        uidHex = "04A1B2C3D4E5F6",
        technologies = listOf(TagTechnology.NfcA, TagTechnology.MifareUltralight, TagTechnology.Ndef),
        identification = TagIdentification("NTAG215", "NXP Semiconductors", TagFamily.Type2, "GET_VERSION"),
        details = emptyList(),
        ndef = NdefInfo(
            type = "org.nfcforum.ndef.type2",
            maxSize = 496,
            writable = true,
            canMakeReadOnly = true,
            message = NdefMessageInfo(
                records = listOf(
                    NdefRecordInfo(0, 0, 16, 0xD1, Tnf.WellKnown, "55", "", "02", 12, DecodedPayload.Uri("https://www.secret.example", 2)),
                ),
                byteLength = 16,
                rawHex = "",
            ),
        ),
        memory = MemoryDump(
            kind = MemoryKind.Pages,
            unitSize = 4,
            units = listOf(
                MemoryUnit(0, "04A1B2C3", MemoryRole.Uid),
                MemoryUnit(1, "D4E5F600", MemoryRole.Uid),
                MemoryUnit(2, "00480000", MemoryRole.Lock),
                MemoryUnit(3, "E1103E00", MemoryRole.CapabilityContainer),
                MemoryUnit(4, "0310D101", MemoryRole.Data),
            ),
        ),
    )

    @Test
    fun privateModeKeepsNothing() {
        val settings = AppSettings(privateMode = true, storeIdentifiers = true, storeContents = true)
        assertNull(RecordScanUseCase.entryFor(snapshot, ScanKind.Read, settings))
    }

    @Test
    fun historyOffKeepsNothing() {
        assertNull(RecordScanUseCase.entryFor(snapshot, ScanKind.Read, AppSettings(historyEnabled = false)))
    }

    @Test
    fun defaultsKeepMetadataOnly() {
        val entry = RecordScanUseCase.entryFor(snapshot, ScanKind.Read, AppSettings())!!
        assertNull(entry.uidHex)
        assertNull(entry.snapshot)
        assertEquals("NTAG215", entry.chipName)
        assertEquals(listOf("URI"), entry.recordTypes)
        assertEquals(496, entry.capacity)
    }

    @Test
    fun contentsWithoutIdentifiersStripTheIdentifierEverywhere() {
        val entry = RecordScanUseCase.entryFor(snapshot, ScanKind.Read, AppSettings(storeContents = true))!!
        assertNull(entry.uidHex)
        val stored = entry.snapshot!!
        assertNull(stored.uidHex)
        val units = stored.memory!!.units
        assertNull(units[0].hex)
        assertNull(units[1].hex)
        assertNull(units[2].hex)
        assertEquals("E1103E00", units[3].hex)
        assertEquals("0310D101", units[4].hex)
        assertNotNull(stored.ndef?.message)
    }

    @Test
    fun identifiersAndContentsWhenBothAllowed() {
        val entry = RecordScanUseCase.entryFor(snapshot, ScanKind.Read, AppSettings(storeIdentifiers = true, storeContents = true))!!
        assertEquals("04A1B2C3D4E5F6", entry.uidHex)
        assertEquals(snapshot, entry.snapshot)
    }

    @Test
    fun recordScanWritesOnlyWhenAllowed() = runTest {
        val history = FakeHistory()
        val settings = FakeSettings(AppSettings(privateMode = true))
        val record = RecordScanUseCase(history, settings)
        assertFalse(record(snapshot))
        assertTrue(history.entries.value.isEmpty())
        settings.update { it.copy(privateMode = false) }
        assertTrue(record(snapshot))
        assertEquals(1, history.entries.value.size)
    }

    @Test
    fun turningOffStorageForgetsWhatWasKept() = runTest {
        val history = FakeHistory()
        val settings = FakeSettings(AppSettings(storeIdentifiers = true, storeContents = true))
        RecordScanUseCase(history, settings)(snapshot)
        val policy = UpdateHistoryPolicyUseCase(history, settings)
        policy.setStoreIdentifiers(false)
        assertNull(history.entries.value.single().uidHex)
        policy.setStoreContents(false)
        assertNull(history.entries.value.single().snapshot)
        assertFalse(settings.settings.first().storeContents)
    }

    @Test
    fun pruneUsesTheRetentionPeriod() = runTest {
        val day = 24L * 60 * 60 * 1000
        val history = FakeHistory()
        val settings = FakeSettings(AppSettings(retention = Retention.OneWeek))
        history.add(RecordScanUseCase.entryFor(snapshot.copy(scannedAt = 0), ScanKind.Read, AppSettings())!!)
        history.add(RecordScanUseCase.entryFor(snapshot.copy(scannedAt = 9 * day), ScanKind.Read, AppSettings())!!)
        val pruned = PruneHistoryUseCase(history, settings, Clock { 10 * day })()
        assertEquals(1, pruned)
        assertEquals(9 * day, history.entries.value.single().scannedAt)

        settings.update { it.copy(retention = Retention.Forever) }
        assertEquals(0, PruneHistoryUseCase(history, settings, Clock { 1000 * day })())
    }

    @Test
    fun searchMatchesEveryWordAndOnlyStoredContent() = runTest {
        val history = FakeHistory()
        history.add(RecordScanUseCase.entryFor(snapshot, ScanKind.Read, AppSettings(storeContents = true))!!)
        val entry = history.entries.value.single()
        assertTrue(ObserveHistoryUseCase.matches(entry, HistoryQuery("ntag215 uri")))
        assertTrue(ObserveHistoryUseCase.matches(entry, HistoryQuery("SECRET.example")))
        assertFalse(ObserveHistoryUseCase.matches(entry, HistoryQuery("ntag215 felica")))
        assertFalse(ObserveHistoryUseCase.matches(entry, HistoryQuery("", TagTechnology.IsoDep)))
        assertTrue(ObserveHistoryUseCase.matches(entry, HistoryQuery("", TagTechnology.Ndef)))

        // Without stored contents, the URL is not searchable: it was never kept.
        val metadataOnly = history.entries.value.single().copy(snapshot = null)
        assertFalse(ObserveHistoryUseCase.matches(metadataOnly, HistoryQuery("secret")))
        assertEquals(1, ObserveHistoryUseCase(history)(HistoryQuery("ntag")).first().size)
        assertEquals(0, ObserveHistoryUseCase(history)(HistoryQuery("felica")).first().size)
    }

    private class FakeSettings(initial: AppSettings) : SettingsRepository {
        private val state = MutableStateFlow(initial)
        override val settings: Flow<AppSettings> = state
        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            state.value = transform(state.value)
        }
    }

    private class FakeHistory : HistoryRepository {
        val entries = MutableStateFlow<List<HistoryEntry>>(emptyList())
        private var nextId = 1L

        override fun observe(): Flow<List<HistoryEntry>> = entries
        override fun count(): Flow<Int> = entries.map { it.size }
        override suspend fun get(id: Long) = entries.value.firstOrNull { it.id == id }
        override suspend fun add(entry: NewHistoryEntry): Long {
            val id = nextId++
            entries.value = entries.value + HistoryEntry(
                id, entry.scannedAt, entry.kind, entry.technologies, entry.chipName, entry.family, entry.recordCount,
                entry.recordTypes, entry.ndefBytes, entry.capacity, entry.writable, entry.uidHex, entry.snapshot,
            )
            return id
        }
        override suspend fun delete(id: Long) {
            entries.value = entries.value.filterNot { it.id == id }
        }
        override suspend fun clear() {
            entries.value = emptyList()
        }
        override suspend fun deleteOlderThan(epochMillis: Long): Int {
            val before = entries.value.size
            entries.value = entries.value.filter { it.scannedAt >= epochMillis }
            return before - entries.value.size
        }
        override suspend fun forgetIdentifiers() {
            entries.value = entries.value.map { it.copy(uidHex = null, snapshot = it.snapshot?.let(RecordScanUseCase::withoutIdentifier)) }
        }
        override suspend fun forgetContents() {
            entries.value = entries.value.map { it.copy(snapshot = null) }
        }
        override suspend fun storageInfo() = HistoryStorageInfo(entries.value.size, 0, false)
    }
}
