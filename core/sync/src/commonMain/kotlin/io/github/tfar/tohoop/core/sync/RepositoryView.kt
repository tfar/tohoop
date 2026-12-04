package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.Completion
import io.github.tfar.tohoop.core.model.Device
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.FoldedCount
import io.github.tfar.tohoop.core.model.LinkOffer
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.NotificationSettings
import io.github.tfar.tohoop.core.model.PastTitle
import io.github.tfar.tohoop.core.model.Postponement
import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.SubTasks
import io.github.tfar.tohoop.core.model.Tag
import io.github.tfar.tohoop.core.model.TagId
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.Task
import io.github.tfar.tohoop.core.model.TaskChange
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TaskList
import io.github.tfar.tohoop.core.model.TaskTimes
import io.github.tfar.tohoop.core.model.User
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

/** The visible repository content: all entities that are not deleted. */
public data class RepositoryView(
    val users: Map<UserId, User>,
    val devices: Map<DeviceId, Device>,
    val lists: Map<ListId, TaskList>,
    val tasks: Map<TaskId, Task>,
    val tags: Map<TagId, Tag>,
    /** Active (not revoked) completions of visible tasks, sorted by time and id. */
    val completions: List<Completion>,
    val favorites: Map<UserId, Set<ListId>>,
    /** Notification settings per user (ADR-0013). Users without settings use the defaults. */
    val notificationSettings: Map<UserId, NotificationSettings>,
    /** Link codes per user (ADR-0015), including expired ones. */
    val linkOffers: Map<UserId, LinkOffer>,
    /** Occurrence credits of completions that compaction folded (ADR-0003 rule 3). */
    val folded: List<FoldedCount>,
    /** Created, changed and done times per task (ADR-0020). */
    val taskTimes: Map<TaskId, TaskTimes> = emptyMap(),
    /** Recent changes per task, newest first (ADR-0020). */
    val taskHistory: Map<TaskId, List<TaskChange>> = emptyMap(),
    /** Titles of all tasks, also done and deleted ones, for input suggestions. */
    val pastTitles: List<PastTitle> = emptyList(),
    /** Personal reminders per user (ADR-0044); each person's devices read only their own. */
    val reminders: Map<UserId, Map<TaskId, Reminder>> = emptyMap(),
)

/**
 * Builds the [RepositoryView] from the merged state.
 *
 * - A list whose parent is missing or deleted becomes a top-level list. Concurrent edits
 *   then never lose a list.
 * - If concurrent moves create a cycle, the `parentId` write with the highest HLC in the
 *   cycle is ignored (ADR-0002). Every device gets the same tree.
 * - A task whose list is missing or deleted is hidden.
 * - A task shows only tags that exist and are not deleted.
 * - Sub-tasks follow the read-time rules of ADR-0022 ([SubTasks.resolve]).
 */
public fun CrdtState.materialize(): RepositoryView {
    val devices =
        live(EntityType.DEVICE)
            .mapNotNull { (id, r) ->
                DeviceId(id).takeIf { it.isValid }?.let { it to r.toDevice(it) }
            }.toMap()
    val lists = resolveTree(live(EntityType.LIST))
    val tags = live(EntityType.TAG).map { (id, r) -> TagId(id) to r.toTag(TagId(id)) }.toMap()
    val tasks =
        live(EntityType.TASK)
            .mapNotNull { (id, r) -> r.toTask(TaskId(id))?.takeIf { it.listId in lists } }
            // The scheduler reads the household pause of the task's list (ADR-0047).
            .map { task -> lists[task.listId]?.pause?.let { task.copy(pause = it) } ?: task }
            // Deleted or unknown tags stay in the set field but are not shown.
            .map { task -> task.copy(tags = task.tags.filterTo(mutableSetOf()) { it in tags }) }
            .associateBy { it.id }
            .let(SubTasks::resolve)
    val completions =
        activeCompletions()
            .filter { it.task in tasks }
            .map { Completion(it.completionId, it.task, it.author, it.hlc.node, it.at) }
            .sortedWith(compareBy<Completion> { it.at }.thenBy { it.id.value })
    val members = UserRecords(live(EntityType.USER), lists.keys)
    return RepositoryView(
        members.users,
        devices,
        lists,
        tasks,
        tags,
        completions,
        members.favorites,
        members.notificationSettings,
        members.linkOffers,
        Folding.toModel(foldedCounts()),
        taskTimes(tasks.keys),
        taskHistory(tasks.keys),
        pastTitles(),
        members.reminders.mapValues { (_, own) -> own.filterKeys { it in tasks } },
    )
}

internal fun CrdtState.live(type: EntityType): Map<String, EntityRecord> = entities(type).filterValues { !it.isDeleted }

internal fun EntityRecord.string(name: String): String? = FieldReader.readString(fields[name]?.value)

internal fun EntityRecord.color(): ColorToken? = string(Fields.COLOR)?.let(::ColorToken)

private fun EntityRecord.toDevice(id: DeviceId) =
    Device(
        id,
        string(Fields.USER_ID)?.let(::UserId),
        string(Fields.NAME).orEmpty(),
        string(Fields.PLATFORM),
        FieldReader.readInt(fields[Fields.CLOCK_OFFSET]?.value) ?: 0,
    )

private fun EntityRecord.toTag(id: TagId) =
    Tag(
        id = id,
        name = string(Fields.NAME).orEmpty(),
        emoji = string(Fields.EMOJI),
        color = color(),
        kind = FieldReader.readTagKind(fields[Fields.KIND]?.value) ?: TagKind.GENERAL,
    )

