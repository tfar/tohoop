package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.model.Attachment
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.Effort
import io.github.tfar.tohoop.core.model.GrocerySection
import io.github.tfar.tohoop.core.model.HeatMapDay
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.MoveTarget
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.QuickAddResult
import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.model.Rotation
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TagId
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TimeEntry
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

public data class ListHeader(
    val id: ListId,
    val name: String,
    val emoji: String?,
    val color: ColorToken?,
    val kind: ListKind,
)

public data class TagChip(
    val id: TagId,
    val name: String,
    val kind: TagKind,
)

public data class TaskRow(
    val id: TaskId,
    val title: String,
    val quantity: String?,
    val done: Boolean,
    val tags: List<TagChip>,
    /** Name of the sub-list the task is in, shown in the flat view. Null for the open list. */
    val listName: String?,
    /** Schedule of a repeating task (ADR-0011). Null for a one-time task. */
    val schedule: ScheduleInfo? = null,
    /** When and by whom a done task was checked off (ADR-0020). */
    val doneStamp: StampUi? = null,
    /** The parent task of a sub-task (ADR-0022). Null at top level. */
    val parentId: TaskId? = null,
    /** Set when the row shows outside its parent, for example with a tag filter: "Sub-task of …". */
    val parentTitle: String? = null,
    /** Done and all sub-tasks, for a task with sub-tasks. */
    val subTasks: SubTaskProgress? = null,
    /** The sub-tasks are hidden on this device. */
    val collapsed: Boolean = false,
    /** The task above, if this task can become its sub-task ("Make sub-task", ADR-0022). */
    val nestTarget: TaskId? = null,
    /** Number of attached files (ADR-0029). */
    val attachmentCount: Int = 0,
    /** On-time completions in a row of a repeating task; the row shows it from 3 (ADR-0038). */
    val streak: Int = 0,
    /** Days until an open one-time task is due: 0 today, negative when overdue (ADR-0041). */
    val dueInDays: Int? = null,
    /** How due a repeating chore is, 0 (just done) to 1 (due or overdue), for the bar (ADR-0046). */
    val dueFill: Float? = null,
    /** Whose turn the chore is (ADR-0048). */
    val turn: PersonLabel? = null,
    val effort: Effort? = null,
    /** The price of the row in hundredths (ADR-0052). */
    val price: Long? = null,
    /** The first photo of the task, once its thumbnail is loaded (ADR-0052). */
    val photo: Thumbnail? = null,
    /** An open task outside shopping lists: the row has Start (ADR-0053). */
    val timeable: Boolean = false,
    /** My timer runs on this task. */
    val timing: Boolean = false,
) {
    /** Shown indented under its parent. */
    val indented: Boolean get() = parentId != null && parentTitle == null
}

public data class SubTaskProgress(
    val done: Int,
    val total: Int,
)

/**
 * Due state of a repeating task, in calendar days of the device time zone. The UI shows
 * relative text, so no date needs locale formatting.
 */
public data class ScheduleInfo(
    /** Days until due: 0 today, negative when overdue. */
    val dueInDays: Int,
    /** Days since the last completion, or null if never done. */
    val lastDoneDaysAgo: Int?,
    val lastDoneBy: PersonLabel?,
)

public data class SubListRow(
    val id: ListId,
    val name: String,
    val emoji: String?,
    val color: ColorToken?,
    val openTasks: Int,
)

/** Title of a task section. */
public sealed interface SectionTitle {
    /** Manual or alphabetical order: one section without a title. */
    public data object None : SectionTitle

    /** Grouped by tag, for example the shop where to buy the items. */
    public data class Tag(
        val name: String,
    ) : SectionTitle

    public data object NoTag : SectionTitle

    /** Sorted by store section (ADR-0045); items without a section go under "Other". */
    public data class Grocery(
        val section: GrocerySection,
    ) : SectionTitle

    public data object Done : SectionTitle
}

public data class TaskSection(
    val title: SectionTitle,
    val tasks: List<TaskRow>,
)

public data class TagChoice(
    val tag: TagChip,
    val selected: Boolean,
)

/** How a task repeats, as edited in the task editor. */
public enum class RepeatKind {
    NONE,

    /** Every N days after the last completion (ADR-0011 rule 1, default). */
    AFTER_DONE,

    /** Every N days on a fixed schedule. */
    EVERY_N_DAYS,
    WEEKDAYS,
}

