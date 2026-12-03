package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.plus

/**
 * Due dates at the end of a typed item (ADR-0041 rule 2), in English, German and Low German:
 * - "today", "heute", "vundaag"; "tomorrow", "morgen"
 * - a weekday, the next one from today on: "Friday", "bis Freitag", "an'n Freedag"
 * - a day of the month, the next one from today on: "on the 15th", "am 15.", "bet to'n 15."
 *
 * A short weekday name ("fr") or a bare number does not count: too many titles end in one.
 */
internal object DueDates {
    /** Phrase as typed, the date, and the text before the phrase. */
    fun match(
        text: String,
        today: LocalDate,
    ): Triple<String, LocalDate, String>? =
        rules.firstNotNullOfOrNull { (pattern, value) ->
            val match = pattern.find(text)
            val date = match?.let { value(it, today) }
            val rest = match?.let { text.substring(0, it.range.first).trim() }
            // "jeden Samstag" kept as text is a repeat phrase, not a due date.
            val repeatWord = rest?.let { EVERY.containsMatchIn(it) } == true
            if (date != null && !rest.isNullOrEmpty() && !repeatWord) Triple(match.value.trim(), date, rest) else null
        }

    /** A repeat word right before the date, as in "every Friday" or "jeden Samstag". */
    private val EVERY = Regex("(?:^|\\s)(?:every|each|jede[nms]?|alle|elke?|all)$", RegexOption.IGNORE_CASE)

    /** "by", "bis", "bet" and friends; optional before a date. */
    private const val BY =
        "(?:(?:by|until|due|on|bis(?:\\s+zum|\\s+am)?|zum|am|fällig(?:\\s+am)?|" +
            "bet(?:\\s+to'n)?|to'n|an'n)\\s+)?"

    /** The German and Low German day of the month needs a word before it: "am 15.", "to'n 15.". */
    private const val ON_DAY = "(?:am|zum|bis(?:\\s+zum)?|an'n|to'n|bet(?:\\s+to'n)?|fällig\\s+am)\\s+"

    private val names: Map<String, DayOfWeek> =
        buildMap {
            fun put(
                day: DayOfWeek,
                vararg words: String,
            ) = words.forEach { put(it, day) }
            put(DayOfWeek.MONDAY, "monday", "montag", "maandag")
            put(DayOfWeek.TUESDAY, "tuesday", "dienstag", "dingsdag")
            put(DayOfWeek.WEDNESDAY, "wednesday", "mittwoch", "middeweek")
            put(DayOfWeek.THURSDAY, "thursday", "donnerstag", "dunnersdag")
            put(DayOfWeek.FRIDAY, "friday", "freitag", "freedag")
            put(DayOfWeek.SATURDAY, "saturday", "samstag", "sonnabend", "sünnavend", "saterdag")
            put(DayOfWeek.SUNDAY, "sunday", "sonntag", "sünndag")
        }

    private fun rx(pattern: String) = Regex("(?:^|\\s)$BY$pattern\\s*$", RegexOption.IGNORE_CASE)

    private val rules: List<Pair<Regex, (MatchResult, LocalDate) -> LocalDate?>> =
        listOf(
            rx("(?:today|heute|vundaag)") to { _, today -> today },
            rx("(?:tomorrow|morgen)") to { _, today -> today.plus(DatePeriod(days = 1)) },
            rx("(" + names.keys.joinToString("|") + ")") to { m, today ->
                names[m.groupValues[1].lowercase()]?.let { nextWeekday(today, it) }
            },
            rx("(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)") to
                { m, today -> nextDayOfMonth(today, m.groupValues[1].toInt()) },
            Regex("(?:^|\\s)$ON_DAY(\\d{1,2})\\.\\s*$", RegexOption.IGNORE_CASE) to { m, today ->
                nextDayOfMonth(today, m.groupValues[1].toInt())
            },
        )

    /** [day] on or after [today]. */
    private fun nextWeekday(
        today: LocalDate,
        day: DayOfWeek,
    ): LocalDate =
        today.plus(
            DatePeriod(
                days =
                    (day.isoDayNumber - today.dayOfWeek.isoDayNumber + DAYS_PER_WEEK) % DAYS_PER_WEEK,
            ),
        )

    /** The next date on or after [today] with this day of the month; months without it are passed over. */
    private fun nextDayOfMonth(
        today: LocalDate,
        day: Int,
    ): LocalDate? {
        if (day !in 1..MAX_DAY) return null
        val first = LocalDate(today.year, today.month.number, 1)
        return (0 until MONTHS_TO_TRY)
            .asSequence()
            .map { first.plus(DatePeriod(months = it)) }
            .mapNotNull { month -> runCatching { LocalDate(month.year, month.month.number, day) }.getOrNull() }
            .firstOrNull { it >= today }
    }

    private const val DAYS_PER_WEEK = 7
    private const val MAX_DAY = 31

    /** Day 31 comes back within a few months. */
    private const val MONTHS_TO_TRY = 4
}
