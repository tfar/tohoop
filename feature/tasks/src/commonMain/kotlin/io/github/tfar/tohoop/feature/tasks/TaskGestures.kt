package io.github.tfar.tohoop.feature.tasks

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.ui.LocalMotion
import io.github.tfar.tohoop.core.ui.resources.ic_check
import io.github.tfar.tohoop.core.ui.resources.ic_delete
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.swipe_delete
import io.github.tfar.tohoop.feature.tasks.resources.swipe_done
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/**
 * Swipe right to mark done (a repeating task records a completion), swipe left to delete.
 * Both can be undone (ADR-0019). Screen readers get the same actions as custom actions.
 */
@Composable
internal fun SwipeableTask(
    row: TaskRow,
    events: ListDetailViewModel.TaskEvents,
    /** More screen reader actions of the row, for example "Move up" (ADR-0022). */
    actions: List<CustomAccessibilityAction>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // A new swipe state when the done state or schedule changes: the row may move to another
    // section, and a reset that the move interrupts would leave the row swiped away.
    val state = key(row.done, row.schedule) { rememberSwipeToDismissBoxState() }
    val current by rememberUpdatedState(row)
    // Act once per swipe, when the row settles on a side; then a done swipe snaps back.
    LaunchedEffect(state) {
        // A row that comes back (for example after undo of a delete) restores its saved swipe
        // state. That is no new swipe: snap back without acting, or undo would delete it again.
        if (state.currentValue != SwipeToDismissBoxValue.Settled) state.snapTo(SwipeToDismissBoxValue.Settled)
        snapshotFlow { state.currentValue }.drop(1).collect { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    events.onToggleDone(current)
                    state.reset()
                }

                SwipeToDismissBoxValue.EndToStart -> {
                    events.onDelete(current.id)
                }

                SwipeToDismissBoxValue.Settled -> {}
            }
        }
    }
    val doneLabel = stringResource(Res.string.swipe_done)
    val deleteLabel = stringResource(Res.string.swipe_delete)
    SwipeToDismissBox(
        state = state,
        modifier =
            modifier.semantics {
                customActions =
                    listOf(
                        CustomAccessibilityAction(deleteLabel) {
                            events.onDelete(row.id)
                            true
                        },
                    ) + actions
            },
        backgroundContent = {
            // "Armed": the swipe has passed the point where it acts on release.
            val armed = state.targetValue != SwipeToDismissBoxValue.Settled
            SwipeBackground(state.dismissDirection, armed, doneLabel, deleteLabel)
        },
    ) { content() }
}

@Composable
private fun SwipeBackground(
    direction: SwipeToDismissBoxValue,
    armed: Boolean,
    doneLabel: String,
    deleteLabel: String,
) {
    // The icon grows when the swipe will act (ADR-0023), so the user knows before letting go.
    val scale by animateFloatAsState(if (armed) ARMED_SCALE else 1f, LocalMotion.current.fastSpatial(), label = "armed")
    val isDelete = direction == SwipeToDismissBoxValue.EndToStart
    if (direction == SwipeToDismissBoxValue.Settled) return
    Row(
        Modifier
            .fillMaxSize()
            .background(
                if (isDelete) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
            ).padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (isDelete) Alignment.End else Alignment.Start),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Icon and text: the color is not the only sign (AGENTS.md §8.2).
        Icon(
            painterResource(if (isDelete) UiRes.drawable.ic_delete else UiRes.drawable.ic_check),
            contentDescription = null,
            modifier =
                Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        )
        Text(if (isDelete) deleteLabel else doneLabel, style = MaterialTheme.typography.labelLarge)
    }
}

/** Long press and drag to reorder the manual order. Holds the dragged task and its offset. */
@Stable
internal class ReorderState {
    var dragged: TaskId? by mutableStateOf(null)
        private set
    var offset: Float by mutableFloatStateOf(0f)
        private set

    fun start(id: TaskId) {
        dragged = id
        offset = 0f
    }

    fun drag(delta: Float) {
        offset += delta
    }

    /**
     * Ends the drag. Returns the neighbors of the drop place in [order], or null if the task did
     * not move. [listState] gives the item positions; item keys are "task-<id>".
     */
    fun drop(
        listState: LazyListState,
        order: List<TaskId>,
    ): Pair<TaskId?, TaskId?>? {
        val id = dragged ?: return null
        val items = listState.layoutInfo.visibleItemsInfo.associateBy { it.key }
        val from = items[KEY + id.value]
        val center = from?.let { it.offset + offset + it.size / 2 }
        val target =
            center?.let { c ->
                order.indexOfFirst { other ->
                    val info = items[KEY + other.value]
                    info != null && c < info.offset + info.size
                }
            }
        dragged = null
        offset = 0f
        return target?.let { neighbors(id, order, if (it < 0) order.lastIndex else it) }
    }

    fun cancel() {
        dragged = null
        offset = 0f
    }

    private fun neighbors(
        id: TaskId,
        order: List<TaskId>,
        target: Int,
    ): Pair<TaskId?, TaskId?>? {
        val others = order - id
        val index = target.coerceIn(0, others.size)
        return (others.getOrNull(index - 1) to others.getOrNull(index)).takeIf { order.indexOf(id) != target }
    }

    companion object {
        const val KEY = "task-"
    }
}

/** Makes a task row draggable after a long press, while [enabled] (manual order only). */
internal fun Modifier.reorderable(
    id: TaskId,
    enabled: Boolean,
    state: ReorderState,
    /** 0 at rest, 1 while dragged: the row rises with a shadow and grows a little (ADR-0023). */
    lift: Float,
    onDrop: () -> Unit,
): Modifier =
    if (!enabled) {
        this
    } else {
        this
            .zIndex(if (state.dragged == id || lift > 0f) 1f else 0f)
            .graphicsLayer {
                translationY = if (state.dragged == id) state.offset else 0f
                val grow = 1f + LIFT_SCALE * lift
                scaleX = grow
                scaleY = grow
                shadowElevation = LIFT_ELEVATION.toPx() * lift
            }.pointerInput(id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { state.start(id) },
                    onDrag = { change, amount ->
                        change.consume()
                        state.drag(amount.y)
                    },
                    onDragEnd = onDrop,
                    onDragCancel = state::cancel,
                )
            }
    }

private const val ARMED_SCALE = 1.3f
private const val LIFT_SCALE = 0.03f
private val LIFT_ELEVATION = 8.dp
