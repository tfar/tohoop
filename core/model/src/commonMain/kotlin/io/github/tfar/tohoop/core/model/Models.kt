package io.github.tfar.tohoop.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.time.Instant

public enum class ListKind { PLAIN, SHOPPING, HOUSEHOLD }

/** Shared default order of a list (ADR-0011). */
public enum class SortMode {
    MANUAL,
    MOST_OVERDUE,
    ALPHABETICAL,
    TAG,

    /** Shopping lists: by grocery section in walking order (ADR-0045). */
    SECTION,
}

public enum class TagKind { GENERAL, SHOP }

public data class User(
    val id: UserId,
    val nickname: String,
    val avatarEmoji: String?,
    val color: ColorToken?,
)

public data class Device(
    val id: DeviceId,
    val userId: UserId?,
    val name: String,
    val platform: String?,
    /** How far the device's clock is ahead of the server in minutes; 0 when right (ADR-0027). */
    val clockOffsetMinutes: Int = 0,
)

/**
 * A list. [parentId] is null for a top-level list. [showFlat] is the shared default;
 * each device can override it locally.
 */
public data class TaskList(
    val id: ListId,
    val name: String,
    val emoji: String?,
    val color: ColorToken?,
    val parentId: ListId?,
    val sortKey: String,
    val defaultSort: SortMode,
    val showFlat: Boolean,
    val kind: ListKind,
    /** Shared default: include this list's due tasks in the daily summary (ADR-0013). */
    val notify: Boolean = false,
    /** Shared: hide done tasks; repeating tasks return when due (ADR-0021). */
    val hideDone: Boolean = false,
    /** Shared: [defaultSort] runs the other way inside each section (ADR-0039). */
    val sortReversed: Boolean = false,
    /** Shared: the household's chores are paused (ADR-0047). */
    val pause: Pause? = null,
    /** Shared: high scores of tracked time between people are on (ADR-0053 rule 4). */
    val compareTime: Boolean = false,
)

/** A pause of repeating chores from [from] up to the day before [until] (ADR-0047). */
public data class Pause(
    val from: LocalDate,
    val until: LocalDate,
) {
    /** True if [date] lies in the pause. */
    public operator fun contains(date: LocalDate): Boolean = date >= from && date < until
}

/** How much work a task is (ADR-0051). No value means normal. */
public enum class Effort { QUICK, BIG }

/** The order of the list overview, a setting of this device (ADR-0039). */
public enum class OverviewSort { MANUAL, NAME, MOST_OPEN, MOST_OVERDUE }

/**
 * A task or a shopping item. [done] applies to tasks without [recurrence] only.
 * Repeating tasks derive their state from [Completion]s. [parentId] is the parent task of
 * a sub-task (ADR-0022), or null at top level.
 */
public data class Task(
    val id: TaskId,
    val listId: ListId,
    val title: String,
    val notes: String,
    val quantity: String?,
    val sortKey: String,
    val recurrence: Recurrence?,
    val done: Boolean,
    val tags: Set<TagId>,
    val createdAt: Instant,
    val parentId: TaskId? = null,
    /** Files attached to the task, oldest first (ADR-0029). */
    val attachments: List<Attachment> = emptyList(),
    /**
     * Skipped and postponed occurrences of a repeating task, by the date ADR-0011 gives the
     * occurrence (ADR-0040). They stay after the occurrence, for the streaks of ADR-0038.
     */
    val postponed: Map<LocalDate, Postponement> = emptyMap(),
    /** The due date of a one-time task (ADR-0041); repeating tasks ignore it. */
    val due: LocalDate? = null,
    /** The store section of a shopping item (ADR-0045). */
    val section: GrocerySection? = null,
    val effort: Effort? = null,
    /** The price of the row in hundredths, for example 129 for 1.29 (ADR-0052). */
    val price: Long? = null,
    /** Whose turn a repeating chore is (ADR-0048). */
    val rotation: Rotation? = null,
    /** The pause of the task's list, copied here for the scheduler (ADR-0047). Not a task field. */
    val pause: Pause? = null,
    /** Timed stretches of work on the task, oldest first (ADR-0053). */
    val timeLog: List<TimeEntry> = emptyList(),
)

/** What happens to one occurrence of a repeating task instead of its due date (ADR-0040). */
public sealed interface Postponement {
    /** The occurrence is not done; the chore continues with the next one. */
    public data object Skip : Postponement

    /** The occurrence is due on [date] instead. */
    public data class To(
        val date: LocalDate,
    ) : Postponement
}

public data class Tag(
    val id: TagId,
    val name: String,
    val emoji: String?,
    val color: ColorToken?,
    val kind: TagKind,
)

/** An immutable fact: [userId] marked [taskId] as done at [at]. */
public data class Completion(
    val id: CompletionId,
    val taskId: TaskId,
    val userId: UserId,
    val deviceId: DeviceId,
    val at: Instant,
)

/**
 * Personal notification settings of a user, synced to all of the user's devices (ADR-0013).
 *
 * @property summaryTime when the daily summary appears, in the device's local time.
 * @property listOverrides per list: true or false overrides the list's shared setting.
 * @property summaryDismissedOn the last local date on which the user dismissed the summary.
 */
public data class NotificationSettings(
    val summaryTime: LocalTime = DEFAULT_SUMMARY_TIME,
    val listOverrides: Map<ListId, Boolean> = emptyMap(),
    val summaryDismissedOn: LocalDate? = null,
    /** "You're behind this week" in the summary, when the household compares time (ADR-0053 rule 5). */
    val behindReminder: Boolean = true,
) {
    public companion object {
        public val DEFAULT_SUMMARY_TIME: LocalTime = LocalTime(18, 0)
    }
}
