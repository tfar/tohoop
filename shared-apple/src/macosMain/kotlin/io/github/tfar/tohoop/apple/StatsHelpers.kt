package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.model.HeatMapDay
import io.github.tfar.tohoop.feature.stats.Bar
import io.github.tfar.tohoop.feature.stats.HeatMapUi
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn

// Helpers for the Statistics view of the SwiftUI app (ADR-0033: hand-written wrappers).

public fun Bar.colorName(): String? = color?.key

/** Midnight of [this] day in the device time zone, as seconds since 1970, for Swift dates. */
public fun LocalDate.epochSeconds(): Long = atStartOfDayIn(TimeZone.currentSystemDefault()).epochSeconds

/** The days in weeks of seven, oldest first, as the grid's columns. */
public fun HeatMapUi.weeks(): List<List<HeatMapDay>> = days.chunked(DAYS_PER_WEEK)

/** The days up to today: the "of N" in "Active days: 21 of 90". */
public fun HeatMapUi.daysSoFar(): Int = days.count { it.date <= today }

/** The busiest count, for the color levels. */
public fun HeatMapUi.maxCount(): Int = days.maxOfOrNull { it.count } ?: 0

private const val DAYS_PER_WEEK = 7