public data class RecurrenceDraft(
    val kind: RepeatKind = RepeatKind.NONE,
    /** The interval as typed, in [unit]. Validated on save. */
    val count: String = "7",
    val weekdays: Set<DayOfWeek> = emptySet(),
    /** Days, weeks or calendar months (ADR-0042). */
    val unit: IntervalUnit = IntervalUnit.DAYS,
    /** The week rhythm of "On weekdays" as typed: every N-th week (ADR-0042). */
    val weeks: String = "1",
    /** The start date of a fixed schedule or a week rhythm; null: today, or the stored one. */
    val anchor: LocalDate? = null,
) {
    /** True if [count] is a valid interval in [unit]. */
    public val countValid: Boolean get() = count.trim().toIntOrNull()?.let { it in 1..unit.max } == true

    /** True if [weeks] is 1 to 52. */
    public val weeksValid: Boolean get() = weeks.trim().toIntOrNull()?.let { it in 1..MAX_WEEKS } == true

    /** A fixed schedule or a week rhythm has a start date to show (ADR-0042 rule 4). */
    public val hasStart: Boolean
        get() =
            kind == RepeatKind.EVERY_N_DAYS ||
                (kind == RepeatKind.WEEKDAYS && (weeks.trim().toIntOrNull() ?: 1) > 1)

    internal companion object {
        const val MAX_WEEKS = 52
    }
}

/** The unit of a repeat interval (ADR-0042). [max] is about ten years. */
public enum class IntervalUnit(
    public val max: Int,
) {
    DAYS(MAX_DAYS),
    WEEKS(MAX_DAYS / DAYS_PER_WEEK),
    MONTHS(MAX_MONTHS),
}

private const val MAX_DAYS = 3650
private const val DAYS_PER_WEEK = 7
private const val MAX_MONTHS = 120

/** One entry of a task's completion history. */
public data class HistoryEntry(
    val id: CompletionId,
    val by: PersonLabel,
    val daysAgo: Int,
    /** True for the newest completion if the current user made it: it can be undone. */
    val canUndo: Boolean,
)

/** The open task editor. */
public data class TaskEditor(
    val id: TaskId,
    val draft: TaskDraft,
    val tags: List<TagChoice>,
    val newTagName: String = "",
    val newTagKind: TagKind = TagKind.SHOP,
    val recurrence: RecurrenceDraft = RecurrenceDraft(),
    val history: List<HistoryEntry> = emptyList(),
    /** Created, changed and done times (ADR-0020). */
    val details: TaskDetails? = null,
    /** Change history, newest first (ADR-0020). */
    val changes: List<ChangeUi> = emptyList(),
    /** Null for a sub-task: it cannot have its own (ADR-0022). */
    val subTasks: List<SubTaskLine>? = emptyList(),
    val newSubTaskTitle: String = "",
    /** Title of the parent task of a sub-task. Sub-tasks cannot repeat. */
    val parentTitle: String? = null,
    /** Attached files with their thumbnails once loaded (ADR-0029). */
    val attachments: List<AttachmentUi> = emptyList(),
    val attachmentNotice: AttachmentNotice? = null,
    /** Statistics of a repeating task (ADR-0038 rule 1); null for a one-time task. */
    val stats: TaskStatsUi? = null,
    /** A repeating task: "Skip this time" and "Postpone" are possible (ADR-0040). */
    val canPostpone: Boolean = false,
    /** A one-time task can have a due date (ADR-0041); [due] is the date, if any. */
    val canSetDue: Boolean = false,
    val due: LocalDate? = null,
    /** The household features of the task (ADR-0044 to ADR-0052). */
    val household: HouseholdUi = HouseholdUi(),
)

/** Statistics of one repeating task, with people named (ADR-0038 rule 1, issue #51). */
public data class TaskStatsUi(
    val total: Int,
    val currentStreak: Int,
    val bestStreak: Int,
    /** Due in the last 13 weeks and done on time, of [recentDue]. */
    val recentOnTime: Int,
    val recentDue: Int,
    val averageDays: Double?,
    val plannedDays: Double,
    /** Who did it how often, most first; no ranking words in the UI. */
    val people: List<PersonCount>,
    val heatMap: List<HeatMapDay>,
)

/** A person and how often they did a task. */
public data class PersonCount(
    val person: PersonLabel,
    val count: Int,
)

/** An attachment in the task editor. */
public data class AttachmentUi(
    val attachment: Attachment,
    val thumbnail: Thumbnail? = null,
)

/** JPEG bytes of a thumbnail. Compared by identity: a new download is a new thumbnail. */
public class Thumbnail(
    public val bytes: ByteArray,
)

