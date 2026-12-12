package app.tessera.core.nfc

import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.IsoDep
import android.nfc.tech.MifareClassic
import android.nfc.tech.MifareUltralight
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.nfc.tech.NfcA
import android.nfc.tech.NfcB
import android.nfc.tech.NfcBarcode
import android.nfc.tech.NfcF
import android.nfc.tech.NfcV
import android.nfc.tech.TagTechnology as AndroidTagTechnology
import app.tessera.core.common.Clock
import app.tessera.core.common.Hex
import app.tessera.core.common.toHex
import app.tessera.core.common.u
import app.tessera.core.model.MemoryDump
import app.tessera.core.model.MemoryKind
import app.tessera.core.model.MemoryRole
import app.tessera.core.model.MemoryUnit
import app.tessera.core.model.NdefInfo
import app.tessera.core.model.ReadWarning
import app.tessera.core.model.TagSnapshot
import app.tessera.core.model.TagTechnology
import app.tessera.core.model.TechDetail
import app.tessera.core.model.WarningCode
import app.tessera.core.protocol.ndef.NdefInterpreter
import app.tessera.core.protocol.tag.IdentificationInput
import app.tessera.core.protocol.tag.Iso15693
import app.tessera.core.protocol.tag.Iso15693SystemInfo
import app.tessera.core.protocol.tag.TagIdentifier
import app.tessera.core.protocol.tag.Type2CapabilityContainer
import app.tessera.core.protocol.tag.Type2Layout
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

/**
 * Reads everything a tag gives without a key, one technology after the other.
 *
 * Runs on the I/O dispatcher; every call blocks until the tag answers. Each technology is read in
 * its own connect/close cycle (Android allows one connected technology at a time) and inside its
 * own guard: a tag that refuses one command, or leaves the field half-way, still produces a
 * snapshot of what was read, with a warning saying what was not. Nothing here sends a command that
 * writes, authenticates or selects an application: an ISO-DEP card (a bank card, a passport) is
 * described from what Android already knows and is never probed.
 */
class TagReader @Inject constructor(private val clock: Clock) {

    fun read(tag: Tag, readMemory: Boolean, mifareClassicSupported: Boolean): TagSnapshot {
        val started = System.nanoTime()
        val techs = tag.techList.mapNotNull(TagTechnology::fromAndroidClassName)
        val uid = tag.id?.takeIf { it.isNotEmpty() }
        val state = ReadState()

        state.guard(TagTechnology.NfcA) { readNfcA(tag, state) }
        state.guard(TagTechnology.NfcB) { readNfcB(tag, state) }
        state.guard(TagTechnology.NfcF) { readNfcF(tag, state) }
        state.guard(TagTechnology.IsoDep) { readIsoDep(tag, state) }
        state.guard(TagTechnology.Ndef) { readNdef(tag, state) }
        if (NdefFormatable.get(tag) != null) state.details += TechDetail.NdefFormatable
        state.guard(TagTechnology.MifareUltralight) { readUltralight(tag, readMemory, state) }
        state.guard(TagTechnology.MifareClassic) { readClassicInfo(tag, mifareClassicSupported, state) }
        state.guard(TagTechnology.NfcV) { readNfcV(tag, uid, readMemory, state) }
        state.guard(TagTechnology.NfcBarcode) { readBarcode(tag, state) }

        if (TagTechnology.MifareClassic in techs && !mifareClassicSupported) {
            state.warnings += ReadWarning(WarningCode.ClassicUnsupportedByDevice)
        }
        recoverMalformedNdef(state)

        val identification = TagIdentifier.identify(
            IdentificationInput(
                uid = uid,
                technologies = techs,
                atqa = state.atqa,
                sak = state.sak,
                ultralightVersion = state.ultralightVersion,
                ultralightType = state.ultralightType,
                classicSizeBytes = state.classicSize,
                classicType = state.classicType,
                ndefType = state.ndef?.type,
                felicaSystemCode = state.felicaSystemCode,
            ),
        )
        return TagSnapshot(
            id = UUID.randomUUID().toString(),
            scannedAt = clock.now(),
            uidHex = uid?.toHex(),
            technologies = techs,
            identification = identification,
            details = state.details.toList(),
            ndef = state.ndef,
            memory = state.memory,
            warnings = state.warnings.distinct(),
            readDurationMs = (System.nanoTime() - started) / 1_000_000,
        )
    }

