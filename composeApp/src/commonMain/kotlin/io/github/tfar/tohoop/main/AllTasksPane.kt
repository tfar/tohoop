package io.github.tfar.tohoop.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.github.tfar.tohoop.AppRequest
import io.github.tfar.tohoop.AppRequests
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.feature.lists.AllTasksScreen
import io.github.tfar.tohoop.feature.lists.AllTasksViewModel
import io.github.tfar.tohoop.feature.lists.FolderSource
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * All open tasks of the folders the overview shows (ADR-0035). A list of another folder opens
 * after the switch to that folder, as in the merged overview (ADR-0032).
 */
@Composable
internal fun AllTasksPane(
    session: SessionState.Connected,
    open: (ListId) -> Unit,
    onBack: (() -> Unit)?,
) {
    val sources = rememberAllFolders() ?: listOf(FolderSource(session))
    val requests = koinInject<AppRequests>()
    val viewModel: AllTasksViewModel =
        koinViewModel(
            key =
                "all-tasks:" +
                    sources.joinToString {
                        "${it.folder}|${it.name}|${it.look}"
                    },
        ) { parametersOf(sources) }
    LaunchedEffect(requests, viewModel) {
        requests.requests.filterNotNull().filter { it.request == AppRequest.PLAN_THE_DAY }.collect { pending ->
            viewModel.onPlanStart()
            requests.done(pending)
        }
    }
    AllTasksScreen(
        viewModel,
        onOpenList = { folder, id ->
            if (folder == session.account.localId) open(id) else requests.openList(folder, id, focusAdd = false)
        },
        onBack = onBack,
    )
}
