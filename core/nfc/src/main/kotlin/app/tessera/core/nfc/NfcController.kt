package app.tessera.core.nfc

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.IsoDep
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.tessera.core.common.ApplicationScope
import app.tessera.core.common.Clock
import app.tessera.core.common.IoDispatcher
import app.tessera.core.common.toHex
import app.tessera.core.common.u
import app.tessera.core.domain.repository.NfcRepository
import app.tessera.core.domain.repository.SettingsRepository
import app.tessera.core.model.ApduExchange
import app.tessera.core.model.ApduFailure
import app.tessera.core.model.ApduResult
import app.tessera.core.model.AppSettings
import app.tessera.core.model.ClassicReadResult
import app.tessera.core.model.DeviceCapabilities
import app.tessera.core.model.MemoryUnit
import app.tessera.core.model.NfcAvailability
import app.tessera.core.model.NfcStatus
import app.tessera.core.model.OperationFailure
import app.tessera.core.model.OperationOutcome
import app.tessera.core.model.PendingOperation
import app.tessera.core.model.ReadFailure
import app.tessera.core.model.TagAuth
import app.tessera.core.model.TagEvent
import app.tessera.core.model.TagOperation
import app.tessera.core.model.TagSnapshot
import app.tessera.core.model.TagTechnology
import app.tessera.core.model.UnlockResult
import app.tessera.core.model.Verification
import app.tessera.core.protocol.apdu.StatusWords
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The single owner of the NFC controller.
 *
 * Tags are received in reader mode, only while the app's activity is in front ([attach] /
 * [detach]); the manifest declares no tag intent filter, so the app never starts, and never reads,
 * because a tag came near the phone while it was elsewhere. Every exchange with a tag runs on the
 * I/O dispatcher behind one mutex: a read, a write and an APDU can never interleave on the radio.
 *
 * What is learnt about a tag stays in memory ([lastSnapshot]); this class writes nothing to disk.
 */
