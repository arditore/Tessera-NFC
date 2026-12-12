package app.tessera.core.domain.copy

import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.TagSnapshot
import app.tessera.core.model.TechDetail

/**
 * Everything read from a tag as plain text, for copying to the clipboard. The identifier is left
 * out when [includeIdentifier] is false, and the memory dump too when [includeMemory] is.
 */
object TagReport {

    fun text(snapshot: TagSnapshot, includeIdentifier: Boolean, includeMemory: Boolean = true): String = buildString {
        val id = snapshot.identification
        appendLine(id.chipName ?: id.family.label)
        id.manufacturer?.let { appendLine("Manufacturer: $it") }
        appendLine("Type: ${id.family.label}")
        if (includeIdentifier) snapshot.uidHex?.let { appendLine("UID: ${it.chunked(2).joinToString(":")}") }
        appendLine("Technologies: ${snapshot.technologies.joinToString(", ") { it.shortName }}")
        for (detail in snapshot.details) detailLine(detail)?.let { appendLine(it) }

        snapshot.ndef?.let { ndef ->
            appendLine()
            appendLine("NDEF (${ndef.type}): ${ndef.message?.byteLength ?: 0} of ${ndef.maxSize} bytes, ${if (ndef.writable) "writable" else "read-only"}")
            ndef.message?.let { message ->
                message.records.forEach { record ->
                    appendLine("  #${record.index + 1} ${record.tnf.name} ${record.typeHex.ifEmpty { "-" }}: ${describe(record.decoded)}")
                }
                message.parseError?.let { appendLine("  Malformed: $it") }
                appendLine("  Raw: ${message.rawHex}")
            }
            ndef.readError?.let { appendLine("  $it") }
        }

        if (includeMemory) {
            snapshot.memory?.let { memory ->
                appendLine()
                appendLine("Memory (${memory.kind.name.lowercase()}, ${memory.unitSize} bytes each):")
                for (unit in memory.units) {
                    if (!includeIdentifier && unit.role.name in IDENTIFYING_ROLES) continue
                    appendLine("  %03d  %s".format(unit.index, unit.hex?.chunked(2)?.joinToString(" ") ?: "-- unreadable --"))
                }
            }
        }
        if (snapshot.warnings.isNotEmpty()) {
            appendLine()
            snapshot.warnings.forEach { appendLine("! ${it.code.name}${it.detail?.let { d -> " ($d)" } ?: ""}") }
        }
    }.trimEnd()

    fun describe(payload: DecodedPayload): String = when (payload) {
        is DecodedPayload.Text -> "\"${payload.text}\" (${payload.languageCode})"
        is DecodedPayload.Uri -> payload.uri
        is DecodedPayload.SmartPoster -> listOfNotNull(payload.uri, payload.titles.firstOrNull()?.text).joinToString(" · ")
        is DecodedPayload.Mime -> "${payload.mimeType}${payload.text?.let { ": $it" } ?: ""}"
        is DecodedPayload.WifiCredential -> "Wi-Fi ${payload.ssid ?: "?"} (${payload.authentication ?: "?"})"
        is DecodedPayload.AndroidApp -> "Android app ${payload.packageName}"
        is DecodedPayload.External -> "${payload.type}${payload.text?.let { ": $it" } ?: ""}"
        DecodedPayload.Empty -> "empty"
        is DecodedPayload.Opaque -> payload.text ?: payload.reason
    }

    private fun detailLine(detail: TechDetail): String? = when (detail) {
        is TechDetail.NfcA -> "NfcA: ATQA ${detail.atqaHex}, SAK %02X".format(detail.sak)
        is TechDetail.NfcB -> "NfcB: application data ${detail.applicationDataHex}, protocol info ${detail.protocolInfoHex}"
        is TechDetail.NfcF -> "NfcF: manufacturer ${detail.manufacturerHex}, system code ${detail.systemCodeHex}"
        is TechDetail.NfcV -> "NfcV: DSFID %02X".format(detail.dsfId) +
            (detail.blockCount?.let { ", $it blocks of ${detail.blockSize} bytes" } ?: "")
        is TechDetail.IsoDep -> "IsoDep: historical bytes ${detail.historicalBytesHex ?: "-"}"
        is TechDetail.MifareUltralight -> "MIFARE Ultralight: ${detail.productName ?: detail.type}"
        is TechDetail.MifareClassic -> "MIFARE Classic: ${detail.sizeBytes} bytes, ${detail.sectorCount} sectors"
        is TechDetail.NfcBarcode -> "Barcode: ${detail.barcodeHex}"
        is TechDetail.Ndef, TechDetail.NdefFormatable -> null
    }

    private val IDENTIFYING_ROLES = setOf("Uid", "Manufacturer")
}
