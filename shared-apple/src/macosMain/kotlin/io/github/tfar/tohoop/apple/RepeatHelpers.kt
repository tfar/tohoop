package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.feature.tasks.IntervalUnit
import io.github.tfar.tohoop.feature.tasks.RecurrenceDraft
import io.github.tfar.tohoop.feature.tasks.RepeatKind
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

// Repeat editor helpers for the SwiftUI app (ADR-0033: hand-written wrappers): Swift cannot
// call Kotlin's copy() with named arguments.

public fun RecurrenceDraft.withKind(kind: RepeatKind): RecurrenceDraft = copy(kind = kind)

/** Keeps digits only, at most four, as the Compose field does. */
public fun RecurrenceDraft.withCount(count: String): RecurrenceDraft =
    copy(count = count.filter(Char::isDigit).take(MAX_DIGITS))

/** Days, weeks or calendar months (ADR-0042). */
public fun RecurrenceDraft.withUnit(unit: IntervalUnit): RecurrenceDraft = copy(unit = unit)

/** The week rhythm of "On weekdays": digits only, at most two (ADR-0042). */
public fun RecurrenceDraft.withWeeks(weeks: String): RecurrenceDraft = copy(weeks = weeks.filter(Char::isDigit).take(2))

/** The start date of a fixed schedule or a week rhythm (ADR-0042). */
public fun RecurrenceDraft.withAnchor(anchor: LocalDate): RecurrenceDraft = copy(anchor = anchor)

public fun RecurrenceDraft.toggling(day: DayOfWeek): RecurrenceDraft =
    copy(weekdays = if (day in weekdays) weekdays - day else weekdays + day)

private const val MAX_DIGITS = 4
