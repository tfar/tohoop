package io.github.tfar.tohoop.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.data.SyncCoordinator
import io.github.tfar.tohoop.core.data.UpdateChecker
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.RedoAction
import io.github.tfar.tohoop.core.ui.UndoAction
import io.github.tfar.tohoop.core.ui.resources.ic_bar_chart
import io.github.tfar.tohoop.core.ui.resources.ic_group
import io.github.tfar.tohoop.core.ui.resources.ic_schedule
import io.github.tfar.tohoop.core.ui.resources.ic_settings
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.all_tasks_action
import io.github.tfar.tohoop.resources.people_action
import io.github.tfar.tohoop.resources.settings_action
import io.github.tfar.tohoop.resources.settings_action_update
import io.github.tfar.tohoop.resources.stats_action
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/** Header actions of the lists screen: undo and redo (ADR-0036) and the app-level screens. */
@Composable
internal fun AppActions(
    coordinator: SyncCoordinator,
    onOpen: (Route) -> Unit,
) {
    val undoable by coordinator.undoable.collectAsStateWithLifecycle()
    val redoable by coordinator.redoable.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    UndoAction(undoable != null) { scope.launch { coordinator.undo() } }
    RedoAction(redoable) { scope.launch { coordinator.redo() } }
    IconAction(UiRes.drawable.ic_schedule, stringResource(Res.string.all_tasks_action), { onOpen(Route.AllTasks) })
    IconAction(UiRes.drawable.ic_bar_chart, stringResource(Res.string.stats_action), { onOpen(Route.Stats) })
    IconAction(UiRes.drawable.ic_group, stringResource(Res.string.people_action), { onOpen(Route.People) })
    SettingsAction { onOpen(Route.Settings) }
}

/** Settings, with a dot when an update is ready (ADR-0014). The label says it too, not only the dot. */
@Composable
private fun SettingsAction(onClick: () -> Unit) {
    val update by koinInject<UpdateChecker>().available.collectAsStateWithLifecycle()
    val label = stringResource(if (update != null) Res.string.settings_action_update else Res.string.settings_action)
    Box {
        IconAction(UiRes.drawable.ic_settings, label, onClick)
        if (update != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}
