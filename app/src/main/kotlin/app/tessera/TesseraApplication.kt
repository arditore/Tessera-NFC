package app.tessera

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TesseraApplication : Application() {

    @Inject
    lateinit var recorder: ScanHistoryRecorder

    @Inject
    lateinit var privateModeGuard: PrivateModeGuard

    override fun onCreate() {
        super.onCreate()
        recorder.start()
        privateModeGuard.start()
    }
}
