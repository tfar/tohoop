package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.PastTitle
import io.github.tfar.tohoop.core.model.Stamp
import io.github.tfar.tohoop.core.model.TaskChange
import io.github.tfar.tohoop.core.model.TaskChangeKind
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TaskTimes
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

/** Times of [tasks] from the clocks of their fields (ADR-0020). */
internal fun CrdtState.taskTimes(tasks: Collection<TaskId>): Map<TaskId, TaskTimes> =
    tasks
        .mapNotNull { id ->
            val record = entity(EntityRef(EntityType.TASK, id.value)) ?: return@mapNotNull null
            val changed = record.fields.values.maxOfOrNull { it.hlc } ?: record.firstSeen
            val done =
                record.fields[Fields.DONE]
                    ?.takeIf { (it.value as? JsonPrimitive)?.content == "true" }
                    ?.hlc
            id to TaskTimes(record.firstSeen.stamp(), changed.stamp(), done?.stamp())
        }.toMap()

/** Change history of [tasks], newest first (ADR-0020). */
internal fun CrdtState.taskHistory(tasks: Collection<TaskId>): Map<TaskId, List<TaskChange>> {
    val all = history.all()
    return tasks
        .associateWith { id ->
            val created = entity(EntityRef(EntityType.TASK, id.value))?.firstSeen
            all[id.value].orEmpty().map { it.toChange(isCreation = it.hlc == created) }
        }.filterValues { it.isNotEmpty() }
}

private fun ChangeRecord.toChange(isCreation: Boolean): TaskChange {
    val kinds =
        if (isCreation) {
            listOf(TaskChangeKind.CREATED)
        } else {
            changes
                .map { (name, value) ->
                    kindOf(name, value)
                }.distinct()
        }
    val title = (changes[Fields.TITLE] as? JsonPrimitive)?.takeIf { it.isString }?.content
    return TaskChange(Instant.fromEpochMilliseconds(hlc.wallMillis), author, kinds, title, hlc.node)
}

private fun kindOf(
    field: String,
    value: JsonElement,
): TaskChangeKind =
    when (field) {
        Fields.TITLE -> {
            TaskChangeKind.TITLE
        }

        Fields.NOTES -> {
            TaskChangeKind.NOTES
        }

        Fields.QUANTITY -> {
            TaskChangeKind.QUANTITY
        }

        Fields.DONE -> {
            if ((value as? JsonPrimitive)?.content == "true") TaskChangeKind.DONE else TaskChangeKind.REOPENED
        }

        Fields.RECURRENCE -> {
            TaskChangeKind.REPEAT
        }

        // A new parent task (ADR-0022) is a move, too.
        Fields.LIST_ID, Fields.PARENT_ID -> {
            TaskChangeKind.MOVED
        }

        Fields.SORT_KEY -> {
            TaskChangeKind.ORDER
        }

        Fields.DELETED -> {
            TaskChangeKind.DELETED
        }

        TaskHistory.TAG_ADDED -> {
            TaskChangeKind.TAG_ADDED
        }

        TaskHistory.TAG_REMOVED -> {
            TaskChangeKind.TAG_REMOVED
        }

        else -> {
            TaskChangeKind.OTHER
        }
    }

private fun Hlc.stamp(): Stamp = Stamp(Instant.fromEpochMilliseconds(wallMillis), node)

/** Titles of all tasks, also done and deleted ones (until their tombstones expire), for suggestions. */
internal fun CrdtState.pastTitles(): List<PastTitle> =
    entities(EntityType.TASK)
        .values
        .mapNotNull { record ->
            val title = (record.fields[Fields.TITLE]?.value as? JsonPrimitive)?.takeIf { it.isString }?.content
            val list = (record.fields[Fields.LIST_ID]?.value as? JsonPrimitive)?.takeIf { it.isString }?.content
            val lastUsed = record.fields.values.maxOfOrNull { it.hlc } ?: record.firstSeen
            if (title == null ||
                list == null
            ) {
                null
            } else {
                PastTitle(title, ListId(list), Instant.fromEpochMilliseconds(lastUsed.wallMillis))
            }
        }.sortedWith(compareBy({ it.listId.value }, { it.title }, { it.lastUsed })) // same order on every device
