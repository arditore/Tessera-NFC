package app.tessera.core.domain.usecase

import app.tessera.core.domain.repository.NfcRepository
import app.tessera.core.model.ApduFailure
import app.tessera.core.model.ApduResult
import app.tessera.core.model.DraftValidation
import app.tessera.core.model.NdefDraft
import app.tessera.core.model.TagOperation
import app.tessera.core.protocol.apdu.ApduParse
import app.tessera.core.protocol.apdu.CommandApduParser
import app.tessera.core.protocol.ndef.DraftEncoder
import javax.inject.Inject

class ValidateDraftUseCase @Inject constructor() {
    operator fun invoke(draft: NdefDraft): DraftValidation = DraftEncoder.validate(draft)
}

/**
 * Arms a write for the next tag, after the owner confirmed it. Only a draft that validates can be
 * armed, and the bytes armed are the bytes that were previewed.
 */
class ArmWriteUseCase @Inject constructor(private val nfc: NfcRepository) {
    operator fun invoke(validation: DraftValidation, recordCount: Int): Boolean {
        val hex = validation.messageHex ?: return false
        if (!validation.isValid) return false
        nfc.arm(TagOperation.Write(messageHex = hex, recordCount = recordCount, allowFormat = true))
        return true
    }
}

/** Checks a command's structure before it is sent; a malformed one never reaches the card. */
class SendApduUseCase @Inject constructor(private val nfc: NfcRepository) {
    suspend operator fun invoke(commandText: String): ApduResult = when (val parsed = CommandApduParser.parse(commandText)) {
        is ApduParse.Invalid -> ApduResult.Failed(ApduFailure.InvalidCommand, parsed.detail)
        is ApduParse.Valid -> nfc.transceive(parsed.apdu.bytes)
    }
}
