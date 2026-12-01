package io.github.tfar.tohoop.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.MoveTarget
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.action_cancel
import io.github.tfar.tohoop.core.ui.resources.ic_check
import io.github.tfar.tohoop.core.ui.resources.move_all
import io.github.tfar.tohoop.core.ui.resources.move_current
import io.github.tfar.tohoop.core.ui.resources.move_no_match
import io.github.tfar.tohoop.core.ui.resources.move_recent
import io.github.tfar.tohoop.core.ui.resources.move_search
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * "Move to…" for lists and tasks (ADR-0022). A bottom sheet on compact widths and a dialog
 * on wide windows (Material 3 guidance). [recent] ids show first; the search filters by name.
 * Every place is a 48 dp row with a label, so it also works with a screen reader or keyboard.
 *
 * ModalBottomSheet is still experimental in Material3 1.9. The maintainer approved the opt-in on
 * 2026-11-29 (AGENTS.md §7.2). It stays inside this function: callers see no experimental API.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun MoveSheet(
    title: String,
    targets: List<MoveTarget>,
    recent: List<ListId>,
    onPick: (ListId?) -> Unit,
    onDismiss: () -> Unit,
) {
    val compact =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.width
                .toDp()
        } < COMPACT_WIDTH
    if (compact) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp).imePadding()) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
                )
                MoveChoices(targets, recent, onPick)
            }
        }
    } else {
        AppAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = { MoveChoices(targets, recent, onPick) },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}

@Composable
private fun MoveChoices(
    targets: List<MoveTarget>,
    recent: List<ListId>,
    onPick: (ListId?) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    Column {
        OutlinedTextField(
            query,
            { query = it },
            label = { Text(stringResource(Res.string.move_search)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val search = query.trim()
            if (search.isNotEmpty()) {
                val matches = targets.filter { it.id != null && it.name.contains(search, ignoreCase = true) }
                matches.forEach { TargetRow(it.copy(depth = 0), onPick) }
                if (matches.isEmpty()) {
                    Text(
                        stringResource(Res.string.move_no_match),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            } else {
                val recentTargets = recent.mapNotNull { id -> targets.firstOrNull { it.id == id && !it.current } }
                if (recentTargets.isNotEmpty()) {
                    GroupTitle(stringResource(Res.string.move_recent))
                    recentTargets.forEach { TargetRow(it.copy(depth = 0), onPick) }
                    GroupTitle(stringResource(Res.string.move_all))
                }
                targets.forEach { TargetRow(it, onPick) }
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun TargetRow(
    target: MoveTarget,
    onPick: (ListId?) -> Unit,
) {
    val currentLabel = stringResource(Res.string.move_current, target.name)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(enabled = !target.current, onClickLabel = target.name) { onPick(target.id) }
                .padding(start = 16.dp * target.depth, top = 8.dp, bottom = 8.dp)
                .then(if (target.current) Modifier.semantics { contentDescription = currentLabel } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (target.id != null) {
            ListBadge(target.name, target.emoji, target.color)
            Spacer(Modifier.width(12.dp))
        }
        Text(
            target.name,
            style = MaterialTheme.typography.bodyLarge,
            color =
                if (target.current) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        // The current place: a check icon and a spoken label, not only a grey color (AGENTS.md §8.2).
        if (target.current) Icon(painterResource(Res.drawable.ic_check), contentDescription = null)
    }
}

/** Material 3 compact window width. */
private val COMPACT_WIDTH = 600.dp
