package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/** How a household task repeats (ADR-0011). */
public sealed interface Recurrence {
    /**
     * Next due = last completion + [days], or + [months] calendar months when [months] > 0
     * (ADR-0042). The default kind. With months, [days] is 30 × months, for older apps.
     */
    public data class Floating(
        val days: Int,
        val months: Int = 0,
    ) : Recurrence {
        init {
            require(days > 0) { "Interval must be at least 1 day, was $days" }
            require(months >= 0) { "Months must not be negative, was $months" }
        }

        public companion object {
            /** Every [months] calendar months after the last completion. */
            public fun months(months: Int): Floating = Floating(months * DAYS_PER_MONTH, months)
        }
    }

    /** A calendar schedule. A completion covers the nearest scheduled date (ADR-0011 rule 7). */
    public sealed interface Fixed : Recurrence

    /**
     * Due every [days] days counted from [anchor], or on [anchor] + k × [months] calendar
     * months when [months] > 0 (ADR-0042). With months, [days] is 30 × months.
     */
    public data class EveryNDays(
        val days: Int,
        val anchor: LocalDate,
        val months: Int = 0,
    ) : Fixed {
        init {
            require(days > 0) { "Interval must be at least 1 day, was $days" }
            require(months >= 0) { "Months must not be negative, was $months" }
        }

        public companion object {
            /** On [anchor] and every [months] calendar months after it. */
            public fun months(
                months: Int,
                anchor: LocalDate,
            ): EveryNDays = EveryNDays(months * DAYS_PER_MONTH, anchor, months)
        }
    }

    /**
     * Due on each of the given weekdays, in every [weeks]-th week counted from the week of
     * [anchor] (ADR-0042). Without an anchor, every week.
     */
    public data class Weekdays(
        val days: Set<DayOfWeek>,
        val weeks: Int = 1,
        val anchor: LocalDate? = null,
    ) : Fixed {
        init {
            require(days.isNotEmpty()) { "At least one weekday is required" }
            require(weeks >= 1) { "Weeks must be at least 1, was $weeks" }
        }
    }

    public companion object {
        /** Days that stand for one month where a day count is needed (ADR-0042 rule 2). */
        public const val DAYS_PER_MONTH: Int = 30
    }
}
