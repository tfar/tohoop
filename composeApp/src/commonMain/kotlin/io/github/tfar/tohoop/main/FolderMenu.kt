package io.github.tfar.tohoop.main

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.data.FolderInfo
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.folder_add
import io.github.tfar.tohoop.resources.folder_name
import io.github.tfar.tohoop.resources.folder_remove
import io.github.tfar.tohoop.resources.folder_remove_text
import io.github.tfar.tohoop.resources.folder_rename
import io.github.tfar.tohoop.resources.folder_rename_failed
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_cancel as uiCancel
import io.github.tfar.tohoop.core.ui.resources.action_save as uiSave

private sealed interface FolderDialog {
    data class Rename(
        val folder: FolderInfo,
    ) : FolderDialog

    data class Remove(
        val folder: FolderInfo,
    ) : FolderDialog
}

/**
 * The shared folders of this install (ADR-0017): switch, add, rename (ADR-0018) and remove
 * from this device. The lists header title opens it.
 */
@Composable
internal fun FolderMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
) {
    val sessions = koinInject<SessionManager>()
    val folders by sessions.folderList.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<FolderDialog?>(null) }
    val active = folders.firstOrNull { it.active }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        folders.forEach { folder ->
            DropdownMenuItem(
                text = { Text(folder.name) },
                leadingIcon = { RadioButton(selected = folder.active, onClick = null) },
                onClick = {
                    onDismiss()
                    scope.launch { sessions.folders.switchTo(folder.localId) }
                },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.folder_add)) },
            onClick = {
                onDismiss()
                scope.launch { sessions.folders.startAdding() }
            },
        )
        if (active != null) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.folder_rename)) },
                onClick = {
                    onDismiss()
                    dialog = FolderDialog.Rename(active)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.folder_remove)) },
                onClick = {
                    onDismiss()
                    dialog = FolderDialog.Remove(active)
                },
            )
        }
    }
    when (val d = dialog) {
        is FolderDialog.Rename -> {
            RenameDialog(d.folder, sessions) { dialog = null }
        }

        is FolderDialog.Remove -> {
            RemoveDialog(d.folder, onRemove = { scope.launch { sessions.folders.remove(d.folder.localId) } }) {
                dialog =
                    null
            }
        }

        null -> {}
    }
}

/** Renames the shared folder for everyone in it (ADR-0018). */
@Composable
private fun RenameDialog(
    folder: FolderInfo,
    sessions: SessionManager,
    onClose: () -> Unit,
) {
    var name by remember { mutableStateOf(folder.name) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AppAlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.folder_rename)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    failed = false
                },
                label = { Text(stringResource(Res.string.folder_name)) },
                supportingText = if (failed) ({ Text(stringResource(Res.string.folder_rename_failed)) }) else null,
                isError = failed,
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    scope.launch { if (sessions.folders.renameFolder(name)) onClose() else failed = true }
                },
            ) { Text(stringResource(UiRes.string.uiSave)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(UiRes.string.uiCancel)) } },
    )
}

/** Removes the folder from this device only. The data stays on the server. */
@Composable
private fun RemoveDialog(
    folder: FolderInfo,
    onRemove: () -> Unit,
    onClose: () -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.folder_remove)) },
        text = { Text(stringResource(Res.string.folder_remove_text, folder.name)) },
        confirmButton = {
            TextButton(onClick = {
                onRemove()
                onClose()
            }) { Text(stringResource(Res.string.folder_remove)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(UiRes.string.uiCancel)) } },
    )
}
