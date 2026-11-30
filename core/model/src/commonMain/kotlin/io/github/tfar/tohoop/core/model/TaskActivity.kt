package io.github.tfar.tohoop.core.model

import kotlin.time.Instant

/** When and on which device something happened. The device leads to the person. */
public data class Stamp(
    val at: Instant,
    val device: DeviceId,
)

/**
 * Times of a task, from the clocks of its fields (ADR-0020). [done] is set for a done task
 * without repetition; repeating tasks use completions.
 */
public data class TaskTimes(
    val created: Stamp,
    val changed: Stamp,
    val done: Stamp?,
)

/** What one change did to a task. A change can do several things at once. */
public enum class TaskChangeKind {
    CREATED,
    TITLE,
    NOTES,
    QUANTITY,
    DONE,
    REOPENED,
    REPEAT,
    MOVED,
    ORDER,
    TAG_ADDED,
    TAG_REMOVED,
    DELETED,
    OTHER,
}

/** One entry of a task's change history (ADR-0020). [title] is the new title, if it changed. */
public data class TaskChange(
    val at: Instant,
    val author: UserId,
    val kinds: List<TaskChangeKind>,
    val title: String? = null,
    /** The device that made the change. Smart sync counts the changes of other devices (ADR-0024). */
    val device: DeviceId? = null,
)