@Singleton
class NfcController @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val clock: Clock,
    private val reader: TagReader,
    private val writer: TagWriter,
    private val classicReader: ClassicReader,
    private val capabilitiesReader: DeviceCapabilitiesReader,
    settingsRepository: SettingsRepository,
) : NfcRepository {

    private val adapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(context)
    private val radio = Mutex()

    private val _status = MutableStateFlow(NfcStatus(availabilityNow(), listening = false))
    override val status: StateFlow<NfcStatus> = _status.asStateFlow()

    private val _events = MutableSharedFlow<TagEvent>(extraBufferCapacity = 16)
    override val events: SharedFlow<TagEvent> = _events.asSharedFlow()

    private val _lastSnapshot = MutableStateFlow<TagSnapshot?>(null)
    override val lastSnapshot: StateFlow<TagSnapshot?> = _lastSnapshot.asStateFlow()

    private val _pending = MutableStateFlow<PendingOperation?>(null)
    override val pendingOperation: StateFlow<PendingOperation?> = _pending.asStateFlow()

    private val _liveTag = MutableStateFlow(false)
    override val liveTagAvailable: StateFlow<Boolean> = _liveTag.asStateFlow()

    override val capabilities: DeviceCapabilities get() = capabilitiesReader.read()

    /** The last tag, kept so the owner can send APDUs to it; guarded by [radio]. */
    private var tag: Tag? = null
    private var isoDep: IsoDep? = null
    private var expiry: Job? = null

    /** The last tag read and when, so a card resting on the phone is not read in a loop; under [radio]. */
    private var lastTagId: ByteArray? = null
    private var lastSeenAt = 0L
    private var activity = WeakReference<Activity>(null)

    @Volatile
    private var settings = AppSettings()

    init {
        // Re-arm reader mode when the sound setting changes while the app is in front.
        scope.launch {
            settingsRepository.settings.collect { settings = it }
        }
        scope.launch {
            settingsRepository.settings.map { it.systemSounds }.distinctUntilChanged().collect {
                withContext(Dispatchers.Main) { activity.get()?.let(::enableReaderMode) }
            }
        }
        if (adapter != null) {
            // The NFC service runs under its own uid, so a not-exported receiver would never hear
            // from it. The broadcast is protected (only the system may send it) and its content is
            // not trusted anyway: the adapter itself is asked for its state.
            ContextCompat.registerReceiver(
                context,
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) = onAdapterStateChanged(intent)
                },
                IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED),
                ContextCompat.RECEIVER_EXPORTED,
            )
        }
    }

    /** Starts reader mode for [activity]; call from `onResume`. */
    fun attach(activity: Activity) {
        this.activity = WeakReference(activity)
        refreshStatus()
        enableReaderMode(activity)
    }

    /** Stops reader mode; call from `onPause`. */
    fun detach(activity: Activity) {
        if (this.activity.get() === activity) this.activity = WeakReference(null)
        runCatching { adapter?.disableReaderMode(activity) }
        _status.value = _status.value.copy(listening = false)
        // Forget the last read so the same card resting across a return to the app reads afresh.
        lastTagId = null
    }

    private fun enableReaderMode(activity: Activity) {
        val adapter = adapter ?: return
        if (!adapter.isEnabled) {
            _status.value = NfcStatus(availabilityNow(), listening = false)
            return
        }
        var flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_NFC_BARCODE
        if (!settings.systemSounds) flags = flags or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
        try {
            adapter.enableReaderMode(activity, ::onTagDiscovered, flags, null)
            _status.value = NfcStatus(NfcAvailability.Enabled, listening = true)
        } catch (_: IllegalStateException) {
            // The activity was no longer resumed; the next onResume starts it again.
            _status.value = NfcStatus(availabilityNow(), listening = false)
        } catch (_: UnsupportedOperationException) {
            _status.value = NfcStatus(NfcAvailability.Unsupported, listening = false)
        }
    }

    private fun onAdapterStateChanged(intent: Intent) {
        val state = intent.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, -1)
        if (state == NfcAdapter.STATE_TURNING_ON || state == NfcAdapter.STATE_TURNING_OFF) {
            _status.value = NfcStatus(NfcAvailability.Changing, listening = false)
            return
        }
        val current = availabilityNow()
        val resumed = activity.get()
        if (current == NfcAvailability.Enabled && resumed != null) {
            enableReaderMode(resumed)
        } else {
            _status.value = NfcStatus(current, listening = false)
        }
    }

    private fun availabilityNow(): NfcAvailability {
        val adapter = adapter ?: return NfcAvailability.Unsupported
        return try {
            if (adapter.isEnabled) NfcAvailability.Enabled else NfcAvailability.Disabled
        } catch (_: RuntimeException) {
            NfcAvailability.Unsupported
        }
    }

    override fun refreshStatus() {
        val availability = availabilityNow()
        _status.value = NfcStatus(availability, listening = availability == NfcAvailability.Enabled && _status.value.listening)
    }

    /** Called by the NFC service on one of its binder threads; the work moves to [io] at once. */
    private fun onTagDiscovered(discovered: Tag) {
        scope.launch(io) {
            radio.withLock {
                closeIsoDep()
                tag = discovered
                _liveTag.value = true
                val pending = _pending.value

                // Reader mode re-reports a tag left on the phone again and again. With no operation
                // waiting, treat the same tag seen again within the cooldown as the same contact:
                // do not read or announce it anew, so a resting card is read once, not in a loop.
                // Each sighting refreshes the timer, so holding the card keeps it quiet; a real
                // gap (the card lifted and brought back) reads it again.
                if (pending == null) {
                    val now = SystemClock.elapsedRealtime()
                    val repeat = lastTagId?.contentEquals(discovered.id) == true && now - lastSeenAt < RESCAN_COOLDOWN_MS
                    lastTagId = discovered.id
                    lastSeenAt = now
                    if (repeat) return@withLock
                }

                val techs = discovered.techList.mapNotNull(TagTechnology::fromAndroidClassName)
                _events.emit(TagEvent.Detected(techs))

                if (pending != null) {
                    _pending.value = null
                    expiry?.cancel()
                    // A write changes the tag, so the next sighting should read it afresh.
                    lastTagId = null
                    _events.emit(TagEvent.OperationFinished(runOperation(discovered, pending)))
                } else {
                    _events.emit(readTag(discovered))
                }
            }
        }
    }

    private fun readTag(discovered: Tag): TagEvent = try {
        val snapshot = reader.read(discovered, settings.readMemory, capabilitiesReader.read().mifareClassic)
        _lastSnapshot.value = snapshot
        TagEvent.Read(snapshot)
    } catch (_: TagLostException) {
        _liveTag.value = false
        TagEvent.ReadFailed(ReadFailure.TagLost)
    } catch (e: RuntimeException) {
        TagEvent.ReadFailed(ReadFailure.IoError, e.javaClass.simpleName)
    }

    private fun runOperation(discovered: Tag, pending: PendingOperation): OperationOutcome {
        if (clock.now() > pending.expiresAt) return OperationOutcome.Failure(pending.operation, OperationFailure.Expired)
        val outcome = try {
            writer.perform(discovered, pending.operation)
        } catch (e: RuntimeException) {
            OperationOutcome.Failure(pending.operation, OperationFailure.IoError, detail = e.javaClass.simpleName)
        }
        if (outcome is OperationOutcome.Failure && outcome.reason == OperationFailure.TagLost) _liveTag.value = false
        // After a verified write the tag is still in the field: read it again so the screens and
        // the history show what is now on it, not what was there before.
        if (outcome is OperationOutcome.Success && outcome.verification == Verification.Verified) {
            val snapshot = runCatching {
                reader.read(discovered, settings.readMemory, capabilitiesReader.read().mifareClassic)
            }.getOrNull()
            if (snapshot != null) {
                _lastSnapshot.value = snapshot
                return outcome.copy(snapshot = snapshot)
            }
        }
        return outcome
    }

    override fun arm(operation: TagOperation, timeoutMillis: Long) {
        val now = clock.now()
        val pending = PendingOperation(operation, now, now + timeoutMillis)
        _pending.value = pending
        expiry?.cancel()
        expiry = scope.launch {
            delay(timeoutMillis)
            if (_pending.compareAndSet(pending, null)) {
                _events.emit(TagEvent.OperationFinished(OperationOutcome.Failure(operation, OperationFailure.Expired)))
            }
        }
    }

    override fun disarm() {
        expiry?.cancel()
        _pending.value = null
    }

    override suspend fun transceive(command: ByteArray): ApduResult = withContext(io) {
        radio.withLock {
            val current = tag ?: return@withLock ApduResult.Failed(ApduFailure.NoTag)
            val iso = isoDep ?: IsoDep.get(current)?.also { isoDep = it }
                ?: return@withLock ApduResult.Failed(ApduFailure.NotIsoDep)
            try {
                // maxTransceiveLength reaches the tag service, which throws for a tag gone stale;
                // it stays inside the guard so a lost tag is reported, never a crash.
                if (command.size > iso.maxTransceiveLength) return@withLock ApduResult.Failed(ApduFailure.TooLong)
                if (!iso.isConnected) iso.connect()
                val started = System.nanoTime()
                val response = iso.transceive(command)
                val duration = (System.nanoTime() - started) / 1_000_000
                if (response.size < 2) return@withLock ApduResult.Failed(ApduFailure.IoError, "short response")
                val sw1 = response[response.size - 2].u()
                val sw2 = response[response.size - 1].u()
                ApduResult.Exchanged(
                    ApduExchange(
                        commandHex = command.toHex(),
                        responseDataHex = response.copyOfRange(0, response.size - 2).toHex(),
                        sw1 = sw1,
                        sw2 = sw2,
                        statusMeaning = StatusWords.describe(sw1, sw2),
                        durationMs = duration,
                        at = clock.now(),
                    ),
                )
            } catch (_: TagLostException) {
                forgetTag()
                ApduResult.Failed(ApduFailure.TagLost)
            } catch (e: IOException) {
                ApduResult.Failed(ApduFailure.IoError, e.message)
            } catch (e: RuntimeException) {
                // SecurityException: the tag object is out of date (another tag was seen since).
                forgetTag()
                ApduResult.Failed(ApduFailure.TagLost, e.javaClass.simpleName)
            }
        }
    }

    override suspend fun readClassicWithPublicKeys(): ClassicReadResult = withContext(io) {
        radio.withLock {
            val current = tag ?: return@withLock ClassicReadResult.Failed(ApduFailure.NoTag)
            if (!capabilitiesReader.read().mifareClassic) return@withLock ClassicReadResult.Failed(ApduFailure.Unsupported)
            closeIsoDep()
            val result = classicReader.read(current)
            when (result) {
                is ClassicReadResult.Read -> _lastSnapshot.value = _lastSnapshot.value?.copy(memory = result.dump)
                is ClassicReadResult.Failed -> if (result.reason == ApduFailure.TagLost) forgetTag()
            }
            result
        }
    }

    override suspend fun unlock(auth: TagAuth): UnlockResult = withContext(io) {
        radio.withLock {
            val current = tag ?: return@withLock UnlockResult.NoTag
            val snapshot = _lastSnapshot.value ?: return@withLock UnlockResult.NoTag
            val techs = current.techList.mapNotNull(TagTechnology::fromAndroidClassName)
            closeIsoDep()
            when {
                TagTechnology.MifareUltralight in techs -> {
                    val password = auth.password ?: return@withLock UnlockResult.NothingToUnlock
                    unlockType2(current, password, snapshot)
                }
                TagTechnology.MifareClassic in techs -> {
                    if (!capabilitiesReader.read().mifareClassic) return@withLock UnlockResult.Unsupported
                    if (auth.classicKeys.isEmpty()) return@withLock UnlockResult.NothingToUnlock
                    unlockClassic(current, auth, snapshot)
                }
                else -> UnlockResult.Unsupported
            }
        }
    }

    private fun unlockType2(current: Tag, password: ByteArray, snapshot: TagSnapshot): UnlockResult =
        when (val result = reader.unlockType2(current, password, snapshot.memory)) {
            is Type2UnlockResult.Read -> {
                val merged = snapshot.copy(memory = result.dump)
                _lastSnapshot.value = merged
                UnlockResult.Unlocked(merged, result.newlyReadable)
            }
            Type2UnlockResult.WrongPassword -> UnlockResult.WrongSecret
            Type2UnlockResult.NotSupported -> UnlockResult.Unsupported
            Type2UnlockResult.TagLost -> {
                forgetTag()
                UnlockResult.Failed(ApduFailure.TagLost)
            }
            is Type2UnlockResult.Failed -> UnlockResult.Failed(ApduFailure.IoError)
        }

    private fun unlockClassic(current: Tag, auth: TagAuth, snapshot: TagSnapshot): UnlockResult =
        when (val result = classicReader.read(current, auth.classicKeys)) {
            is ClassicReadResult.Read -> {
                val newlyReadable = newlyReadable(snapshot.memory?.units, result.dump.units)
                val merged = snapshot.copy(memory = result.dump)
                _lastSnapshot.value = merged
                UnlockResult.Unlocked(merged, newlyReadable)
            }
            is ClassicReadResult.Failed -> {
                if (result.reason == ApduFailure.TagLost) forgetTag()
                UnlockResult.Failed(result.reason)
            }
        }

    /** How many units hold data now that did not before, so the result reports only real progress. */
    private fun newlyReadable(before: List<MemoryUnit>?, after: List<MemoryUnit>): Int {
        val readableBefore = before.orEmpty().filter { it.hex != null }.map { it.index }.toSet()
        return after.count { it.hex != null && it.index !in readableBefore }
    }

    override fun clearSession() {
        _lastSnapshot.value = null
        scope.launch(io) { radio.withLock { forgetTag() } }
    }

    private fun forgetTag() {
        closeIsoDep()
        tag = null
        _liveTag.value = false
    }

    private fun closeIsoDep() {
        val iso = isoDep ?: return
        isoDep = null
        try {
            iso.close()
        } catch (_: IOException) {
        } catch (_: RuntimeException) {
        }
    }

    private companion object {
        /**
         * A tag seen again within this window counts as still resting on the phone, not a new read.
         * The re-detection loop fires several times a second, well inside this; a deliberate lift and
         * re-tap leaves the card away for longer, so it reads again.
         */
        const val RESCAN_COOLDOWN_MS = 900L
    }
}
