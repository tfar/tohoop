package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.MoveTarget
import io.github.tfar.tohoop.feature.tasks.RecurrenceDraft
import io.github.tfar.tohoop.feature.tasks.RepeatKind
import io.github.tfar.tohoop.feature.tasks.StampUi
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

// Helpers for the task editor of the SwiftUI app (ADR-0033: hand-written wrappers). Swift cannot
// call Kotlin's copy() with named arguments, and kotlinx-datetime types need a bridge.

public fun TaskDraft.withTitle(title: String): TaskDraft = copy(title = title)

/** An empty quantity is no quantity. */
public fun TaskDraft.withQuantity(quantity: String): TaskDraft = copy(quantity = quantity.ifEmpty { null })

public fun TaskDraft.withNotes(notes: String): TaskDraft = copy(notes = notes)

public fun RecurrenceDraft.withKind(kind: RepeatKind): RecurrenceDraft = copy(kind = kind)

/** Keeps digits only, at most four, as the Compose field does. */
public fun RecurrenceDraft.withDays(days: String): RecurrenceDraft =
    copy(days = days.filter(Char::isDigit).take(MAX_DIGITS))

public fun RecurrenceDraft.toggling(day: DayOfWeek): RecurrenceDraft =
    copy(weekdays = if (day in weekdays) weekdays - day else weekdays + day)

/** True if the typed interval is 1 to 3650 days. */
public fun RecurrenceDraft.daysValid(): Boolean = days.trim().toIntOrNull()?.let { it in 1..MAX_DAYS } == true

/** Monday to Sunday, the order of the Compose editor. */
public fun weekdays(): List<DayOfWeek> = DayOfWeek.entries

/** The time of a stamp as seconds since 1970, so Swift formats it in the device locale. */
public fun StampUi.epochSeconds(): Long = at.toInstant(TimeZone.currentSystemDefault()).epochSeconds

/** A full hour, for the summary time. */
public fun localTime(hour: Int): LocalTime = LocalTime(hour, 0)

/** The recent places that the item can move to, in [recent] order, without its current place. */
public fun recentTargets(
    targets: List<MoveTarget>,
    recent: List<ListId>,
): List<MoveTarget> = recent.mapNotNull { id -> targets.firstOrNull { it.id == id && !it.current } }

private const val MAX_DAYS = 3650
private const val MAX_DIGITS = 4
