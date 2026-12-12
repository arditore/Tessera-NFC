package app.tessera.core.ui.component

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.tessera.core.model.NfcAvailability
import app.tessera.core.ui.R
import app.tessera.core.ui.icon.FieldIcons

/** Says why tags cannot be read right now, and offers the way out; nothing when they can. */
@Composable
fun NfcStatusBanner(availability: NfcAvailability, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    when (availability) {
        NfcAvailability.Enabled -> Unit
        NfcAvailability.Unsupported -> InlineBanner(
            title = stringResource(R.string.nfc_unsupported_title),
            body = stringResource(R.string.nfc_unsupported_body),
            tone = Tone.Negative,
            icon = FieldIcons.Nfc,
            modifier = modifier,
        )
        NfcAvailability.Changing -> InlineBanner(title = stringResource(R.string.nfc_changing_title), tone = Tone.Neutral, icon = FieldIcons.Nfc, modifier = modifier)
        NfcAvailability.Disabled -> InlineBanner(
            title = stringResource(R.string.nfc_off_title),
            body = stringResource(R.string.nfc_off_body),
            tone = Tone.Caution,
            icon = FieldIcons.Nfc,
            modifier = modifier,
            action = {
                FilledTonalButton(onClick = {
                    try {
                        context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: ActivityNotFoundException) {
                        context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }) { Text(stringResource(R.string.nfc_open_settings)) }
            },
        )
    }
}
