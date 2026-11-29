package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.TaskChangeKind
import io.github.tfar.tohoop.core.ui.PersonName
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.formatShort
import io.github.tfar.tohoop.feature.tasks.resources.Res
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
import io.github.tfar.tohoop.feature.tasks.resources.detail_changed
import io.github.tfar.tohoop.feature.tasks.resources.detail_created
import io.github.tfar.tohoop.feature.tasks.resources.detail_done
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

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
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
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

/** Created, last changed and done, then the change history, newest first (ADR-0020). */
@Composable
internal fun ActivitySection(
    details: TaskDetails?,
    changes: List<ChangeUi>,
) {
    if (details != null) {
        StampLine(details.created, stringResource(Res.string.detail_created))
        StampLine(details.changed, stringResource(Res.string.detail_changed))
        details.done?.let { StampLine(it, stringResource(Res.string.detail_done)) }
    }
    if (changes.isEmpty()) return
    Text(stringResource(Res.string.changes_title), style = MaterialTheme.typography.titleSmall)
    changes.forEach { change ->
        val texts = change.kinds.map { kindText(it, change.title) }
        StampLine(change.stamp, texts.joinToString(" · "))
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
