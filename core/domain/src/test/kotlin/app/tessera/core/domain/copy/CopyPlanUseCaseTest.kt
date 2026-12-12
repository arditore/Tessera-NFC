package app.tessera.core.domain.copy

import app.tessera.core.model.MemoryDump
import app.tessera.core.model.MemoryKind
import app.tessera.core.model.MemoryRole
import app.tessera.core.model.MemoryUnit
import app.tessera.core.model.TagFamily
import app.tessera.core.model.TagIdentification
import app.tessera.core.model.TagSnapshot
import app.tessera.core.model.TagTechnology
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CopyPlanUseCaseTest {

    private val plan = BuildCopyPlanUseCase()

    private fun snapshot(memory: MemoryDump?) = TagSnapshot(
        id = "s",
        scannedAt = 0,
        uidHex = "04112233445566",
        technologies = listOf(TagTechnology.MifareUltralight),
        identification = TagIdentification("NTAG215", "NXP", TagFamily.Type2, null),
        details = emptyList(),
        ndef = null,
        memory = memory,
    )

    private fun pages(vararg units: MemoryUnit) = MemoryDump(MemoryKind.Pages, 4, units.toList(), units.size)

    @Test
    fun copiesOnlyDataPages() {
        val result = plan(
            snapshot(
                pages(
                    MemoryUnit(0, "04112233", MemoryRole.Uid),
                    MemoryUnit(1, "44556677", MemoryRole.Uid),
                    MemoryUnit(2, "00000000", MemoryRole.Lock),
                    MemoryUnit(3, "E1103E00", MemoryRole.CapabilityContainer),
                    MemoryUnit(4, "01020304", MemoryRole.Data),
                    MemoryUnit(5, "05060708", MemoryRole.Data),
                ),
            ),
        )
        assertEquals(2, result?.dataPages)
        assertEquals(8, result?.dataBytes)
        assertEquals(listOf(4, 5), result?.operation?.pages?.map { it.index })
        // Pages 0 to 3 are reported as the tag's own identity, not copied.
        assertTrue(result?.skipped.orEmpty().any { it.reason == CopySkipReason.Identity && it.count == 4 })
    }

    @Test
    fun reportsConfigAndUnreadablePagesAsSkipped() {
        val result = plan(
            snapshot(
                pages(
                    MemoryUnit(0, "04112233", MemoryRole.Uid),
                    MemoryUnit(1, "44556677", MemoryRole.Uid),
                    MemoryUnit(2, "00000000", MemoryRole.Lock),
                    MemoryUnit(3, "E1103E00", MemoryRole.CapabilityContainer),
                    MemoryUnit(4, "01020304", MemoryRole.Data),
                    MemoryUnit(5, null, MemoryRole.Data),
                    MemoryUnit(6, "FFFFFFFF", MemoryRole.Config),
                ),
            ),
        )
        assertEquals(1, result?.dataPages)
        assertTrue(result?.skipped.orEmpty().any { it.reason == CopySkipReason.Unreadable && it.count == 1 })
        assertTrue(result?.skipped.orEmpty().any { it.reason == CopySkipReason.Configuration && it.count == 1 })
    }

    @Test
    fun noPlanWhenNoDataPages() {
        assertNull(plan(snapshot(null)))
        val onlyIdentity = pages(
            MemoryUnit(0, "04112233", MemoryRole.Uid),
            MemoryUnit(3, "E1103E00", MemoryRole.CapabilityContainer),
        )
        assertNull(plan(snapshot(onlyIdentity)))
    }

    @Test
    fun noPlanForSectorMemory() {
        val sectors = MemoryDump(MemoryKind.Sectors, 16, listOf(MemoryUnit(4, "00".repeat(16), MemoryRole.Data, sector = 1)), 64)
        assertNull(plan(snapshot(sectors)))
    }
}
