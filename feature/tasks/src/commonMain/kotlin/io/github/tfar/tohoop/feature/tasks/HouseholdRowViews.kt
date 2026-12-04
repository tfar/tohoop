package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.ui.formatPrice
import io.github.tfar.tohoop.core.ui.label
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.open_total
import io.github.tfar.tohoop.core.ui.resources.turn_of
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource

/**
 * The "how due" bar of a repeating chore (ADR-0046): it fills until the chore is due. The text
 * lines say the same, so screen readers skip the bar (AGENTS.md §8.2).
 */
@Composable
internal fun DueBar(
    fill: Float,
    dueInDays: Int,
) {
    val color =
        when {
            dueInDays < 0 -> MaterialTheme.colorScheme.error
            dueInDays == 0 -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.primary
        }
    LinearProgressIndicator(
        progress = { fill },
        color = color,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        strokeCap = StrokeCap.Round,
        drawStopIndicator = {},
        modifier =
            Modifier
                .fillMaxWidth(BAR_WIDTH)
                .height(4.dp)
                .padding(top = 2.dp)
                .clearAndSetSemantics { },
    )
}

/** The due bar of a chore and the household line below the row's schedule. */
@Composable
internal fun ChoreExtras(row: TaskRow) {
    val fill = row.dueFill
    val schedule = row.schedule
    if (fill != null && schedule != null) DueBar(fill, schedule.dueInDays)
    HouseholdLine(row)
}

/** Whose turn it is, the effort and the price, as one small line of text (ADR-0048, 0051, 0052). */
@Composable
private fun HouseholdLine(row: TaskRow) {
    val parts =
        listOfNotNull(
            row.turn?.let { stringResource(Res.string.turn_of, it.text) },
            row.effort?.let { stringResource(it.label()) },
            row.price?.formatPrice(),
        )
    if (parts.isEmpty()) return
    Text(
        parts.joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The first photo of the task, small and decorative: the title names the item (ADR-0052). */
@Composable
internal fun RowPhoto(row: TaskRow) {
    val photo = row.photo ?: return
    val bitmap = remember(photo) { runCatching { photo.bytes.decodeToImageBitmap() }.getOrNull() } ?: return
    Row(horizontalArrangement = Arrangement.End) {
        Image(
            bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.padding(start = 8.dp).size(PHOTO).clip(RoundedCornerShape(6.dp)),
        )
    }
}

/** "Open: 12,40 €" above a shopping list (ADR-0052). */
@Composable
internal fun OpenTotal(
    total: Long,
    modifier: Modifier = Modifier,
) {
    Text(
        stringResource(Res.string.open_total, total.formatPrice()),
        style = MaterialTheme.typography.titleSmall,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

private const val BAR_WIDTH = 0.6f
private val PHOTO = 40.dp
