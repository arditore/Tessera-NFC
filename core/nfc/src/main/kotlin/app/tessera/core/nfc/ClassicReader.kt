package app.tessera.core.nfc

import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.MifareClassic
import app.tessera.core.common.toHex
import app.tessera.core.model.ApduFailure
import app.tessera.core.model.ClassicReadResult
import app.tessera.core.model.MemoryDump
import app.tessera.core.model.MemoryKind
import app.tessera.core.model.MemoryRole
import app.tessera.core.model.MemoryUnit
import java.io.IOException
import javax.inject.Inject

/**
 * Reads a MIFARE Classic tag's sectors with the three keys Android publishes in its own API
 * ([MifareClassic.KEY_DEFAULT], [MifareClassic.KEY_MIFARE_APPLICATION_DIRECTORY],
 * [MifareClassic.KEY_NFC_FORUM]) as key A. These are the keys of a blank card, of the MIFARE
 * application directory and of NFC Forum formatted cards; Android's own NDEF support uses them.
 *
 * The owner can add their own keys for their own card (see [read]); those are tried too. Nothing
 * else is tried: no dictionary, no brute force, no attack on the cipher. A sector that opens with
 * none of the keys in hand is reported as locked and left alone. Only run when the owner asks for
 * it, on the tag in front of the phone.
 */
class ClassicReader @Inject constructor() {

    /**
     * Reads the tag's sectors. The public keys are always tried; [extraKeys] are the owner's own
     * keys, supplied for their own card, tried as key A then key B after the public ones. No key is
     * ever guessed or derived: a sector that opens with none of the keys in hand stays unread.
     */
    fun read(tag: Tag, extraKeys: List<ByteArray> = emptyList()): ClassicReadResult {
        val mc = runCatching { MifareClassic.get(tag) }.getOrNull() ?: return ClassicReadResult.Failed(ApduFailure.NotIsoDep)
        val keys = PUBLIC_KEYS + extraKeys.filter { it.size == CLASSIC_KEY_SIZE }
        val units = mutableListOf<MemoryUnit>()
        var sectorsRead = 0
        var sectorsLocked = 0
        try {
            mc.connect()
            for (sector in 0 until mc.sectorCount) {
                val first = mc.sectorToBlock(sector)
                val count = mc.getBlockCountInSector(sector)
                val authenticated = authenticate(mc, sector, keys)
                if (authenticated) sectorsRead++ else sectorsLocked++
                for (offset in 0 until count) {
                    val block = first + offset
                    val data = if (authenticated) {
                        try {
                            mc.readBlock(block).toHex()
                        } catch (e: TagLostException) {
                            throw e
                        } catch (_: IOException) {
                            null
                        }
                    } else {
                        null
                    }
                    val role = when {
                        block == 0 -> MemoryRole.Manufacturer
                        offset == count - 1 -> MemoryRole.SectorTrailer
                        else -> MemoryRole.Data
                    }
                    units += MemoryUnit(block, data, role, sector)
                }
            }
        } catch (_: TagLostException) {
            return ClassicReadResult.Failed(ApduFailure.TagLost)
        } catch (_: IOException) {
            return ClassicReadResult.Failed(ApduFailure.IoError)
        } catch (_: RuntimeException) {
            return ClassicReadResult.Failed(ApduFailure.IoError)
        } finally {
            try {
                mc.close()
            } catch (_: IOException) {
            }
        }
        return ClassicReadResult.Read(
            dump = MemoryDump(MemoryKind.Sectors, MifareClassic.BLOCK_SIZE, units, mc.blockCount),
            sectorsRead = sectorsRead,
            sectorsLocked = sectorsLocked,
        )
    }

    /**
     * A failed authentication halts the card; it answers nothing more until it is selected again,
     * so the connection is reopened before the next key.
     */
    private fun authenticate(mc: MifareClassic, sector: Int, keys: List<ByteArray>): Boolean {
        for (key in keys) {
            if (tryAuth(mc, sector, key, keyA = true)) return true
            if (tryAuth(mc, sector, key, keyA = false)) return true
        }
        return false
    }

    private fun tryAuth(mc: MifareClassic, sector: Int, key: ByteArray, keyA: Boolean): Boolean {
        val ok = try {
            if (keyA) mc.authenticateSectorWithKeyA(sector, key) else mc.authenticateSectorWithKeyB(sector, key)
        } catch (e: TagLostException) {
            throw e
        } catch (_: IOException) {
            false
        }
        if (ok) return true
        // A failed authentication halts the card; it answers nothing more until selected again.
        mc.close()
        mc.connect()
        return false
    }

    private companion object {
        /** Every MIFARE Classic key is 6 bytes, key A and key B alike. */
        const val CLASSIC_KEY_SIZE = 6

        val PUBLIC_KEYS = listOf(
            MifareClassic.KEY_DEFAULT,
            MifareClassic.KEY_MIFARE_APPLICATION_DIRECTORY,
            MifareClassic.KEY_NFC_FORUM,
        )
    }
}
