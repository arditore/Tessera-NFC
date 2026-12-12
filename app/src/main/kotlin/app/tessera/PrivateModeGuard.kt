package app.tessera

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.tessera.core.common.ApplicationScope
import app.tessera.core.domain.repository.NfcRepository
import app.tessera.core.domain.repository.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * In private mode the last scan is forgotten as soon as the app leaves the screen. The process
 * lifecycle is used rather than the activity's, so turning the phone does not wipe the result.
 */
@Singleton
class PrivateModeGuard @Inject constructor(
    private val nfc: NfcRepository,
    settings: SettingsRepository,
    @ApplicationScope scope: CoroutineScope,
) : DefaultLifecycleObserver {

    private val privateMode = settings.settings.map { it.privateMode }.stateIn(scope, SharingStarted.Eagerly, false)

    fun start() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onStop(owner: LifecycleOwner) {
        if (privateMode.value) nfc.clearSession()
    }
}
