package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.TaskChangeKind
import io.github.tfar.tohoop.core.ui.Avatar
import io.github.tfar.tohoop.core.ui.PersonName
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.formatShort
import io.github.tfar.tohoop.core.ui.resources.ic_expand_less
import io.github.tfar.tohoop.core.ui.resources.ic_expand_more
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.activity_hide
import io.github.tfar.tohoop.feature.tasks.resources.activity_last_change
import io.github.tfar.tohoop.feature.tasks.resources.activity_show
import io.github.tfar.tohoop.feature.tasks.resources.activity_show_all
import io.github.tfar.tohoop.feature.tasks.resources.activity_title
import io.github.tfar.tohoop.feature.tasks.resources.activity_today
import io.github.tfar.tohoop.feature.tasks.resources.activity_yesterday
import io.github.tfar.tohoop.feature.tasks.resources.change_created
import io.github.tfar.tohoop.feature.tasks.resources.change_deleted
import io.github.tfar.tohoop.feature.tasks.resources.change_done
import io.github.tfar.tohoop.feature.tasks.resources.change_moved
import io.github.tfar.tohoop.feature.tasks.resources.change_notes
import io.github.tfar.tohoop.feature.tasks.resources.change_order
import io.github.tfar.tohoop.feature.tasks.resources.change_other
import io.github.tfar.tohoop.feature.tasks.resources.change_quantity
import io.github.tfar.tohoop.feature.tasks.resources.change_reopened
import io.github.tfar.tohoop.feature.tasks.resources.change_repeat
import io.github.tfar.tohoop.feature.tasks.resources.change_tag_added
import io.github.tfar.tohoop.feature.tasks.resources.change_tag_removed
import io.github.tfar.tohoop.feature.tasks.resources.change_title
import io.github.tfar.tohoop.feature.tasks.resources.changes_title
import io.github.tfar.tohoop.feature.tasks.resources.date_time
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/** "14:20" today, else "Nov 27, 2026, 14:20", in the device locale. */
@Composable
internal fun StampUi.whenText(): String =
    if (isToday) {
        at.time.formatShort()
    } else {
        stringResource(
            Res.string.date_time,
            at.date.formatMedium(),
            at.time.formatShort(),
        )
    }

