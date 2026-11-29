package io.github.tfar.tohoop.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.CustomAccessibilityAction
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.action_move_down
import io.github.tfar.tohoop.feature.tasks.resources.action_move_to
import io.github.tfar.tohoop.feature.tasks.resources.action_move_up
import io.github.tfar.tohoop.feature.tasks.resources.action_nest
import io.github.tfar.tohoop.feature.tasks.resources.action_unnest
import org.jetbrains.compose.resources.stringResource

/**
 * What a task row can do besides tap, check and swipe (ADR-0022). Screen readers get the
 * actions as custom actions; keyboards as shortcuts. Drag is never the only way (AGENTS.md §7.4).
 * A null action is not possible for this row now.
 */
internal class RowActions(
    val moveUp: (() -> Unit)?,
    val moveDown: (() -> Unit)?,
    val nest: (() -> Unit)?,
    val unnest: (() -> Unit)?,
    val moveTo: () -> Unit,
    /** Titles for the labels: the task above ([nest]) and the parent ([unnest]). */
    val nestTitle: String?,
    val parentTitle: String?,
)

/** The actions of [row] in [section]. [canReorder]: the manual order is shown as stored. */
internal fun rowActions(
    row: TaskRow,
    section: TaskSection,
    canReorder: Boolean,
    viewModel: ListDetailViewModel,
): RowActions {
    val siblings = section.tasks.filter { it.parentId == row.parentId }.map { it.id }
    val index = siblings.indexOf(row.id)
    val reorder = canReorder && section.title != SectionTitle.Done
    return RowActions(
        moveUp = if (reorder && index > 0) ({ viewModel.tree.onMoveUp(row) }) else null,
        moveDown = if (reorder && index in 0 until siblings.lastIndex) ({ viewModel.tree.onMoveDown(row) }) else null,
        nest = row.nestTarget?.let { { viewModel.tree.onNest(row) } },
        unnest = row.parentId?.let { { viewModel.tree.onUnnest(row) } },
        moveTo = { viewModel.move.onOpen(row.id) },
        nestTitle = row.nestTarget?.let { titleOf(it, section) },
        parentTitle = row.parentTitle ?: row.parentId?.let { titleOf(it, section) },
    )
}

private fun titleOf(
    id: TaskId,
    section: TaskSection,
): String =
    section.tasks
        .firstOrNull { it.id == id }
        ?.title
        .orEmpty()

/** The custom accessibility actions, with labels. */
@Composable
internal fun RowActions.accessibilityActions(): List<CustomAccessibilityAction> {
    val labels =
        listOf(
            moveUp to stringResource(Res.string.action_move_up),
            moveDown to stringResource(Res.string.action_move_down),
            nest to stringResource(Res.string.action_nest, nestTitle.orEmpty()),
            unnest to stringResource(Res.string.action_unnest, parentTitle.orEmpty()),
            moveTo to stringResource(Res.string.action_move_to),
        )
    return labels.mapNotNull { (action, label) ->
        action?.let {
            CustomAccessibilityAction(label) {
                it()
                true
            }
        }
    }
}

/**
 * Keyboard shortcuts on a focused row:
 * - Alt+↑ / Alt+↓: move up or down
 * - Alt+→: make sub-task of the task above; Alt+←: move out of the parent
 * - Ctrl+Shift+M (Cmd+Shift+M on macOS): move to another list
 *
 * Tab stays the focus key, so keyboard users never get stuck (WCAG 2.1.2). Arrow keys work on
 * every keyboard layout, unlike brackets.
 */
internal fun Modifier.rowShortcuts(actions: RowActions): Modifier =
    onPreviewKeyEvent { event ->
        val action = if (event.type == KeyEventType.KeyDown) actions.forKey(event) else null
        action?.invoke()
        action != null
    }

private fun RowActions.forKey(event: KeyEvent): (() -> Unit)? {
    val command = event.isCtrlPressed || event.isMetaPressed
    return when {
        command && event.isShiftPressed && event.key == Key.M -> moveTo
        !event.isAltPressed || command -> null
        event.key == Key.DirectionUp -> moveUp
        event.key == Key.DirectionDown -> moveDown
        event.key == Key.DirectionRight -> nest
        event.key == Key.DirectionLeft -> unnest
        else -> null
    }
}
