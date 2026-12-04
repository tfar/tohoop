package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.model.Rotation
import io.github.tfar.tohoop.core.model.RotationMode
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

// Helpers for the household features in the SwiftUI app (ADR-0044 to ADR-0052; ADR-0033:
// hand-written wrappers): Swift cannot use Kotlin default arguments or build kotlinx-datetime values.

/** A reminder at [hour]:[minute] on the task's due date (ADR-0044). */
public fun reminderOnDueDate(
    hour: Int,
    minute: Int,
): Reminder = Reminder.OnDueDate(LocalTime(hour, minute))

/** A reminder once at a Swift date, given as seconds since 1970, in the device time zone. */
public fun reminderOnce(epochSeconds: Long): Reminder =
    Reminder.Once(
        Instant.fromEpochSeconds(epochSeconds).toLocalDateTime(TimeZone.currentSystemDefault()).let {
            LocalDateTime(it.date, LocalTime(it.hour, it.minute))
        },
    )

/** The moment of a reminder for Swift: the time today for "on the due date", else the set moment. */
public fun Reminder.epochSeconds(): Long {
    val zone = TimeZone.currentSystemDefault()
    val local =
        when (this) {
            is Reminder.OnDueDate -> {
                LocalDateTime(
                    kotlin.time.Clock.System
                        .now()
                        .toLocalDateTime(zone)
                        .date,
                    time,
                )
            }

            is Reminder.Once -> {
                at
            }
        }
    return local.toInstant(zone).epochSeconds
}

/** A rotation of [people] in order, after each completion or weekly from [start] (ADR-0048). */
public fun rotation(
    people: List<UserId>,
    weekly: Boolean,
    start: LocalDate?,
): Rotation? =
    people.takeIf { it.isNotEmpty() }?.let {
        Rotation(it, if (weekly) RotationMode.WEEKLY else RotationMode.AFTER_DONE, if (weekly) start else null)
    }

/** The moment of [reminder] for Swift (see [epochSeconds]); a static function, as Swift needs. */
public fun reminderEpochSeconds(reminder: Reminder): Long = reminder.epochSeconds()

/** The user ids of a rotation as text, in order. */
public fun rotationPeople(rotation: Rotation?): List<String> = rotation?.people?.map { it.value }.orEmpty()

/** The user id of a person as text. */
public fun personId(person: io.github.tfar.tohoop.core.model.PersonLabel): String = person.id.value

/** A rotation from user ids as text (ADR-0048). */
public fun rotationOf(
    people: List<String>,
    weekly: Boolean,
    start: LocalDate?,
): Rotation? = rotation(people.map(::UserId), weekly, start)

/** The task id of a reminder as text, for the notification's data. */
public fun reminderTask(reminder: io.github.tfar.tohoop.core.data.DueReminder): String = reminder.task.value

/** A time of day from a Swift date picker, for the summary time (ADR-0013). */
public fun timeOf(
    hour: Int,
    minute: Int,
): LocalTime = LocalTime(hour, minute)
