package app.tessera.core.nfc

import android.content.Context
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.os.Build
import app.tessera.core.model.DeviceCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Reads what the phone's NFC hardware can do from the system's feature list and the adapter. */
class DeviceCapabilitiesReader @Inject constructor(@ApplicationContext private val context: Context) {

    fun read(): DeviceCapabilities {
        val pm = context.packageManager
        val adapter = NfcAdapter.getDefaultAdapter(context)
        return DeviceCapabilities(
            hasNfc = adapter != null && pm.hasSystemFeature(PackageManager.FEATURE_NFC),
            hostCardEmulation = pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION),
            hostCardEmulationNfcF = pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION_NFCF),
            offHostUicc = pm.hasSystemFeature(FEATURE_NFC_UICC),
            offHostEse = pm.hasSystemFeature(FEATURE_NFC_ESE),
            mifareClassic = pm.hasSystemFeature(FEATURE_MIFARE),
            secureNfcSupported = if (adapter != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                askAdapter { adapter.isSecureNfcSupported }
            } else {
                null
            },
            secureNfcEnabled = if (adapter != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                askAdapter { adapter.isSecureNfcEnabled }
            } else {
                null
            },
            observeModeSupported = if (adapter != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                askAdapter { adapter.isObserveModeSupported }
            } else {
                null
            },
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
        )
    }

    /** The adapter throws when the NFC service is unavailable (switching state, or no controller). */
    private inline fun askAdapter(question: () -> Boolean): Boolean? = try {
        question()
    } catch (_: UnsupportedOperationException) {
        null
    } catch (_: IllegalStateException) {
        null
    } catch (_: SecurityException) {
        null
    }

    private companion object {
        // Constants that exist in PackageManager only from later API levels, or not at all.
        const val FEATURE_NFC_UICC = "android.hardware.nfc.uicc"
        const val FEATURE_NFC_ESE = "android.hardware.nfc.ese"

        /** Declared by phones whose NXP controller handles MIFARE Classic's proprietary framing. */
        const val FEATURE_MIFARE = "com.nxp.mifare"
    }
}
