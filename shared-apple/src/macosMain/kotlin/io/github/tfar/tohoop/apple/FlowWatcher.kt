package io.github.tfar.tohoop.apple

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Lets Swift observe a [StateFlow] (ADR-0033: hand-written wrappers, no Swift export).
 * [watch] calls back on [dispatcher]; the app gives the main thread.
 */
public class FlowWatcher<T : Any>(
    private val flow: StateFlow<T>,
    private val dispatcher: CoroutineDispatcher,
) {
    /** The current value. */
    public val value: T get() = flow.value

    /**
     * Calls [onEach] with the current value and then with each change, until the result is
     * cancelled. Each call has its own coroutine, so one watcher can serve several views.
     */
    public fun watch(onEach: (T) -> Unit): Cancellable {
        val job = CoroutineScope(dispatcher).launch { flow.collect { onEach(it) } }
        return Cancellable { job.cancel() }
    }
}

/** Stops work that Swift started, for example a [FlowWatcher.watch]. */
public fun interface Cancellable {
    public fun cancel()
}
