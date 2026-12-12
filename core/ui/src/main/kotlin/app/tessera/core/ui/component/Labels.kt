package app.tessera.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.DraftProblem
import app.tessera.core.model.OperationFailure
import app.tessera.core.model.OperationOutcome
import app.tessera.core.model.ReadWarning
import app.tessera.core.model.RecordKind
import app.tessera.core.model.WarningCode
import app.tessera.core.ui.R
import app.tessera.core.ui.icon.FieldIcons

/** The model's states in words. One place, so the same thing is always said the same way. */
object Labels {

    @Composable
    fun warning(warning: ReadWarning): String = when (warning.code) {
        WarningCode.NdefReadFailed -> stringResource(R.string.warning_ndef_read_failed)
        WarningCode.MemoryPartiallyRead -> stringResource(R.string.warning_memory_partial)
        WarningCode.TagLostDuringRead -> stringResource(R.string.warning_tag_lost)
        WarningCode.TechnologyFailed -> stringResource(R.string.warning_technology_failed, warning.detail.orEmpty())
        WarningCode.ClassicUnsupportedByDevice -> stringResource(R.string.warning_classic_unsupported)
        WarningCode.NdefMalformed -> stringResource(R.string.warning_ndef_malformed)
    }

    @Composable
    fun failure(failure: OperationOutcome.Failure): String = when (failure.reason) {
        OperationFailure.ReadOnly -> stringResource(R.string.failure_read_only)
        OperationFailure.TooLarge -> {
            val required = failure.required
            val available = failure.available
            if (required != null && available != null) {
                stringResource(R.string.failure_too_large, Format.bytes(required), Format.bytes(available))
            } else {
                stringResource(R.string.failure_too_large_short)
            }
        }
        OperationFailure.NotNdefCapable -> stringResource(R.string.failure_not_ndef)
        OperationFailure.NotFormatted -> stringResource(R.string.failure_not_formatted)
        OperationFailure.AlreadyFormatted -> stringResource(R.string.failure_already_formatted)
        OperationFailure.TagLost -> stringResource(R.string.failure_tag_lost)
        OperationFailure.IoError -> stringResource(R.string.failure_io)
        OperationFailure.InvalidMessage -> stringResource(R.string.failure_invalid_message)
        OperationFailure.FormatFailed -> stringResource(R.string.failure_format_failed)
        OperationFailure.VerificationMismatch -> stringResource(R.string.failure_mismatch)
        OperationFailure.Expired -> stringResource(R.string.failure_expired)
        OperationFailure.NotCopyable -> stringResource(R.string.failure_not_copyable)
        OperationFailure.WrongSecret -> stringResource(R.string.failure_wrong_secret)
    }

    @Composable
    fun problem(problem: DraftProblem): String = stringResource(
        when (problem) {
            DraftProblem.NoRecords -> R.string.problem_no_records
            DraftProblem.Empty -> R.string.problem_empty
            DraftProblem.InvalidUrl -> R.string.problem_invalid_url
            DraftProblem.InvalidUri -> R.string.problem_invalid_uri
            DraftProblem.InvalidMimeType -> R.string.problem_invalid_mime
            DraftProblem.InvalidHex -> R.string.problem_invalid_hex
            DraftProblem.InvalidLanguage -> R.string.problem_invalid_language
            DraftProblem.InvalidDomain -> R.string.problem_invalid_domain
            DraftProblem.InvalidType -> R.string.problem_invalid_type
            DraftProblem.InvalidPackageName -> R.string.problem_invalid_package
            DraftProblem.MustBeEmpty -> R.string.problem_must_be_empty
            DraftProblem.TooLong -> R.string.problem_too_long
            DraftProblem.ReservedTnf -> R.string.problem_reserved_tnf
            DraftProblem.InvalidPhone -> R.string.problem_invalid_phone
            DraftProblem.InvalidEmail -> R.string.problem_invalid_email
            DraftProblem.InvalidCoordinate -> R.string.problem_invalid_coordinate
            DraftProblem.InvalidPassword -> R.string.problem_invalid_password
            DraftProblem.InvalidSsid -> R.string.problem_invalid_ssid
            DraftProblem.NothingToSave -> R.string.problem_nothing_to_save
        },
    )

    @Composable
    fun kind(kind: RecordKind): String = stringResource(
        when (kind) {
            RecordKind.Text -> R.string.kind_text
            RecordKind.Url -> R.string.kind_url
            RecordKind.Uri -> R.string.kind_uri
            RecordKind.Phone -> R.string.kind_phone
            RecordKind.Email -> R.string.kind_email
            RecordKind.Sms -> R.string.kind_sms
            RecordKind.Geo -> R.string.kind_geo
            RecordKind.Wifi -> R.string.kind_wifi
            RecordKind.Contact -> R.string.kind_contact
            RecordKind.Mime -> R.string.kind_mime
            RecordKind.External -> R.string.kind_external
            RecordKind.AndroidApp -> R.string.kind_android_app
            RecordKind.Custom -> R.string.kind_custom
        },
    )

    /** What a decoded record is, in the same words the writer uses for the kinds it writes. */
    @Composable
    fun kindOf(decoded: DecodedPayload): String = when (decoded) {
        is DecodedPayload.Text -> Labels.kind(RecordKind.Text)
        is DecodedPayload.Uri -> when {
            decoded.uri.startsWith("tel:") -> Labels.kind(RecordKind.Phone)
            decoded.uri.startsWith("mailto:") -> Labels.kind(RecordKind.Email)
            decoded.uri.startsWith("sms:") -> Labels.kind(RecordKind.Sms)
            decoded.uri.startsWith("geo:") -> Labels.kind(RecordKind.Geo)
            decoded.uri.startsWith("http") -> Labels.kind(RecordKind.Url)
            else -> Labels.kind(RecordKind.Uri)
        }
        is DecodedPayload.SmartPoster -> stringResource(R.string.record_smart_poster)
        is DecodedPayload.Mime -> if (decoded.mimeType.startsWith("text/vcard") || decoded.mimeType.startsWith("text/x-vcard")) {
            Labels.kind(RecordKind.Contact)
        } else {
            Labels.kind(RecordKind.Mime)
        }
        is DecodedPayload.WifiCredential -> Labels.kind(RecordKind.Wifi)
        is DecodedPayload.AndroidApp -> Labels.kind(RecordKind.AndroidApp)
        is DecodedPayload.External -> Labels.kind(RecordKind.External)
        DecodedPayload.Empty -> stringResource(R.string.record_empty)
        is DecodedPayload.Opaque -> Labels.kind(RecordKind.Custom)
    }

    fun kindIcon(kind: RecordKind): ImageVector = when (kind) {
        RecordKind.Text -> FieldIcons.TextFields
        RecordKind.Url -> FieldIcons.Link
        RecordKind.Uri -> FieldIcons.OpenInNew
        RecordKind.Phone -> FieldIcons.Smartphone
        RecordKind.Email -> FieldIcons.Send
        RecordKind.Sms -> FieldIcons.Description
        RecordKind.Geo -> FieldIcons.Layers
        RecordKind.Wifi -> FieldIcons.Wifi
        RecordKind.Contact -> FieldIcons.Apps
        RecordKind.Mime -> FieldIcons.Description
        RecordKind.External -> FieldIcons.Extension
        RecordKind.AndroidApp -> FieldIcons.Apps
        RecordKind.Custom -> FieldIcons.Code
    }
}
