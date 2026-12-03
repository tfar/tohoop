package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.MoveTarget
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
