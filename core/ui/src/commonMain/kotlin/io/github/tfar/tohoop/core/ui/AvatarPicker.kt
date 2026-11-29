package io.github.tfar.tohoop.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.AvatarEmojis
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.avatar_taken
import org.jetbrains.compose.resources.stringResource

/**
 * A grid of [AvatarEmojis]. Emojis in [taken] belong to other people and cannot be chosen:
 * each person in a household has their own avatar.
 */
@Composable
public fun AvatarPicker(
    selected: String?,
    taken: Set<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val columns = (maxWidth / CELL).toInt().coerceAtLeast(1)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AvatarEmojis.all.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { emoji -> EmojiCell(emoji, emoji == selected, emoji in taken) { onSelect(emoji) } }
                }
            }
        }
    }
}

@Composable
private fun EmojiCell(
    emoji: String,
    selected: Boolean,
    taken: Boolean,
    onClick: () -> Unit,
) {
    val description = if (taken) stringResource(Res.string.avatar_taken, emoji) else emoji
    Box(
        Modifier
            .size(48.dp)
            .border(
                if (selected) {
                    BorderStroke(
                        3.dp,
                        MaterialTheme.colorScheme.primary,
                    )
                } else {
                    BorderStroke(0.dp, Color.Transparent)
                },
                CircleShape,
            ).selectable(selected = selected, enabled = !taken, role = Role.RadioButton, onClick = onClick)
            .alpha(if (taken) TAKEN_ALPHA else 1f)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, style = MaterialTheme.typography.headlineSmall)
    }
}

private val CELL = 52.dp
private const val TAKEN_ALPHA = 0.3f