/** A message in the attachment section of the editor. */
public enum class AttachmentNotice {
    ADDING,
    TOO_LARGE,
    UNREADABLE,
    NOT_YET_AVAILABLE,
    OFFLINE,
    NO_APP,
}

/** A file to open with the system viewer. [id] makes the same file twice two requests. */
public data class OpenFileRequest(
    val id: Int,
    val path: String,
    val mimeType: String,
)

/** A sub-task in the task editor. */
public data class SubTaskLine(
    val id: TaskId,
    val title: String,
    val done: Boolean,
)

/** The open "Move to…" sheet of a task (ADR-0022). */
public data class TaskMove(
    val task: TaskId,
    val title: String,
    val targets: List<MoveTarget>,
    val recent: List<ListId>,
)

/** Sort modes the list menu offers. */
public val OFFERED_SORT_MODES: List<SortMode> =
    listOf(SortMode.MOST_OVERDUE, SortMode.MANUAL, SortMode.ALPHABETICAL, SortMode.TAG)

/** Immutable UI state of one list (AGENTS.md §4.2). */
public data class ListDetailUiState(
    val header: ListHeader? = null,
    /** Today on this device: the first day "Pick a date" offers (ADR-0040). */
    val today: LocalDate? = null,
    /** True when the list was deleted, for example on another device. The screen should close. */
    val missing: Boolean = false,
    val subLists: List<SubListRow> = emptyList(),
    val sections: List<TaskSection> = emptyList(),
    val flat: Boolean = false,
    /** The shared default of the flat view; [flat] may differ by a local override. */
    val sharedFlat: Boolean = false,
    val sortMode: SortMode = SortMode.MANUAL,
    /** The orders this list offers: shopping lists add "By section" (ADR-0045). */
    val sortModes: List<SortMode> = OFFERED_SORT_MODES,
    /** Shared: the order runs the other way inside each section (ADR-0039). */
    val sortReversed: Boolean = false,
    val filterTags: List<TagChip> = emptyList(),
    val tagFilter: TagId? = null,
    val doneCount: Int = 0,
    /** Shared list setting: done tasks are hidden (ADR-0021). */
    val hideDone: Boolean = false,
    /** Tasks hidden by [hideDone]: done items and repeating tasks that are not due yet. */
    val hiddenCount: Int = 0,
    val newTaskTitle: String = "",
    /** Earlier titles that match [newTaskTitle], from lists of the same kind. */
    val suggestions: List<String> = emptyList(),
    /** What quick add recognized in [newTaskTitle]; null when nothing (ADR-0030). */
    val quickAdd: QuickAddResult? = null,
    val editor: TaskEditor? = null,
    val notifications: NotificationDialog? = null,
    val move: TaskMove? = null,
    /** The newest milestone burst. The screen plays each [CelebrationUi.id] once (ADR-0023). */
    val celebration: CelebrationUi? = null,
    /** A file the screen should open with the platform viewer (ADR-0029). */
    val openFile: OpenFileRequest? = null,
    /** A shopping list: the total of its open items with a price, in hundredths (ADR-0052). */
    val openTotal: Long? = null,
) {
    /** Drag and "Move up/down" work only where the manual order is shown as it is stored. */
    val canReorder: Boolean get() = sortMode == SortMode.MANUAL && !sortReversed && !flat && tagFilter == null
}

/** Reminder, section, effort, price and rotation in the task editor (ADR-0044 to ADR-0052). */
public data class HouseholdUi(
    /** My own reminder of the task; nobody else sees it (ADR-0044). */
    val reminder: Reminder? = null,
    /** A shopping item: its section can be set (ADR-0045). */
    val section: GrocerySection? = null,
    val shopping: Boolean = false,
    val effort: Effort? = null,
    val price: Long? = null,
    /** A repeating task can have a rotation; [people] are the members to choose from (ADR-0048). */
    val rotation: Rotation? = null,
    val people: List<PersonLabel> = emptyList(),
    /** Timed stretches of the task, newest first; each can be fixed or deleted (ADR-0053 rule 2). */
    val timeLog: List<TimeEntryUi> = emptyList(),
)

/** A timed stretch with the person who timed it (ADR-0053). */
public data class TimeEntryUi(
    val entry: TimeEntry,
    val person: PersonLabel,
)

/** The open notification dialog of this list (ADR-0013). */
public data class NotificationDialog(
    /** Shared setting for everyone. */
    val listNotify: Boolean,
    /** My override: null follows the shared setting. */
    val myOverride: Boolean?,
    /** My daily summary time, for all lists. */
    val summaryTime: LocalTime,
)

/** The header's undo and redo buttons (ADR-0036). */
public data class UndoUiState(
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
)