/** Avatar and time, read as one item by screen readers. */
@Composable
internal fun StampLine(
    stamp: StampUi,
    label: String? = null,
) {
    // A flow row: with a long label or a large font, the time moves to the next line.
    FlowRow(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (label != null) Text(label, style = MaterialTheme.typography.bodySmall)
        stamp.person?.let { PersonName(it, size = 20.dp) }
        Text(
            stamp.whenText(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Statistics, completions, tracked time and changes of the task, collapsed to one line: the last
 * change. Opened, the changes are a timeline grouped by day, newest first (ADR-0020).
 */
@Composable
internal fun ActivityGroup(
    editor: TaskEditor,
    today: LocalDate?,
    viewModel: ListDetailViewModel,
) {
    val any =
        editor.stats != null ||
            editor.history.isNotEmpty() ||
            editor.household.timeLog.isNotEmpty() ||
            editor.changes.isNotEmpty() ||
            editor.details != null
    if (!any) return
    var open by rememberSaveable(editor.id.value) { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ActivityHeader(editor.details, open) { open = !open }
            if (open) {
                editor.stats?.let { TaskStatsSection(it) }
                HistorySection(editor.history, viewModel.editor::onUndo)
                TimeLogPart(editor.id, editor.household.timeLog, viewModel.time)
                ChangeTimeline(timeline(editor), today)
            }
        }
    }
}

/** "Activity" with the last change; the whole row opens and closes the group. */
@Composable
private fun ActivityHeader(
    details: TaskDetails?,
    open: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                onClickLabel = stringResource(if (open) Res.string.activity_hide else Res.string.activity_show),
            ) {
                onToggle()
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(Res.string.activity_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
            details?.changed?.let { stamp ->
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    stamp.person?.let { PersonName(it, size = 20.dp) }
                    Text(
                        stringResource(Res.string.activity_last_change, stamp.whenText()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Icon(
            painterResource(if (open) UiRes.drawable.ic_expand_less else UiRes.drawable.ic_expand_more),
            contentDescription = null,
        )
    }
}

/** One point of the timeline: who did what and when. */
private data class TimelineEntry(
    val stamp: StampUi,
    val kinds: List<TaskChangeKind>,
    val title: String?,
)

/** The changes, newest first; without a change history, created and done from the details. */
private fun timeline(editor: TaskEditor): List<TimelineEntry> =
    editor.changes.map { TimelineEntry(it.stamp, it.kinds, it.title) }.ifEmpty {
        val details = editor.details ?: return emptyList()
        listOfNotNull(
            details.done?.let { TimelineEntry(it, listOf(TaskChangeKind.DONE), null) },
            TimelineEntry(details.created, listOf(TaskChangeKind.CREATED), null),
        )
    }

/** The timeline grouped by day: the newest five, then "Show all". */
@Composable
private fun ChangeTimeline(
    entries: List<TimelineEntry>,
    today: LocalDate?,
) {
    if (entries.isEmpty()) return
    var all by remember { mutableStateOf(false) }
    val shown = if (all) entries else entries.take(SHOWN_CHANGES)
    Column {
        Text(stringResource(Res.string.changes_title), style = MaterialTheme.typography.titleSmall)
        shown.groupBy { it.stamp.at.date }.forEach { (day, items) ->
            Text(
                dayText(day, today),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp).semantics { heading() },
            )
            items.forEachIndexed { index, entry -> TimelineItem(entry, last = index == items.lastIndex) }
        }
        if (!all && entries.size > SHOWN_CHANGES) {
            TextButton(onClick = { all = true }) { Text(stringResource(Res.string.activity_show_all, entries.size)) }
        }
    }
}

@Composable
private fun dayText(
    day: LocalDate,
    today: LocalDate?,
): String =
    when {
        today == null -> day.formatMedium()
        day == today -> stringResource(Res.string.activity_today)
        day == today.minus(DatePeriod(days = 1)) -> stringResource(Res.string.activity_yesterday)
        else -> day.formatMedium()
    }

/**
 * The avatar on a line that joins the entries of a day; the text uses the rest of the width and
 * wraps, with person and time below it. Screen readers hear one item.
 */
@Composable
private fun TimelineItem(
    entry: TimelineEntry,
    last: Boolean,
) {
    val text = entry.kinds.map { kindText(it, entry.title) }.joinToString(" · ")
    val meta =
        listOfNotNull(
            entry.stamp.person?.text,
            entry.stamp.at.time
                .formatShort(),
        ).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clearAndSetSemantics { contentDescription = "$text, $meta" },
    ) {
        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            val person = entry.stamp.person
            if (person != null) {
                Avatar(person, size = AVATAR)
            } else {
                Box(Modifier.size(AVATAR).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape))
            }
            if (!last) {
                Box(
                    Modifier
                        .padding(vertical = 4.dp)
                        .width(2.dp)
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp, bottom = if (last) 0.dp else 16.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun kindText(
    kind: TaskChangeKind,
    title: String?,
): String =
    if (kind == TaskChangeKind.TITLE && title != null) {
        stringResource(Res.string.change_title, title)
    } else {
        stringResource(KIND_TEXT.getValue(kind))
    }

private val KIND_TEXT: Map<TaskChangeKind, StringResource> =
    mapOf(
        TaskChangeKind.CREATED to Res.string.change_created,
        TaskChangeKind.TITLE to Res.string.change_other,
        TaskChangeKind.NOTES to Res.string.change_notes,
        TaskChangeKind.QUANTITY to Res.string.change_quantity,
        TaskChangeKind.DONE to Res.string.change_done,
        TaskChangeKind.REOPENED to Res.string.change_reopened,
        TaskChangeKind.REPEAT to Res.string.change_repeat,
        TaskChangeKind.MOVED to Res.string.change_moved,
        TaskChangeKind.ORDER to Res.string.change_order,
        TaskChangeKind.TAG_ADDED to Res.string.change_tag_added,
        TaskChangeKind.TAG_REMOVED to Res.string.change_tag_removed,
        TaskChangeKind.DELETED to Res.string.change_deleted,
        TaskChangeKind.OTHER to Res.string.change_other,
    )

private const val SHOWN_CHANGES = 5
private val AVATAR = 28.dp
