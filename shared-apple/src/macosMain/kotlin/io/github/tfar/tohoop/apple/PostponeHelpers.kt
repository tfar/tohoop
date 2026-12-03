package io.github.tfar.tohoop.apple

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

// Helpers for "Skip this time" and "Postpone" in the SwiftUI app (ADR-0040; ADR-0033: hand-written wrappers).

/** The local date of a Swift date, given as seconds since 1970, in the device time zone. */
public fun localDateOf(epochSeconds: Long): LocalDate =
    Instant.fromEpochSeconds(epochSeconds).toLocalDateTime(TimeZone.currentSystemDefault()).date

/** [days] days after this date, for "Tomorrow" and "In 3 days". */
public fun LocalDate.plusDays(days: Int): LocalDate = plus(DatePeriod(days = days))
