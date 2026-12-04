package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** How the turn of a chore moves on (ADR-0048). */
public enum class RotationMode {
    /** To the person after whoever did the newest occurrence. */
    AFTER_DONE,

    /** One person per calendar week, counted from [Rotation.start]. */
    WEEKLY,
}

/** The people who take turns on a repeating chore, in order (ADR-0048). */
public data class Rotation(
    val people: List<UserId>,
    val mode: RotationMode = RotationMode.AFTER_DONE,
    /** The first week of a weekly rotation. */
    val start: LocalDate? = null,
)

/** Whose turn a chore is (ADR-0048). Nobody is ranked; anyone can still do it. Pure. */
public object Turns {
    /** The person on turn for [task] at [now], or null without a rotation. */
    public fun of(
        task: Task,
        completions: Collection<Completion>,
        now: Instant,
        zone: TimeZone,
    ): UserId? {
        val rotation = task.rotation?.takeIf { it.people.isNotEmpty() } ?: return null
        val people = rotation.people
        return when (rotation.mode) {
            RotationMode.AFTER_DONE -> {
                val newest = CompletionStats.occurrences(completions.filter { it.taskId == task.id }).lastOrNull()
                val last = newest?.users?.mapNotNull { people.indexOf(it).takeIf { i -> i >= 0 } }?.maxOrNull()
                if (last == null) people.first() else people[(last + 1) % people.size]
            }

            RotationMode.WEEKLY -> {
                val start = mondayOf(rotation.start ?: task.createdAt.toLocalDateTime(zone).date)
                val weeks =
                    (mondayOf(now.toLocalDateTime(zone).date).toEpochDays() - start.toEpochDays()) / DAYS_PER_WEEK
                people[weeks.toInt().mod(people.size)]
            }
        }
    }

    private fun mondayOf(date: LocalDate): LocalDate = date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

    private const val DAYS_PER_WEEK = 7
}
