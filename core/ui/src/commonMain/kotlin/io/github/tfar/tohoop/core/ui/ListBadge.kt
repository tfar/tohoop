package io.github.tfar.tohoop.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.ColorToken
import org.jetbrains.compose.resources.stringResource

/** The shade of [color] for the current theme. */
@Composable
public fun ListColor.shade(): Color = if (MaterialTheme.colorScheme.surface.luminance() < DARK_SURFACE) dark else light

/** A round badge with the emoji (or the first letter of [name]) on the list color. */
@Composable
public fun ListBadge(
    name: String,
    emoji: String?,
    color: ColorToken?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val listColor = ListColor.of(color)
    val background = listColor?.shade() ?: MaterialTheme.colorScheme.surfaceVariant
    val label = listColor?.let { stringResource(it.label) }
    Box(
        modifier =
            modifier
                .size(size)
                .background(background, CircleShape)
                .semantics { label?.let { contentDescription = it } },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            emoji ?: name.take(1).uppercase(),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private const val DARK_SURFACE = 0.5f
