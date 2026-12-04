package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonElement
import kotlin.time.Instant

/** Entity types in the operation log. [wireName] is the value in the file format. */
public enum class EntityType(
    public val wireName: String,
) {
    USER("user"),
    DEVICE("device"),
    LIST("list"),
    TASK("task"),
    TAG("tag"),
    ;

    public companion object {
        public fun fromWireName(name: String): EntityType? = entries.firstOrNull { it.wireName == name }
    }
}

public data class EntityRef(
    val type: EntityType,
    val id: String,
)

/**
 * One operation in the log (ADR-0002, format version 1). [hlc] is unique: its node is the
 * device that wrote the operation. [author] is the user of that device.
 */
public sealed interface Op {
    public val hlc: Hlc
    public val author: UserId

    /** Sets fields of an entity. Last writer wins per field. Creates the entity if needed. */
    public data class SetFields(
        override val hlc: Hlc,
        override val author: UserId,
        val entity: EntityRef,
        val fields: Map<String, JsonElement>,
    ) : Op {
        init {
            require(fields.isNotEmpty()) { "SetFields needs at least one field" }
            require(Fields.DELETED !in fields) { "Use Op.Delete to delete an entity" }
        }
    }

    /** Marks an entity as deleted (last writer wins on the `deleted` field). */
    public data class Delete(
        override val hlc: Hlc,
        override val author: UserId,
        val entity: EntityRef,
    ) : Op

    /** Adds [element] to a set field. Add wins over a concurrent remove. */
    public data class AddToSet(
        override val hlc: Hlc,
        override val author: UserId,
        val entity: EntityRef,
        val field: String,
        val element: String,
    ) : Op

    /** Removes [element] from a set field. Removes only the adds in [observed]. */
    public data class RemoveFromSet(
        override val hlc: Hlc,
        override val author: UserId,
        val entity: EntityRef,
        val field: String,
        val element: String,
        val observed: Set<Hlc>,
    ) : Op

    /** Records that [author] completed [task] at [at]. The completion id is [hlc]. */
    public data class Complete(
        override val hlc: Hlc,
        override val author: UserId,
        val task: TaskId,
        val at: Instant,
    ) : Op {
        val completionId: CompletionId get() = CompletionId(hlc.encode())
    }

    /** Undoes a completion. Revocation wins, also if it arrives before the completion. */
    public data class Revoke(
        override val hlc: Hlc,
        override val author: UserId,
        val completion: CompletionId,
    ) : Op
}

/** Field names of the format. Keep them stable: they are part of the file format. */
public object Fields {
    public const val DELETED: String = "deleted"
    public const val NAME: String = "name"
    public const val NICKNAME: String = "nickname"
    public const val EMOJI: String = "emoji"
    public const val AVATAR_EMOJI: String = "avatarEmoji"
    public const val COLOR: String = "colorToken"

    /** List: parent list. Task: parent task (ADR-0022, added in format 1.x). */
    public const val PARENT_ID: String = "parentId"
    public const val SORT_KEY: String = "sortKey"
    public const val DEFAULT_SORT: String = "defaultSort"
    public const val SHOW_FLAT: String = "showFlat"

    /** List: hide done tasks (ADR-0021). Added in format 1.x; older apps ignore it. */
    public const val HIDE_DONE: String = "hideDone"

    /** List: the shared sort order runs the other way (ADR-0039). Added in format 1.x. */
    public const val SORT_REVERSED: String = "sortReversed"
    public const val KIND: String = "kind"
    public const val LIST_ID: String = "listId"
    public const val TITLE: String = "title"
    public const val NOTES: String = "notes"
    public const val QUANTITY: String = "quantity"
    public const val RECURRENCE: String = "recurrence"
    public const val DONE: String = "done"
    public const val USER_ID: String = "userId"
    public const val PLATFORM: String = "platform"

    /** Set field of a task: tag ids. */
    public const val TAGS: String = "tags"

    /** Set field of a task: attachments as small JSON objects (ADR-0029, added in format 1.x). */
    public const val ATTACHMENTS: String = "attachments"

    /**
     * Task: "postpone.<date>" = "skip" or an ISO date, for the occurrence ADR-0011 dates
     * <date> (ADR-0040, added in format 1.x). Older apps ignore it.
     */
    public fun postpone(occurrence: LocalDate): String = POSTPONE_PREFIX + occurrence

    public const val POSTPONE_PREFIX: String = "postpone."

    /** Task: set of timed stretches, small JSON objects (ADR-0053, format 1.x). */
    public const val TIME_LOG: String = "timeLog"

    /** List: the household compares tracked time between people (ADR-0053, format 1.x). */
    public const val COMPARE_TIME: String = "compareTime"

    /** User: "off" turns the "behind" reminder off (ADR-0053, format 1.x). */
    public const val BEHIND_REMINDER: String = "behindReminder"

    /** Task: store section of a shopping item (ADR-0045, format 1.x). */
    public const val SECTION: String = "section"

    /** Task: "quick" or "big" (ADR-0051, format 1.x). */
    public const val EFFORT: String = "effort"

    /** Task: price of the row as decimal text with a dot, "1.29" (ADR-0052, format 1.x). */
    public const val PRICE: String = "price"

    /** Task: rotation people (JSON array of user ids), mode and first week (ADR-0048, format 1.x). */
    public const val ROTATION: String = "rotation"
    public const val ROTATION_MODE: String = "rotationMode"
    public const val ROTATION_START: String = "rotationStart"

    /** List: household pause of chores, ISO dates (ADR-0047, format 1.x). */
    public const val PAUSE_FROM: String = "pauseFrom"
    public const val PAUSE_UNTIL: String = "pauseUntil"

    /** User: personal reminder of a task, "HH:MM" or "YYYY-MM-DDTHH:MM" (ADR-0044, format 1.x). */
    public fun remind(task: String): String = REMIND_PREFIX + task

    public const val REMIND_PREFIX: String = "remind."

    /** Task: due date of a one-time task, ISO "YYYY-MM-DD" (ADR-0041, added in format 1.x). */
    public const val DUE: String = "due"

    /** The value of a skipped occurrence in a "postpone.<date>" field. */
    public const val SKIP: String = "skip"

    /** Set field of a user: favorite list ids. */
    public const val FAVORITES: String = "favorites"

    /** List: shared default of the daily summary (ADR-0013). */
    public const val NOTIFY: String = "notify"

    /** User: time of the daily summary, "HH:MM" (ADR-0013). */
    public const val NOTIFY_TIME: String = "notifyTime"

    /** User: last local date the summary was dismissed, ISO "YYYY-MM-DD" (ADR-0013). */
    public const val DISMISSED_SUMMARY: String = "dismissed.summary"

    /** User: per-list override, "notify.<listId>" = "on" or "off" (ADR-0013). */
    public fun notifyOverride(list: String): String = NOTIFY_OVERRIDE_PREFIX + list

    public const val NOTIFY_OVERRIDE_PREFIX: String = "notify."

    /** User: active link code (ADR-0015). Empty or null when none. */
    public const val LINK_CODE: String = "linkCode"

    /** Device: offset of its clock against the server in whole minutes, 0 when right (ADR-0027). */
    public const val CLOCK_OFFSET: String = "clockOffsetMinutes"

    /** User: link code expiry, ISO instant (ADR-0015). */
    public const val LINK_CODE_EXPIRES: String = "linkCodeExpires"
}
