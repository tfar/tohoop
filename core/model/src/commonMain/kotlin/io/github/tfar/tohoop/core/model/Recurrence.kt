package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/** How a household task repeats (ADR-0005). */
public sealed interface Recurrence {
    /** Next due = last completion + [days]. The default kind. */
    public data class Floating(
        val days: Int,
    ) : Recurrence {
        init {
            require(days > 0) { "Interval must be at least 1 day, was $days" }
        }
    }

    /** Due every [days] days, counted from [anchor]. */
    public data class EveryNDays(
        val days: Int,
        val anchor: LocalDate,
    ) : Recurrence {
        init {
            require(days > 0) { "Interval must be at least 1 day, was $days" }
        }
    }

    /** Due on each of the given weekdays. */
    public data class Weekdays(
        val days: Set<DayOfWeek>,
    ) : Recurrence {
        init {
            require(days.isNotEmpty()) { "At least one weekday is required" }
        }
    }
}
