package app.tessera.core.model

import kotlinx.serialization.Serializable

/**
 * The tag technologies Android exposes through `android.nfc.tech`. A tag reports several at
 * once: an NTAG215 is NfcA, MifareUltralight and Ndef (or NdefFormatable when blank).
 */
@Serializable
enum class TagTechnology(val androidClassName: String, val shortName: String) {
    NfcA("android.nfc.tech.NfcA", "NFC-A"),
    NfcB("android.nfc.tech.NfcB", "NFC-B"),
    NfcF("android.nfc.tech.NfcF", "NFC-F"),
    NfcV("android.nfc.tech.NfcV", "NFC-V"),
    IsoDep("android.nfc.tech.IsoDep", "ISO-DEP"),
    Ndef("android.nfc.tech.Ndef", "NDEF"),
    NdefFormatable("android.nfc.tech.NdefFormatable", "NDEF formatable"),
    MifareUltralight("android.nfc.tech.MifareUltralight", "MIFARE Ultralight"),
    MifareClassic("android.nfc.tech.MifareClassic", "MIFARE Classic"),
    NfcBarcode("android.nfc.tech.NfcBarcode", "NFC Barcode"),
    ;

    /** The standard behind it, for the inspector. */
    val standard: String
        get() = when (this) {
            NfcA -> "ISO/IEC 14443-3A"
            NfcB -> "ISO/IEC 14443-3B"
            NfcF -> "JIS X 6319-4 (FeliCa)"
            NfcV -> "ISO/IEC 15693"
            IsoDep -> "ISO/IEC 14443-4"
            Ndef -> "NFC Forum NDEF"
            NdefFormatable -> "NFC Forum NDEF"
            MifareUltralight -> "NFC Forum Type 2 (NXP)"
            MifareClassic -> "NXP MIFARE Classic"
            NfcBarcode -> "Thinfilm NFC Barcode"
        }

    companion object {
        fun fromAndroidClassName(name: String): TagTechnology? = entries.firstOrNull { it.androidClassName == name }
    }
}
