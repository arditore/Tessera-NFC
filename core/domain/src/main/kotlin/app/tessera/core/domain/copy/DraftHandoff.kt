package app.tessera.core.domain.copy

import app.tessera.core.model.NdefDraft
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Carries a message from the screen that read it to the writer, in memory only. "Copy to another
 * tag" puts the draft here; the writer takes it (once) when it opens.
 */
@Singleton
class DraftHandoff @Inject constructor() {
    private val pending = AtomicReference<Offer?>(null)

    /** [source] says where the message came from, for the writer to show ("from NTAG215"). */
    data class Offer(val draft: NdefDraft, val source: String?)

    fun offer(draft: NdefDraft, source: String?) {
        pending.set(Offer(draft, source))
    }

    fun take(): Offer? = pending.getAndSet(null)
}
