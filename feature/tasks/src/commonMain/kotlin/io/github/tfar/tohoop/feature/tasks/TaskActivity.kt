package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.Stamp
import io.github.tfar.tohoop.core.model.TaskChange
import io.github.tfar.tohoop.core.model.TaskChangeKind
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** A point in time with the person, in the device time zone (ADR-0020). */
public data class StampUi(
    val at: LocalDateTime,
    val isToday: Boolean,
    /** Null if the device or person is unknown, for example a removed device. */
    val person: PersonLabel?,
)

/** Created, last changed and done time of a task. */
public data class TaskDetails(
    val created: StampUi,
    val changed: StampUi,
    val done: StampUi?,
)

/** One entry of the change history. [title] is the new title of a rename. */
public data class ChangeUi(
    val stamp: StampUi,
    val kinds: List<TaskChangeKind>,
    val title: String?,
)

/** Maps times and history of the view to UI values. Pure, like [ListDetailBuilder]. */
internal class TaskActivityMapper(
    private val view: RepositoryView,
    private val timeZone: TimeZone,
    private val today: LocalDate,
) {
    fun doneStamp(task: TaskId): StampUi? = view.taskTimes[task]?.done?.let(::stamp)

    fun details(task: TaskId): TaskDetails? =
        view.taskTimes[task]?.let { TaskDetails(stamp(it.created), stamp(it.changed), it.done?.let(::stamp)) }

    fun changes(task: TaskId): List<ChangeUi> =
        view.taskHistory[task].orEmpty().map { ChangeUi(stamp(it), it.kinds, it.title) }

    private fun stamp(stamp: Stamp): StampUi = stamp(stamp.at, view.devices[stamp.device]?.userId)

    private fun stamp(change: TaskChange): StampUi = stamp(change.at, change.author)

    private fun stamp(
        at: Instant,
        user: UserId?,
    ): StampUi {
        val local = at.toLocalDateTime(timeZone)
        return StampUi(local, local.date == today, user?.let { PersonLabel.of(it, view.users[it]) })
    }
}
