package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/** How a household task repeats (ADR-0011). */
public sealed interface Recurrence {
    /** Next due = last completion + [days]. The default kind. */
    public data class Floating(
        val days: Int,
    ) : Recurrence {
        init {
            require(days > 0) { "Interval must be at least 1 day, was $days" }
        }
    }

    /** A calendar schedule. A completion covers the nearest scheduled date (ADR-0011 rule 7). */
    public sealed interface Fixed : Recurrence

    /** Due every [days] days, counted from [anchor]. */
    public data class EveryNDays(
        val days: Int,
        val anchor: LocalDate,
    ) : Fixed {
        init {
            require(days > 0) { "Interval must be at least 1 day, was $days" }
        }
    }

    /** Due on each of the given weekdays. */
    public data class Weekdays(
        val days: Set<DayOfWeek>,
    ) : Fixed {
        init {
            require(days.isNotEmpty()) { "At least one weekday is required" }
        }
    }
}
