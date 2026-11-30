package io.github.tfar.tohoop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A request from outside the screens, for example the desktop menu bar (ADR-0025). */
public enum class AppRequest {
    LISTS,
    PEOPLE,
    STATISTICS,
    SETTINGS,
    ABOUT,

    /** Shows the lists and opens the "New list" dialog. */
    NEW_LIST,
}

/**
 * Passes [AppRequest]s to the screens. It keeps the newest request until a screen handles
 * it, so a request also works when the screen that handles it appears later.
 */
public class AppRequests {
    private val pending = MutableStateFlow<Pending?>(null)
    private var counter = 0L

    internal val requests: StateFlow<Pending?> = pending.asStateFlow()

    public fun send(request: AppRequest) {
        pending.update { Pending(++counter, request) }
    }

    /** Marks [handled] as done, unless a newer request came in the meantime. */
    internal fun done(handled: Pending) {
        pending.update { current -> current.takeUnless { it == handled } }
    }

    /** A request with its number: the same request twice is two requests. */
    internal data class Pending(
        val id: Long,
        val request: AppRequest,
    )
}
