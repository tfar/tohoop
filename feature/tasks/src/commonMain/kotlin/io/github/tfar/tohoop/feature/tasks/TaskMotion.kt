package io.github.tfar.tohoop.feature.tasks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.LocalMotion
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.core.ui.expandTurn
import io.github.tfar.tohoop.core.ui.resources.ic_expand_less
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.sub_task_progress
import io.github.tfar.tohoop.feature.tasks.resources.sub_task_progress_label_one
import io.github.tfar.tohoop.feature.tasks.resources.sub_task_progress_label_other
import io.github.tfar.tohoop.feature.tasks.resources.sub_tasks_hide
import io.github.tfar.tohoop.feature.tasks.resources.sub_tasks_show
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/** How far a dragged row is lifted: 0 at rest, 1 while dragged. */
@Composable
internal fun liftOf(dragged: Boolean): Float {
    val lift by animateFloatAsState(if (dragged) 1f else 0f, LocalMotion.current.defaultSpatial(), label = "lift")
    return lift
}

/**
 * Progress of the sub-tasks: a small ring that fills and a count that rolls to its new
 * value, and the arrow that shows or hides the sub-tasks on this device (ADR-0022, ADR-0023).
 * Screen readers hear one label, for example "1 of 4 sub-tasks done".
 */
@Composable
internal fun SubTaskToggle(
    row: TaskRow,
    progress: SubTaskProgress,
    onToggle: (TaskId) -> Unit,
) {
    val motion = LocalMotion.current
    val label =
        countText(
            progress.total,
            Res.string.sub_task_progress_label_one,
            Res.string.sub_task_progress_label_other,
            progress.done.toString(),
        )
    val fraction by animateFloatAsState(
        progress.done.toFloat() / progress.total.coerceAtLeast(1),
        motion.slowEffects(),
        label = "subTaskProgress",
    )
    Row(
        Modifier.clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            progress = { fraction },
            modifier = Modifier.size(RING_SIZE),
            strokeWidth = RING_STROKE,
        )
        AnimatedContent(
            targetState = progress,
            transitionSpec = {
                // A larger count rolls up, a smaller one rolls down.
                val up = targetState.done > initialState.done
                val sign = if (up) 1 else -1
                (slideInVertically(motion.defaultSpatial()) { sign * it } + fadeIn(motion.defaultEffects()))
                    .togetherWith(
                        slideOutVertically(motion.defaultSpatial()) { -sign * it } + fadeOut(motion.defaultEffects()),
                    )
            },
            label = "subTaskCount",
        ) { shown ->
            Text(
                stringResource(Res.string.sub_task_progress, shown.done, shown.total),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val turn = expandTurn(expanded = !row.collapsed)
    IconAction(
        UiRes.drawable.ic_expand_less,
        stringResource(if (row.collapsed) Res.string.sub_tasks_show else Res.string.sub_tasks_hide, row.title),
        { onToggle(row.id) },
        Modifier.graphicsLayer { rotationZ = turn },
    )
}

/** The check box of the [anchor] row, if it is on screen. Null: the burst starts at the top center. */
@Composable
internal fun burstOrigin(
    listState: LazyListState,
    anchor: TaskId,
): Offset? {
    val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == ReorderState.KEY + anchor.value }
    val x = with(LocalDensity.current) { CHECK_CENTER.toPx() }
    return item?.let { Offset(x, (it.offset + it.size / 2).toFloat()) }
}

private val RING_SIZE = 18.dp
private val RING_STROKE = 2.5.dp
private val CHECK_CENTER = 24.dp
