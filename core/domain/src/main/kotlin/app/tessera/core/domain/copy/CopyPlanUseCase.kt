package app.tessera.core.domain.copy

import app.tessera.core.model.MemoryKind
import app.tessera.core.model.MemoryRole
import app.tessera.core.model.PageWrite
import app.tessera.core.model.TagOperation
import app.tessera.core.model.TagSnapshot
import javax.inject.Inject

/**
 * Works out what of a tag's raw memory can be copied onto another tag, and what cannot, from a
 * snapshot already read (live or from the history).
 *
 * Only the data pages of a Type 2 tag (NTAG, Ultralight) travel. The serial number, lock bytes and
 * capability container (pages 0 to 3) belong to each physical tag and cannot be rewritten; the
 * configuration and password pages are left alone so the copy can never lock the destination; a page
 * that could not be read (protected, or past the end) has nothing to copy. Each of these is reported
 * so the copy never pretends to be more complete than it is.
 */
class BuildCopyPlanUseCase @Inject constructor() {

    operator fun invoke(snapshot: TagSnapshot): CopyPlan? {
        val memory = snapshot.memory?.takeIf { it.kind == MemoryKind.Pages } ?: return null
        val pages = mutableListOf<PageWrite>()
        var identity = 0
        var configuration = 0
        var unreadable = 0
        for (unit in memory.units) {
            val hex = unit.hex
            when {
                unit.index < FIRST_DATA_PAGE -> identity++
                unit.role == MemoryRole.Config || unit.role == MemoryRole.SectorTrailer -> configuration++
                hex == null -> unreadable++
                unit.role == MemoryRole.Data -> pages += PageWrite(unit.index, hex)
                else -> configuration++
            }
        }
        if (pages.isEmpty()) return null
        val skipped = buildList {
            if (identity > 0) add(CopySkip(CopySkipReason.Identity, identity))
            if (configuration > 0) add(CopySkip(CopySkipReason.Configuration, configuration))
            if (unreadable > 0) add(CopySkip(CopySkipReason.Unreadable, unreadable))
        }
        return CopyPlan(
            operation = TagOperation.CopyPages(pages),
            dataPages = pages.size,
            dataBytes = pages.size * PAGE_SIZE,
            skipped = skipped,
        )
    }

    private companion object {
        const val FIRST_DATA_PAGE = 4
        const val PAGE_SIZE = 4
    }
}

/** A raw-memory copy ready to arm, with an honest account of what it leaves behind. */
data class CopyPlan(
    val operation: TagOperation.CopyPages,
    val dataPages: Int,
    val dataBytes: Int,
    val skipped: List<CopySkip>,
)

data class CopySkip(val reason: CopySkipReason, val count: Int)

enum class CopySkipReason {
    /** Pages 0 to 3: the destination's own serial number, lock bytes and capability container. */
    Identity,

    /** Configuration and password pages, left untouched so the destination is never locked. */
    Configuration,

    /** Pages that could not be read, so there is nothing to copy (protected, or past the end). */
    Unreadable,
}
