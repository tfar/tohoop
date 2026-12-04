package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.data.ListTarget
import io.github.tfar.tohoop.core.ui.ListBadge
import io.github.tfar.tohoop.core.ui.LocalSpeechInput
import io.github.tfar.tohoop.core.ui.SpeechButton
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.core.ui.resources.action_cancel
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.action_add
import io.github.tfar.tohoop.feature.tasks.resources.quick_add_items_one
import io.github.tfar.tohoop.feature.tasks.resources.quick_add_items_other
import io.github.tfar.tohoop.feature.tasks.resources.quick_add_list
import io.github.tfar.tohoop.feature.tasks.resources.quick_add_list_in_folder
import io.github.tfar.tohoop.feature.tasks.resources.quick_add_no_lists
import io.github.tfar.tohoop.feature.tasks.resources.quick_add_text
import io.github.tfar.tohoop.feature.tasks.resources.quick_add_title
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/**
 * Adds text as items (ADR-0030): from another app's share, the quick add widget or the
 * desktop tray. One item per line, in the quick add syntax. [onClose] runs after adding or on cancel.
 */
@Composable
public fun QuickAddScreen(
    viewModel: QuickAddViewModel,
    onClose: () -> Unit,
    /** "Add by voice" (ADR-0049): speech input starts at once. */
    startVoice: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.added) { if (state.added != null) onClose() }
    val speak = LocalSpeechInput.current?.rememberStart(viewModel::onSpoken)
    LaunchedEffect(Unit) { if (startVoice) speak?.invoke() }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(16.dp),
        ) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(Res.string.quick_add_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                QuickAddText(state, viewModel)
                when {
                    state.loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    state.targets.isEmpty() -> Text(stringResource(Res.string.quick_add_no_lists))
                    else -> TargetList(state, viewModel::onSelect)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onClose) { Text(stringResource(UiRes.string.action_cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = viewModel::onAdd, enabled = state.items.isNotEmpty() && state.selected != null) {
                    Text(stringResource(Res.string.action_add))
                }
            }
        }
    }
}

@Composable
private fun QuickAddText(
    state: QuickAddUiState,
    viewModel: QuickAddViewModel,
) {
    OutlinedTextField(
        value = state.text,
        onValueChange = viewModel::onTextChange,
        label = { Text(stringResource(Res.string.quick_add_text)) },
        supportingText = {
            Text(countText(state.items.size, Res.string.quick_add_items_one, Res.string.quick_add_items_other))
        },
        trailingIcon = { SpeechButton(viewModel::onSpoken) },
        minLines = 3,
        maxLines = 8,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TargetList(
    state: QuickAddUiState,
    onSelect: (ListTarget) -> Unit,
) {
    Text(stringResource(Res.string.quick_add_list), style = MaterialTheme.typography.titleSmall)
    Column(Modifier.selectableGroup()) {
        state.targets.forEach { target ->
            val selected = target == state.selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .selectable(selected, role = Role.RadioButton) { onSelect(target) }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = selected, onClick = null)
                ListBadge(target.name, target.emoji, target.color, size = 32.dp)
                Text(
                    if (state.manyFolders) {
                        stringResource(Res.string.quick_add_list_in_folder, target.name, target.folderName)
                    } else {
                        target.name
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}
