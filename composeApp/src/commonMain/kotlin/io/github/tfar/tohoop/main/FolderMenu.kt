package io.github.tfar.tohoop.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.data.FolderInfo
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.folder_add
import io.github.tfar.tohoop.resources.folder_description
import io.github.tfar.tohoop.resources.folder_description_hint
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
    // Folders with the same name get their server and path as a second line (ADR-0031).
    val showLocation = sameNames(folders)
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        folders.forEach { folder ->
            DropdownMenuItem(
                text = { FolderRow(folder, showLocation = folder.localId in showLocation) },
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

/** Local ids of the folders whose name another folder also has (case and spaces ignored). */
internal fun sameNames(folders: List<FolderInfo>): Set<String> =
    folders
        .groupBy { it.name.trim().lowercase() }
        .values
        .filter { it.size > 1 }
        .flatten()
        .map { it.localId }
        .toSet()

/** A folder name, with server and path below it when [showLocation]. */
@Composable
private fun FolderRow(
    folder: FolderInfo,
    showLocation: Boolean,
) {
    Column {
        Text(folder.name)
        if (showLocation) {
            Text(
                folder.location,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Sets the shared name (ADR-0018) and description (ADR-0031) for everyone in the folder. */
@Composable
private fun RenameDialog(
    folder: FolderInfo,
    sessions: SessionManager,
    onClose: () -> Unit,
) {
    var name by remember { mutableStateOf(folder.name) }
    var description by remember { mutableStateOf(folder.description.orEmpty()) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AppAlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.folder_rename)) },
        text = {
            NamingFields(name, description, failed) { newName, newDescription ->
                name = newName.take(MAX_NAME)
                description = newDescription.take(MAX_DESCRIPTION)
                failed = false
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    scope.launch {
                        if (sessions.folders.describeFolder(
                                name,
                                description,
                            )
                        ) {
                            onClose()
                        } else {
                            failed = true
                        }
                    }
                },
            ) { Text(stringResource(UiRes.string.uiSave)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(UiRes.string.uiCancel)) } },
    )
}

/** The name and description fields. [onChange] gets both values after each edit. */
@Composable
private fun NamingFields(
    name: String,
    description: String,
    failed: Boolean,
    onChange: (name: String, description: String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { onChange(it, description) },
            label = { Text(stringResource(Res.string.folder_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = description,
            onValueChange = { onChange(name, it) },
            label = { Text(stringResource(Res.string.folder_description)) },
            placeholder = { Text(stringResource(Res.string.folder_description_hint)) },
            supportingText = {
                Text(
                    if (failed) {
                        stringResource(
                            Res.string.folder_rename_failed,
                        )
                    } else {
                        "${description.length} / $MAX_DESCRIPTION"
                    },
                )
            },
            isError = failed,
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Limits of ADR-0031. */
private const val MAX_NAME = 60
private const val MAX_DESCRIPTION = 200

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
