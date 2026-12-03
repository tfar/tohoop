package io.github.tfar.tohoop.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.ui.Avatar
import io.github.tfar.tohoop.core.ui.ListBadge
import io.github.tfar.tohoop.core.ui.ListColor
import io.github.tfar.tohoop.core.ui.PersonName
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.shade
import io.github.tfar.tohoop.feature.stats.resources.Res
import io.github.tfar.tohoop.feature.stats.resources.bar_description
import io.github.tfar.tohoop.feature.stats.resources.person_unknown
import io.github.tfar.tohoop.feature.stats.resources.task_last_done
import io.github.tfar.tohoop.feature.stats.resources.task_people
import io.github.tfar.tohoop.feature.stats.resources.times_one
import io.github.tfar.tohoop.feature.stats.resources.times_other
import org.jetbrains.compose.resources.stringResource

/**
 * A horizontal bar with name and count. The count is text, so the bar color never carries
 * meaning alone (AGENTS.md §8.2). Screen readers hear "Anna: 5 times".
 */
@Composable
internal fun BarRow(
    bar: Bar,
    max: Int,
    isPerson: Boolean,
) {
    val unknown = stringResource(Res.string.person_unknown)
    val name = bar.person?.let { if (bar.name == null && it.emoji == null) unknown else it.text } ?: bar.name.orEmpty()
    val times = countText(bar.count, Res.string.times_one, Res.string.times_other)
    val description = stringResource(Res.string.bar_description, name, times)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val person = bar.person
        if (person != null) Avatar(person) else ListBadge(name, bar.emoji, bar.color, size = 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // A person with an avatar emoji shows the nickname only on hover.
                val shown = if (isPerson && person?.emoji != null) "" else name
                Text(shown, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(times, style = MaterialTheme.typography.bodyMedium)
            }
            val fraction = if (max > 0) bar.count.toFloat() / max else 0f
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(MIN_BAR, 1f))
                    .height(8.dp)
                    .background(
                        ListColor.of(bar.color)?.shade() ?: MaterialTheme.colorScheme.primary,
                        RoundedCornerShape(4.dp),
                    ),
            )
        }
    }
}

@Composable
internal fun TaskCountRow(
    row: TaskRow,
    onOpen: () -> Unit,
) {
    val times = countText(row.count, Res.string.times_one, Res.string.times_other)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.bodyLarge)
            val details =
                listOfNotNull(
                    row.listName.takeIf { it.isNotEmpty() },
                    row.lastDone?.let { stringResource(Res.string.task_last_done, it.formatMedium()) },
                )
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (row.people.isNotEmpty()) PeopleLine(row.people)
        }
        Text(times, style = MaterialTheme.typography.titleSmall)
    }
}

// Even a count of 1 next to a large maximum gets a visible bar.
private const val MIN_BAR = 0.02f

/** Who did the task: avatars, with one text for screen readers ("By Anna, 🌻"). */
@Composable
private fun PeopleLine(people: List<PersonLabel>) {
    val description = stringResource(Res.string.task_people, people.joinToString(", ") { it.text })
    Row(
        Modifier.padding(top = 4.dp).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        people.forEach { PersonName(it, size = 24.dp) }
    }
}
