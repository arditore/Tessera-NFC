package app.tessera.core.nfc

import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.MifareUltralight
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import app.tessera.core.common.Hex
import app.tessera.core.common.toHex
import app.tessera.core.model.CopyOutcome
import app.tessera.core.model.OperationFailure
import app.tessera.core.model.OperationOutcome
import app.tessera.core.model.TagOperation
import app.tessera.core.model.Verification
import app.tessera.core.protocol.ndef.NdefEncoder
import java.io.IOException
import javax.inject.Inject

/**
 * Carries out an armed operation on a tag, and only reports success for what can be shown to
 * have happened.
 *
 * Every write on an NDEF tag is followed by reading the message back and comparing it with what
 * was sent, byte for byte. A write call that returns without error but leaves different bytes on
 * the tag is a failure. The one case Android cannot verify in the same tap (a tag it has just
 * formatted, whose list of technologies was fixed before it became NDEF) is reported as such, with
 * a way to verify by tapping again, never as "verified".
 */
class TagWriter @Inject constructor() {

    fun perform(tag: Tag, operation: TagOperation): OperationOutcome = when (operation) {
        is TagOperation.Write -> write(tag, operation)
        TagOperation.Erase -> erase(tag)
        TagOperation.Format -> format(tag)
        is TagOperation.Verify -> verify(tag, operation)
        is TagOperation.CopyPages -> copyPages(tag, operation)
    }

    private fun write(tag: Tag, op: TagOperation.Write): OperationOutcome {
        val bytes = Hex.decodeOrNull(op.messageHex) ?: return OperationOutcome.Failure(op, OperationFailure.InvalidMessage)
        val message = try {
            NdefMessage(bytes)
        } catch (_: FormatException) {
            return OperationOutcome.Failure(op, OperationFailure.InvalidMessage)
        }
        Ndef.get(tag)?.let { return writeNdef(it, op, message, bytes) }
        if (op.allowFormat) NdefFormatable.get(tag)?.let { return formatWith(it, op, message, bytes.size) }
        return OperationOutcome.Failure(op, OperationFailure.NotNdefCapable)
    }

    private fun erase(tag: Tag): OperationOutcome {
        val op = TagOperation.Erase
        val ndef = Ndef.get(tag) ?: return OperationOutcome.Failure(
            op,
            if (NdefFormatable.get(tag) != null) OperationFailure.NotFormatted else OperationFailure.NotNdefCapable,
        )
        val bytes = NdefEncoder.emptyMessage()
        return writeNdef(ndef, op, NdefMessage(bytes), bytes)
    }

    private fun format(tag: Tag): OperationOutcome {
        val op = TagOperation.Format
        val formatable = NdefFormatable.get(tag) ?: return OperationOutcome.Failure(
            op,
            if (Ndef.get(tag) != null) OperationFailure.AlreadyFormatted else OperationFailure.NotNdefCapable,
        )
        return try {
            formatable.connect()
            formatable.format(null)
            OperationOutcome.Success(op, bytes = 0, capacity = null, verification = Verification.NeedsRescan, formatted = true)
        } catch (_: TagLostException) {
            OperationOutcome.Failure(op, OperationFailure.TagLost, detail = PARTIAL)
        } catch (e: IOException) {
            OperationOutcome.Failure(op, OperationFailure.FormatFailed, detail = e.message)
        } catch (_: FormatException) {
            OperationOutcome.Failure(op, OperationFailure.FormatFailed)
        } finally {
            closeQuietly(formatable)
        }
    }

    private fun verify(tag: Tag, op: TagOperation.Verify): OperationOutcome {
        val ndef = Ndef.get(tag) ?: return OperationOutcome.Failure(op, OperationFailure.NotFormatted)
        return try {
            ndef.connect()
            val readBack = ndef.ndefMessage?.toByteArray()
            val expected = Hex.decodeOrNull(op.expectedHex)
            if (readBack != null && expected != null && readBack.contentEquals(expected)) {
                OperationOutcome.Success(op, readBack.size, ndef.maxSize, Verification.Verified)
            } else {
                OperationOutcome.Failure(op, OperationFailure.VerificationMismatch, detail = readBack?.toHex())
            }
        } catch (_: TagLostException) {
            OperationOutcome.Failure(op, OperationFailure.TagLost)
        } catch (e: IOException) {
            OperationOutcome.Failure(op, OperationFailure.IoError, detail = e.message)
        } catch (_: FormatException) {
            OperationOutcome.Failure(op, OperationFailure.VerificationMismatch, detail = "malformed")
        } finally {
            closeQuietly(ndef)
        }
    }

