package io.github.tfar.tohoop.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.AppRequest
import io.github.tfar.tohoop.AppRequests
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.FolderInfo
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.FolderSwatch
import io.github.tfar.tohoop.feature.lists.FolderSource
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.folder_pick_title
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_cancel as uiCancel

/**
 * The folders of the merged overview (ADR-0032), in folder order with name and look, or null
 * when the overview shows one folder: "All folders" is off, or there is only one folder.
 */
@Composable
internal fun rememberAllFolders(): List<FolderSource>? {
    val sessions = koinInject<SessionManager>()
    val settings = koinInject<DeviceSettings>()
    val folders by sessions.folderList.collectAsStateWithLifecycle()
    val allFolders by settings.allFolders.collectAsStateWithLifecycle(initialValue = false)
    val merged = allFolders && folders.size > 1
    val sources by produceState<List<FolderSource>?>(null, merged, folders) {
        value =
            if (merged) {
                val open = sessions.allSessions().associateBy { it.account.localId }
                folders.mapNotNull { folder ->
                    open[folder.localId]?.let { FolderSource(it, folder.name, folder.look) }
                }
            } else {
                null
            }
    }
    return sources?.takeIf { it.size > 1 }
}

/** "Which shared folder?" for People and Statistics in the merged overview (ADR-0032). */
@Composable
internal fun FolderPickDialog(
    folders: List<FolderInfo>,
    onDismiss: () -> Unit,
    onPick: (FolderInfo) -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.folder_pick_title)) },
        text = {
            Column {
                folders.forEach { folder ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(folder) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FolderSwatch(folder.look, Modifier.size(width = 6.dp, height = 24.dp))
                        Text(folder.name)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiRes.string.uiCancel)) } },
    )
}

/** Header actions. In the merged overview, People and Statistics first ask for the folder (ADR-0032). */
@Composable
internal fun MergedAwareActions(
    session: SessionState.Connected,
    merged: Boolean,
    onOpenRoute: (Route) -> Unit,
) {
    val sessions = koinInject<SessionManager>()
    val requests = koinInject<AppRequests>()
    val folders by sessions.folderList.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf<Route?>(null) }
    AppActions(session.coordinator) { route ->
        if (merged && (route == Route.People || route == Route.Stats)) asking = route else onOpenRoute(route)
    }
    asking?.let { route ->
        FolderPickDialog(folders, onDismiss = { asking = null }) { folder ->
            asking = null
            if (folder.localId == session.account.localId) {
                onOpenRoute(route)
            } else {
                scope.launch {
                    sessions.folders.switchTo(folder.localId)
                    requests.send(if (route == Route.People) AppRequest.PEOPLE else AppRequest.STATISTICS)
                }
            }
        }
    }
}
