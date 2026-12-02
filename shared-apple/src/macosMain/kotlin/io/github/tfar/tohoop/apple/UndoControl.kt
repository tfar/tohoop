package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.UndoInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What undo and redo can do in the shown folder (ADR-0036). [latest] names the change for the undo banner. */
public data class UndoState(
    val latest: UndoInfo?,
    val canRedo: Boolean,
)

/**
 * Undo and redo of the shown folder, and the writing of pending deletes (ADR-0036 rule 3),
 * for the Edit menu and the undo banner of the SwiftUI app.
 */
public class UndoControl internal constructor(
    private val sessions: SessionManager,
    private val background: CoroutineScope,
    private val main: CoroutineDispatcher,
) {
    private val current = MutableStateFlow(UndoState(null, false))

    public val state: FlowWatcher<UndoState> = FlowWatcher(current.asStateFlow(), main)

    init {
        background.launch {
            sessions.state.followLatest(current, UndoState(null, false)) { state ->
                (state as? SessionState.Connected)?.coordinator?.let { combine(it.undoable, it.redoable, ::UndoState) }
            }
        }
    }

    public fun undo() {
        background.launch { connected()?.coordinator?.undo() }
    }

    public fun redo() {
        background.launch { connected()?.coordinator?.redo() }
    }

    /**
     * Writes the pending deletes of all folders: when the undo banner closes, when the app
     * goes to the background, and before it quits. Calls [onDone] on the main thread after.
     */
    public fun commitPendingDeletes(onDone: () -> Unit) {
        background.launch {
            sessions.allSessions().forEach { it.coordinator.commitPendingDeletes() }
            withContext(main) { onDone() }
        }
    }

    private fun connected() = sessions.state.value as? SessionState.Connected
}

/**
 * Copies the flow that [select] picks for the newest value of this flow into [target]. Each new
 * value replaces the flow of the one before; a null flow sets [empty].
 */
internal suspend fun <S, T> Flow<S>.followLatest(
    target: MutableStateFlow<T>,
    empty: T,
    select: (S) -> Flow<T>?,
) {
    coroutineScope {
        var watch: Job? = null
        collect { value ->
            watch?.cancel()
            target.value = empty
            watch = select(value)?.let { flow -> launch { flow.collect { target.value = it } } }
        }
    }
}