private fun EntityRecord.toTask(id: TaskId): Task? {
    val listId = string(Fields.LIST_ID)?.let(::ListId) ?: return null
    return Task(
        id = id,
        listId = listId,
        title = string(Fields.TITLE).orEmpty(),
        notes = string(Fields.NOTES).orEmpty(),
        quantity = string(Fields.QUANTITY),
        sortKey = string(Fields.SORT_KEY).orEmpty(),
        recurrence = FieldReader.readRecurrence(fields[Fields.RECURRENCE]?.value),
        done = FieldReader.readBool(fields[Fields.DONE]?.value) ?: false,
        tags =
            sets[Fields.TAGS]
                ?.elements()
                .orEmpty()
                .map(::TagId)
                .toSet(),
        createdAt = Instant.fromEpochMilliseconds(firstSeen.wallMillis),
        parentId = string(Fields.PARENT_ID)?.takeIf { it.isNotEmpty() }?.let(::TaskId),
        attachments =
            sets[Fields.ATTACHMENTS]
                ?.elements()
                .orEmpty()
                .mapNotNull(AttachmentCodec::decode)
                .distinctBy { it.id }
                .sortedBy { it.id.value },
        postponed = postponements(),
        due = string(Fields.DUE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        section = FeatureReader.readSection(fields[Fields.SECTION]?.value),
        effort = FeatureReader.readEffort(fields[Fields.EFFORT]?.value),
        price = FeatureReader.readPrice(fields[Fields.PRICE]?.value),
        timeLog =
            sets[Fields.TIME_LOG]
                ?.elements()
                .orEmpty()
                .mapNotNull(TimeEntryCodec::decode)
                .distinctBy { it.id }
                .sortedBy { it.start },
        rotation =
            FeatureReader.readRotation(
                fields[Fields.ROTATION]?.value,
                fields[Fields.ROTATION_MODE]?.value,
                fields[Fields.ROTATION_START]?.value,
            ),
    )
}

/** The "postpone.<date>" fields of a task (ADR-0040); malformed ones are left out. */
private fun EntityRecord.postponements(): Map<LocalDate, Postponement> =
    fields
        .filterKeys { it.startsWith(Fields.POSTPONE_PREFIX) }
        .mapNotNull { (name, register) ->
            val day = runCatching { LocalDate.parse(name.removePrefix(Fields.POSTPONE_PREFIX)) }.getOrNull()
            val value = FieldReader.readPostponement(register.value)
            if (day != null && value != null) day to value else null
        }.toMap()

private fun resolveTree(records: Map<String, EntityRecord>): Map<ListId, TaskList> {
    // parent[id] = (parent id, clock of the parentId write). Missing or deleted parents mean top level.
    val parents =
        records
            .mapNotNull { (id, r) ->
                val register = r.fields[Fields.PARENT_ID] ?: return@mapNotNull null
                val parent =
                    FieldReader.readString(register.value)?.takeIf { it in records && it != id }
                        ?: return@mapNotNull null
                id to (parent to register.hlc)
            }.toMap()
            .toMutableMap()
    breakCycles(parents)
    return records
        .map { (id, r) ->
            ListId(id) to
                TaskList(
                    id = ListId(id),
                    name = r.string(Fields.NAME).orEmpty(),
                    emoji = r.string(Fields.EMOJI),
                    color = r.color(),
                    parentId = parents[id]?.first?.let(::ListId),
                    sortKey = r.string(Fields.SORT_KEY).orEmpty(),
                    defaultSort = FieldReader.readSortMode(r.fields[Fields.DEFAULT_SORT]?.value) ?: SortMode.MANUAL,
                    showFlat = FieldReader.readBool(r.fields[Fields.SHOW_FLAT]?.value) ?: false,
                    kind = FieldReader.readListKind(r.fields[Fields.KIND]?.value) ?: ListKind.PLAIN,
                    notify = FieldReader.readBool(r.fields[Fields.NOTIFY]?.value) ?: false,
                    hideDone = FieldReader.readBool(r.fields[Fields.HIDE_DONE]?.value) ?: false,
                    sortReversed = FieldReader.readBool(r.fields[Fields.SORT_REVERSED]?.value) ?: false,
                    pause =
                        FeatureReader.readPause(
                            r.fields[Fields.PAUSE_FROM]?.value,
                            r.fields[Fields.PAUSE_UNTIL]?.value,
                        ),
                    compareTime = FieldReader.readBool(r.fields[Fields.COMPARE_TIME]?.value) ?: false,
                )
        }.toMap()
}

/** Removes, in each cycle, the parent link with the highest HLC. Repeats until no cycle is left. */
private fun breakCycles(parents: MutableMap<String, Pair<String, Hlc>>) {
    while (true) {
        val cycle = findCycle(parents) ?: return
        val newest = cycle.maxWith(compareBy { parents.getValue(it).second })
        parents.remove(newest)
    }
}

private fun findCycle(parents: Map<String, Pair<String, Hlc>>): List<String>? {
    val finished = mutableSetOf<String>()
    // Sorted start points keep the result independent of map order.
    for (start in parents.keys.sorted()) {
        val path = mutableListOf<String>()
        val onPath = mutableSetOf<String>()
        var node: String? = start
        while (node != null && node !in finished) {
            if (node in onPath) return path.subList(path.indexOf(node), path.size)
            path += node
            onPath += node
            node = parents[node]?.first
        }
        finished += path
    }
    return null
}
