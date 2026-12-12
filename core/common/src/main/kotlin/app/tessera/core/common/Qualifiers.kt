package app.tessera.core.common

import javax.inject.Qualifier

/**
 * The dispatcher tag I/O runs on. NFC calls block until the tag answers or times out, so they
 * never run on the main thread; injecting the dispatcher lets tests replace it.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

/**
 * A scope that lives as long as the process. A write the owner started finishes even if the
 * screen that started it is closed mid-way: they asked for a write, not for a screen.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