    /** What has been learnt so far, filled in technology by technology. */
    private class ReadState {
        val details = mutableListOf<TechDetail>()
        val warnings = mutableListOf<ReadWarning>()
        var atqa: ByteArray? = null
        var sak: Int? = null
        var ultralightVersion: ByteArray? = null
        var ultralightType: Int? = null
        var classicSize: Int? = null
        var classicType: Int? = null
        var felicaSystemCode: ByteArray? = null
        var ndef: NdefInfo? = null
        var memory: MemoryDump? = null
        var ndefParseFailed = false
        var tagLost = false

        /**
         * Runs one technology's read. A lost tag is noted once and the remaining technologies are
         * still asked for what Android already holds (their getters need no radio exchange).
         */
        inline fun guard(technology: TagTechnology, block: () -> Unit) {
            try {
                block()
            } catch (_: TagLostException) {
                tagLost = true
                warnings += ReadWarning(WarningCode.TagLostDuringRead)
            } catch (e: IOException) {
                // Once the tag has gone, every later technology fails too: one warning says it all.
                if (!tagLost) warnings += ReadWarning(WarningCode.TechnologyFailed, "${technology.shortName}: ${e.javaClass.simpleName}")
            } catch (e: RuntimeException) {
                // SecurityException for a tag that is out of date, IllegalStateException for a
                // controller that changed its mind: never worth a crash.
                warnings += ReadWarning(WarningCode.TechnologyFailed, "${technology.shortName}: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun readNfcA(tag: Tag, state: ReadState) {
        val a = NfcA.get(tag) ?: return
        state.atqa = a.atqa
        state.sak = a.sak.toInt() and 0xFF
        state.details += TechDetail.NfcA(a.atqa.toHex(), a.sak.toInt() and 0xFF, a.maxTransceiveLength, runCatching { a.timeout }.getOrNull())
    }

    private fun readNfcB(tag: Tag, state: ReadState) {
        val b = NfcB.get(tag) ?: return
        state.details += TechDetail.NfcB(b.applicationData.toHex(), b.protocolInfo.toHex(), b.maxTransceiveLength)
    }

    private fun readNfcF(tag: Tag, state: ReadState) {
        val f = NfcF.get(tag) ?: return
        state.felicaSystemCode = f.systemCode
        state.details += TechDetail.NfcF(f.manufacturer.toHex(), f.systemCode.toHex(), f.maxTransceiveLength, runCatching { f.timeout }.getOrNull())
    }

    private fun readIsoDep(tag: Tag, state: ReadState) {
        val d = IsoDep.get(tag) ?: return
        state.details += TechDetail.IsoDep(
            historicalBytesHex = d.historicalBytes?.toHex(),
            hiLayerResponseHex = d.hiLayerResponse?.toHex(),
            extendedLengthApdu = runCatching { d.isExtendedLengthApduSupported }.getOrDefault(false),
            maxTransceiveLength = d.maxTransceiveLength,
            timeoutMs = runCatching { d.timeout }.getOrNull(),
        )
    }

    private fun readNdef(tag: Tag, state: ReadState) {
        val ndef = Ndef.get(tag) ?: return
        val canMakeReadOnly = runCatching { ndef.canMakeReadOnly() }.getOrDefault(false)
        state.details += TechDetail.Ndef(ndef.type, ndef.maxSize, ndef.isWritable, canMakeReadOnly)
        var message: NdefMessage? = null
        var error: String? = null
        try {
            ndef.connect()
            message = ndef.ndefMessage
        } catch (e: TagLostException) {
            // The message Android read when the tag was discovered is still worth showing.
            message = ndef.cachedNdefMessage
            state.tagLost = true
            state.warnings += ReadWarning(WarningCode.TagLostDuringRead)
            if (message == null) error = "The tag left the field before its message was read."
        } catch (_: FormatException) {
            state.ndefParseFailed = true
            error = "The tag's NDEF message is malformed."
            state.warnings += ReadWarning(WarningCode.NdefMalformed)
        } catch (e: IOException) {
            message = ndef.cachedNdefMessage
            if (message == null) {
                error = "Reading the message failed (${e.javaClass.simpleName})."
                state.warnings += ReadWarning(WarningCode.NdefReadFailed)
            }
        } finally {
            ndef.closeQuietly()
        }
        state.ndef = NdefInfo(
            type = ndef.type,
            maxSize = ndef.maxSize,
            writable = ndef.isWritable,
            canMakeReadOnly = canMakeReadOnly,
            message = message?.toByteArray()?.let(NdefInterpreter::interpret),
            readError = error,
        )
    }

    /**
     * NTAG and Ultralight memory, page by page.
     *
     * The order matters. GET_VERSION is not understood by the original Ultralight, and a chip
     * that refuses a command goes quiet until it is woken again, which an app cannot do. So the
     * data area announced by the capability container is read first (it is within range on every
     * Type 2 chip), GET_VERSION last, and only if it names the chip are the configuration pages
     * beyond the data area read. Pages behind a password answer with a refusal; reading stops
     * there and the rest is marked unreadable. No password is ever sent.
     */
    private fun readUltralight(tag: Tag, readMemory: Boolean, state: ReadState) {
        val ul = MifareUltralight.get(tag) ?: return
        state.ultralightType = ul.type
        val typeName = when (ul.type) {
            MifareUltralight.TYPE_ULTRALIGHT -> "Ultralight"
            MifareUltralight.TYPE_ULTRALIGHT_C -> "Ultralight C"
            else -> "Unknown"
        }
        if (!readMemory) {
            state.details += TechDetail.MifareUltralight(typeName)
            return
        }
        val pages = mutableMapOf<Int, ByteArray>()
        var cc: Type2CapabilityContainer? = null
        var version: ByteArray? = null
        var stoppedAt: Int? = null
        var total: Int? = null
        try {
            ul.connect()
            ul.readPages(0).chunked(Type2Layout.PAGE_SIZE).forEachIndexed { i, page -> pages[i] = page }
            cc = pages[3]?.let(Type2CapabilityContainer::parse)
            val dataEnd = Type2Layout.fallbackPageCount(ul.type, cc) ?: 4
            stoppedAt = readPageRange(ul, 4, dataEnd, pages)
            if (stoppedAt == null) {
                version = try {
                    ul.transceive(byteArrayOf(0x60)).takeIf { it.size >= 8 }
                } catch (e: TagLostException) {
                    throw e
                } catch (_: IOException) {
                    null
                }
                val product = version?.let(TagIdentifier::productFromVersion)
                total = product?.totalPages ?: dataEnd
                if (product != null && product.totalPages > dataEnd) {
                    stoppedAt = readPageRange(ul, dataEnd, product.totalPages, pages)
                }
            } else {
                total = dataEnd
            }
        } finally {
            ul.closeQuietly()
            state.ultralightVersion = version
            val product = version?.let(TagIdentifier::productFromVersion)
            state.details += TechDetail.MifareUltralight(typeName, version?.toHex(), product?.name, product?.userBytes ?: cc?.dataAreaBytes)
            if (pages.isNotEmpty()) {
                val count = maxOf(total ?: 0, (pages.keys.maxOrNull() ?: 0) + 1)
                state.memory = MemoryDump(
                    kind = MemoryKind.Pages,
                    unitSize = Type2Layout.PAGE_SIZE,
                    units = (0 until count).map { i ->
                        MemoryUnit(i, pages[i]?.toHex(), Type2Layout.roleOf(i, cc?.dataAreaBytes, total))
                    },
                    totalUnits = total,
                )
            }
            if (stoppedAt != null) state.warnings += ReadWarning(WarningCode.MemoryPartiallyRead, "from page $stoppedAt")
        }
    }

    /**
     * Authenticates an NTAG or Ultralight EV1 with the owner's 4-byte password (PWD_AUTH), then
     * reads the pages the password protects. One attempt only: a wrong password is reported, never
     * retried, so a tag that locks out after several tries is not pushed towards it. Nothing is
     * written. [existing] is the memory read before authenticating, used to know how many pages the
     * chip has and to keep each page's role.
     */
    fun unlockType2(tag: Tag, password: ByteArray, existing: MemoryDump?): Type2UnlockResult {
        val ul = MifareUltralight.get(tag) ?: return Type2UnlockResult.NotSupported
        // Ultralight C authenticates with a 16-byte 3DES key over a different command, not PWD_AUTH.
        if (ul.type == MifareUltralight.TYPE_ULTRALIGHT_C) return Type2UnlockResult.NotSupported
        if (password.size != PWD_AUTH_LENGTH) return Type2UnlockResult.WrongPassword
        val total = existing?.totalUnits ?: existing?.units?.size?.takeIf { it > 0 } ?: MAX_TYPE2_PAGES
        val pages = mutableMapOf<Int, ByteArray>()
        try {
            ul.connect()
            val pack = try {
                ul.transceive(byteArrayOf(PWD_AUTH) + password)
            } catch (e: TagLostException) {
                throw e
            } catch (_: IOException) {
                // A wrong password is answered with a NAK, which surfaces here as an I/O error.
                return Type2UnlockResult.WrongPassword
            }
            if (pack.size < PACK_LENGTH) return Type2UnlockResult.WrongPassword
            readPageRange(ul, 0, total, pages)
        } catch (_: TagLostException) {
            return Type2UnlockResult.TagLost
        } catch (e: IOException) {
            return Type2UnlockResult.Failed(e.javaClass.simpleName)
        } finally {
            ul.closeQuietly()
        }
        if (pages.isEmpty()) return Type2UnlockResult.Failed(null)
        val count = maxOf(total, (pages.keys.maxOrNull() ?: 0) + 1)
        val previousRoles = existing?.units?.associate { it.index to it.role }.orEmpty()
        val before = existing?.units?.count { it.hex == null } ?: count
        val units = (0 until count).map { i ->
            MemoryUnit(i, pages[i]?.toHex(), previousRoles[i] ?: MemoryRole.Data)
        }
        val after = units.count { it.hex == null }
        val dump = MemoryDump(MemoryKind.Pages, Type2Layout.PAGE_SIZE, units, existing?.totalUnits ?: count)
        return Type2UnlockResult.Read(dump, (before - after).coerceAtLeast(0))
    }

    /** Reads pages [from] until [until]; returns the page reading stopped at, or null when all were read. */
    private fun readPageRange(ul: MifareUltralight, from: Int, until: Int, into: MutableMap<Int, ByteArray>): Int? {
        var page = from
        while (page < until) {
            val chunk = try {
                ul.readPages(page)
            } catch (e: TagLostException) {
                throw e
            } catch (_: IOException) {
                return page
            }
            chunk.chunked(Type2Layout.PAGE_SIZE).forEachIndexed { i, bytes ->
                // A READ near the end wraps around to page 0: only pages in range are kept.
                if (page + i < until) into[page + i] = bytes
            }
            page += Type2Layout.PAGES_PER_READ
        }
        return null
    }

    private fun readClassicInfo(tag: Tag, supported: Boolean, state: ReadState) {
        // Android throws for some tags it enumerated as Classic and then cannot handle.
        val mc = runCatching { MifareClassic.get(tag) }.getOrNull() ?: return
        state.classicSize = mc.size
        state.classicType = mc.type
        val type = when (mc.type) {
            MifareClassic.TYPE_CLASSIC -> "Classic"
            MifareClassic.TYPE_PLUS -> "Plus"
            MifareClassic.TYPE_PRO -> "Pro"
            else -> "Unknown"
        }
        state.details += TechDetail.MifareClassic(type, mc.size, mc.sectorCount, mc.blockCount, supported)
    }

    /**
     * ISO 15693: GET SYSTEM INFORMATION for the memory layout, then the blocks one at a time.
     * A block that answers with an error flag (read-protected) is marked unreadable and reading
     * goes on; a lost tag ends it.
     */
    private fun readNfcV(tag: Tag, uid: ByteArray?, readMemory: Boolean, state: ReadState) {
        val v = NfcV.get(tag) ?: return
        var info: Iso15693SystemInfo? = null
        try {
            v.connect()
            var address: ByteArray? = uid
            info = systemInfo(v, address)
            if (info == null && uid != null) {
                address = null
                info = systemInfo(v, null)
            }
            val count = info?.blockCount
            val blockSize = info?.blockSize
            if (readMemory && count != null && blockSize != null) {
                val units = mutableListOf<MemoryUnit>()
                var lost = false
                for (block in 0 until minOf(count, MAX_NFCV_BLOCKS)) {
                    val data = try {
                        Iso15693.blockData(v.transceive(Iso15693.readSingleBlock(address, block)))
                    } catch (_: TagLostException) {
                        lost = true
                        null
                    } catch (_: IOException) {
                        null
                    }
                    if (lost) break
                    units += MemoryUnit(block, data?.toHex(), MemoryRole.Data)
                }
                if (lost) state.warnings += ReadWarning(WarningCode.TagLostDuringRead)
                if (units.any { it.hex == null } || units.size < count) {
                    state.warnings += ReadWarning(WarningCode.MemoryPartiallyRead)
                }
                if (units.isNotEmpty()) state.memory = MemoryDump(MemoryKind.Blocks, blockSize, units, count)
            }
        } finally {
            v.closeQuietly()
            state.details += TechDetail.NfcV(
                dsfId = v.dsfId.u(),
                responseFlags = v.responseFlags.u(),
                maxTransceiveLength = v.maxTransceiveLength,
                blockSize = info?.blockSize,
                blockCount = info?.blockCount,
                icReference = info?.icReference,
                afi = info?.afi,
            )
        }
    }

    private fun systemInfo(v: NfcV, address: ByteArray?) = try {
        Iso15693.parseSystemInfo(v.transceive(Iso15693.getSystemInfo(address)))
    } catch (e: TagLostException) {
        throw e
    } catch (_: IOException) {
        null
    }

    private fun readBarcode(tag: Tag, state: ReadState) {
        val b = NfcBarcode.get(tag) ?: return
        state.details += TechDetail.NfcBarcode(if (b.type == NfcBarcode.TYPE_KOVIO) "Kovio" else "Unknown", b.barcode.toHex())
    }

    /**
     * When Android refused to parse the message, the raw NDEF TLV can still be found in a Type 2
     * tag's memory and parsed here, leniently, so the inspector shows the records that are readable
     * and says exactly where the message breaks.
     */
    private fun recoverMalformedNdef(state: ReadState) {
        val ndef = state.ndef ?: return
        if (!state.ndefParseFailed || ndef.message != null) return
        val memory = state.memory?.takeIf { it.kind == MemoryKind.Pages } ?: return
        val data = memory.units.filter { it.index >= 4 }.sortedBy { it.index }
            .takeWhile { it.hex != null }
            .joinToString("") { it.hex!! }
        val bytes = Hex.decodeOrNull(data) ?: return
        val raw = Type2Layout.extractNdefTlv(bytes) ?: return
        state.ndef = ndef.copy(message = NdefInterpreter.interpret(raw))
    }

    private fun ByteArray.chunked(size: Int): List<ByteArray> = (indices step size).map { copyOfRange(it, minOf(it + size, this.size)) }

    private fun AndroidTagTechnology.closeQuietly() {
        try {
            close()
        } catch (_: IOException) {
            // Closing a tag that has left the field fails; there is nothing left to release.
        } catch (_: RuntimeException) {
        }
    }

    private companion object {
        /** ICODE SLIX2 has 80 blocks, the largest common Type 5 chips a few hundred. */
        const val MAX_NFCV_BLOCKS = 256

        /** PWD_AUTH: the command byte, the password length, and the length of the PACK it answers. */
        const val PWD_AUTH = 0x1B.toByte()
        const val PWD_AUTH_LENGTH = 4
        const val PACK_LENGTH = 2

        /** NTAG216, the largest common NTAG, has 231 pages; 256 covers it with room to spare. */
        const val MAX_TYPE2_PAGES = 256
    }
}

/** What authenticating a Type 2 tag with the owner's password and reading again produced. */
sealed interface Type2UnlockResult {
    /** The password was accepted; [dump] is the memory now readable, [newlyReadable] pages more. */
    data class Read(val dump: MemoryDump, val newlyReadable: Int) : Type2UnlockResult
    data object WrongPassword : Type2UnlockResult
    /** Not an NTAG or Ultralight EV1 (for example an Ultralight C, which uses a 3DES key). */
    data object NotSupported : Type2UnlockResult
    data object TagLost : Type2UnlockResult
    data class Failed(val detail: String?) : Type2UnlockResult
}
