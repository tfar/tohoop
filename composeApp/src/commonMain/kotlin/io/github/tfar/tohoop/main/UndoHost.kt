package io.github.tfar.tohoop.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.data.SyncCoordinator
import io.github.tfar.tohoop.core.data.UndoKind
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.undo_action
import io.github.tfar.tohoop.core.ui.resources.undo_deleted
import io.github.tfar.tohoop.core.ui.resources.undo_done
import io.github.tfar.tohoop.core.ui.resources.undo_postponed
import io.github.tfar.tohoop.core.ui.resources.undo_skipped
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration.Companion.seconds

/**
 * Shows "Undo" after a delete or after marking something done (ADR-0019). When the snackbar
 * closes without undo, pending deletes are written. Leaving the app writes them too.
 */
@Composable
internal fun UndoHost(
    coordinator: SyncCoordinator,
    content: @Composable () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    val undoable by coordinator.undoable.collectAsStateWithLifecycle()
    var shown by remember(coordinator) { mutableLongStateOf(undoable?.serial ?: 0L) }
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { scope.launch { coordinator.commitPendingDeletes() } }
    LaunchedEffect(undoable?.serial) {
        val info = undoable
        // An undo shows an older change again; only new changes get a snackbar.
        if (info == null || info.serial <= shown || info.kind == UndoKind.CHANGE) return@LaunchedEffect
        shown = info.serial
        val message =
            getString(
                when (info.kind) {
                    UndoKind.DELETE -> Res.string.undo_deleted
                    UndoKind.SKIP -> Res.string.undo_skipped
                    UndoKind.POSTPONE -> Res.string.undo_postponed
                    else -> Res.string.undo_done
                },
            )
        val timeout =
            launch {
                delay(UNDO_TIME)
                snackbar.currentSnackbarData?.dismiss()
            }
        val result =
            snackbar.showSnackbar(
                message,
                getString(Res.string.undo_action),
                duration = SnackbarDuration.Indefinite,
            )
        timeout.cancel()
        if (result == SnackbarResult.ActionPerformed) coordinator.undo() else coordinator.commitPendingDeletes()
    }
    Box(Modifier.fillMaxSize()) {
        content()
        // Above the add field of the list screen.
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = SNACKBAR_OFFSET))
    }
}

private val UNDO_TIME = 8.seconds
private val SNACKBAR_OFFSET = 88.dp
