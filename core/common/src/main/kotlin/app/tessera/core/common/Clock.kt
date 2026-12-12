package app.tessera.core.common

/** The time, injected so retention and expiry rules can be tested without waiting. */
fun interface Clock {
    fun now(): Long

    companion object {
        val System: Clock = Clock { java.lang.System.currentTimeMillis() }
    }
}