    private fun writeNdef(ndef: Ndef, op: TagOperation, message: NdefMessage, bytes: ByteArray): OperationOutcome {
        // Both checks come from what the tag announced at discovery, before the radio is used.
        if (!ndef.isWritable) return OperationOutcome.Failure(op, OperationFailure.ReadOnly)
        if (bytes.size > ndef.maxSize) {
            return OperationOutcome.Failure(op, OperationFailure.TooLarge, required = bytes.size, available = ndef.maxSize)
        }
        return try {
            ndef.connect()
            ndef.writeNdefMessage(message)
            val readBack = ndef.ndefMessage?.toByteArray()
            if (readBack != null && readBack.contentEquals(bytes)) {
                OperationOutcome.Success(op, bytes.size, ndef.maxSize, Verification.Verified)
            } else {
                OperationOutcome.Failure(op, OperationFailure.VerificationMismatch, detail = readBack?.toHex())
            }
        } catch (_: TagLostException) {
            OperationOutcome.Failure(op, OperationFailure.TagLost, detail = PARTIAL)
        } catch (_: FormatException) {
            OperationOutcome.Failure(op, OperationFailure.InvalidMessage)
        } catch (e: IOException) {
            OperationOutcome.Failure(op, OperationFailure.IoError, detail = e.message)
        } finally {
            closeQuietly(ndef)
        }
    }

    private fun formatWith(formatable: NdefFormatable, op: TagOperation.Write, message: NdefMessage, size: Int): OperationOutcome = try {
        formatable.connect()
        formatable.format(message)
        OperationOutcome.Success(op, bytes = size, capacity = null, verification = Verification.NeedsRescan, formatted = true)
    } catch (_: TagLostException) {
        OperationOutcome.Failure(op, OperationFailure.TagLost, detail = PARTIAL)
    } catch (e: IOException) {
        // Formatting fails, among other reasons, when the message does not fit the blank tag.
        OperationOutcome.Failure(op, OperationFailure.FormatFailed, detail = e.message)
    } catch (_: FormatException) {
        OperationOutcome.Failure(op, OperationFailure.InvalidMessage)
    } finally {
        closeQuietly(formatable)
    }

    /**
     * Copies raw data pages onto a Type 2 destination, then reads every one back and compares.
     *
     * Only pages 4 and beyond are ever written: pages 0 to 3 are the destination's own serial
     * number, lock bytes and capability container, and the configuration and password pages are left
     * untouched too, so a copy can never change the destination's identity or lock it shut. What is
     * written is read back; the outcome says how many pages matched and names any that did not,
     * never claiming a fuller copy than happened.
     */
    private fun copyPages(tag: Tag, op: TagOperation.CopyPages): OperationOutcome {
        val ul = MifareUltralight.get(tag) ?: return OperationOutcome.Failure(op, OperationFailure.NotCopyable)
        val pages = op.pages
            .filter { it.index >= FIRST_DATA_PAGE }
            .mapNotNull { page -> Hex.decodeOrNull(page.hex)?.takeIf { it.size == MifareUltralight.PAGE_SIZE }?.let { page.index to it } }
        if (pages.isEmpty()) return OperationOutcome.Failure(op, OperationFailure.NotCopyable)
        return try {
            ul.connect()
            val password = op.password
            if (password != null && !authenticate(ul, password)) {
                return OperationOutcome.Failure(op, OperationFailure.WrongSecret)
            }
            var written = 0
            for ((index, bytes) in pages) {
                ul.writePage(index, bytes)
                written++
            }
            val failed = mutableListOf<Int>()
            var verified = 0
            for ((index, bytes) in pages) {
                // readPages returns four pages; the first is the one asked for.
                val readBack = ul.readPages(index).copyOfRange(0, MifareUltralight.PAGE_SIZE)
                if (readBack.contentEquals(bytes)) verified++ else failed += index
            }
            val verification = if (failed.isEmpty()) Verification.Verified else Verification.Partial
            if (verified == 0) {
                OperationOutcome.Failure(op, OperationFailure.VerificationMismatch, detail = "0/${pages.size}")
            } else {
                OperationOutcome.Success(
                    op,
                    bytes = verified * MifareUltralight.PAGE_SIZE,
                    capacity = null,
                    verification = verification,
                    copy = CopyOutcome(written, verified, failed),
                )
            }
        } catch (_: TagLostException) {
            OperationOutcome.Failure(op, OperationFailure.TagLost, detail = PARTIAL)
        } catch (e: IOException) {
            OperationOutcome.Failure(op, OperationFailure.IoError, detail = e.message)
        } finally {
            closeQuietly(ul)
        }
    }

    private fun authenticate(ul: MifareUltralight, password: ByteArray): Boolean = try {
        password.size == PWD_AUTH_LENGTH && ul.transceive(byteArrayOf(PWD_AUTH) + password).size >= PACK_LENGTH
    } catch (_: IOException) {
        false
    }

    private fun closeQuietly(technology: android.nfc.tech.TagTechnology) {
        try {
            technology.close()
        } catch (_: IOException) {
        } catch (_: RuntimeException) {
        }
    }

    private companion object {
        /** A write cut short may leave the tag half written; the message says so. */
        const val PARTIAL = "partial"

        /** Pages 0 to 3 are the tag's own identity and are never overwritten by a copy. */
        const val FIRST_DATA_PAGE = 4

        const val PWD_AUTH = 0x1B.toByte()
        const val PWD_AUTH_LENGTH = 4
        const val PACK_LENGTH = 2
    }
}
