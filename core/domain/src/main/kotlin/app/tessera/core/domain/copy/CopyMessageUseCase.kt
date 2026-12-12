package app.tessera.core.domain.copy

import app.tessera.core.common.Hex
import app.tessera.core.model.NdefMessageInfo
import app.tessera.core.protocol.ndef.MessageCopy
import javax.inject.Inject

/**
 * "Copy to another tag": hands the message just read (or kept in the history) to the writer as an
 * editable draft. Nothing is written until the owner confirms in the writer and taps a tag.
 */
class CopyMessageUseCase @Inject constructor(private val handoff: DraftHandoff) {
    /** False when there is no complete record to copy. */
    operator fun invoke(message: NdefMessageInfo, source: String?): Boolean {
        val bytes = Hex.decodeOrNull(message.rawHex) ?: return false
        val draft = MessageCopy.toDraft(bytes) ?: return false
        handoff.offer(draft, source)
        return true
    }
}
