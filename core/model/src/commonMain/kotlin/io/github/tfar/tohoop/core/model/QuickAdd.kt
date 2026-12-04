package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/** A part of a typed item that quick add recognized (ADR-0030). */
public enum class QuickAddPart {
    QUANTITY,
    TAGS,
    REPEAT,

    /** A due date of a one-time task (ADR-0041). */
    DUE,

    /** A price with a currency sign, in shopping lists (ADR-0052). */
    PRICE,
}

/**
 * A typed item split into its parts. [found] holds the original text of each recognized
 * part, for the chips that show and undo the recognition.
 */
public data class QuickAddResult(
    val title: String,
    val quantity: String? = null,
    val tags: List<String> = emptyList(),
    val recurrence: Recurrence? = null,
    val found: Map<QuickAddPart, String> = emptyMap(),
    /** The due date of a one-time task (ADR-0041); never set together with [recurrence]. */
    val due: LocalDate? = null,
    /** The price in hundredths (ADR-0052). */
    val price: Long? = null,
)

/**
 * Quick add syntax (ADR-0030) in English, German and Low German:
 * - quantity at the start, in shopping lists only: "2 l Milch", "3x Brot"
 * - tags with "#": "#Rewe"
 * - a repeat phrase at the end: "every 3 days", "jeden Samstag", "elk Week"
 * - else a due date at the end, when [parse] knows today: "tomorrow", "bis Freitag" (ADR-0041)
 *
 * Nothing is taken away if the title would become empty. Pure, so tests call it directly.
 */
public object QuickAdd {
    public fun parse(
        input: String,
        quantities: Boolean,
        ignore: Set<QuickAddPart> = emptySet(),
        today: LocalDate? = null,
    ): QuickAddResult {
        var text = input.trim().replace(SPACES, " ")
        val found = mutableMapOf<QuickAddPart, String>()

        val tags = if (QuickAddPart.TAGS in ignore) null else tagsOf(text)
        tags?.let { (names, rest) ->
            found[QuickAddPart.TAGS] = names.joinToString(" ") { "#$it" }
            text = rest
        }

        // A price at the very end, as on a receipt: "Milch 1,29 €" (ADR-0052).
        val price = if (quantities && QuickAddPart.PRICE !in ignore) Prices.match(text) else null
        price?.let { (phrase, _, rest) ->
            found[QuickAddPart.PRICE] = phrase
            text = rest
        }

        var recurrence: Recurrence? = null
        if (QuickAddPart.REPEAT !in ignore) {
            Repeats.match(text)?.let { (phrase, value, rest) ->
                recurrence = value
                found[QuickAddPart.REPEAT] = phrase
                text = rest
            }
        }

        // A repeating task gets its dates from the schedule (ADR-0041 rule 1).
        val wantsDue = recurrence == null && QuickAddPart.DUE !in ignore
        val due = today?.takeIf { wantsDue }?.let { DueDates.match(text, it) }
        due?.let { (phrase, _, rest) ->
            found[QuickAddPart.DUE] = phrase
            text = rest
        }

        val quantity = if (quantities && QuickAddPart.QUANTITY !in ignore) quantityOf(text) else null
        quantity?.let { (value, phrase, rest) ->
            found[QuickAddPart.QUANTITY] = phrase
            text = rest
        }
        return QuickAddResult(
            text,
            quantity?.first,
            tags?.first.orEmpty(),
            recurrence,
            found,
            due?.second,
            price?.second,
        )
    }

    /** The "#tags" anywhere and the text without them; null if none, or if nothing else is left. */
    private fun tagsOf(text: String): Pair<List<String>, String>? {
        val names = TAG.findAll(text).map { it.groupValues[1] }.toList()
        val rest = TAG.replace(text, "").replace(SPACES, " ").trim()
        return if (names.isNotEmpty() && rest.isNotEmpty()) names to rest else null
    }

    /** The quantity at the start: its value, the text as typed, and the rest. */
    private fun quantityOf(text: String): Triple<String, String, String>? =
        QUANTITY.find(text)?.let { match ->
            val (number, unit, rest) = match.destructured
            val value =
                when {
                    unit.isEmpty() -> number
                    unit.equals("x", ignoreCase = true) -> "${number}x"
                    else -> "$number $unit"
                }
            Triple(value, match.value.removeSuffix(rest).trim(), rest)
        }

    private val SPACES = Regex("\\s+")
    private val TAG = Regex("(?<=^|\\s)#([\\p{L}\\p{N}_-]+)")
    private val UNITS =
        listOf(
            "kg",
            "mg",
            "g",
            "ml",
            "cl",
            "dl",
            "l",
            "x",
            "stück",
            "stk",
            "st",
            "pcs",
            "pc",
            "packungen",
            "packung",
            "pck",
            "packs",
            "pack",
            "dosen",
            "dose",
            "cans",
            "can",
            "flaschen",
            "flasche",
            "bottles",
            "bottle",
            "buddels",
            "buddel",
        )
    private val QUANTITY =
        Regex("^(\\d+(?:[.,]\\d+)?)\\s*(" + UNITS.joinToString("|") + ")?\\s+(\\S.*)$", RegexOption.IGNORE_CASE)
}

/** Repeat phrases at the end of the text, in the three app languages. */
private object Repeats {
    /** Phrase as typed, the recurrence, and the text before the phrase. */
    fun match(text: String): Triple<String, Recurrence, String>? =
        rules.firstNotNullOfOrNull { (pattern, value) ->
            val match = pattern.find(text)
            val recurrence = match?.let(value)
            val rest = match?.let { text.substring(0, it.range.first).trim() }
            if (recurrence != null && !rest.isNullOrEmpty()) Triple(match.value.trim(), recurrence, rest) else null
        }

    private const val EVERY = "(?:every|each|jede[nms]?|alle|elke?|all)"
    private const val DAYS = "(?:days?|tage?n?|daa?g(?:en)?)"
    private const val WEEKS = "(?:weeks?|wochen?|weken)"
    private const val MONTHS = "(?:months?|monate?n?|monat|maand(?:en)?)"
    private const val SEPARATOR = "\\s*(?:,|/|&|\\s(?:and|und|un)\\s)\\s*"
    private const val DAYS_PER_WEEK = 7

    private val names: Map<String, DayOfWeek> =
        buildMap {
            fun put(
                day: DayOfWeek,
                vararg words: String,
            ) = words.forEach { put(it, day) }
            put(DayOfWeek.MONDAY, "monday", "mon", "montag", "mo", "maandag")
            put(DayOfWeek.TUESDAY, "tuesday", "tue", "dienstag", "di", "dingsdag")
            put(DayOfWeek.WEDNESDAY, "wednesday", "wed", "mittwoch", "mi", "middeweek")
            put(DayOfWeek.THURSDAY, "thursday", "thu", "donnerstag", "do", "dunnersdag")
            put(DayOfWeek.FRIDAY, "friday", "fri", "freitag", "fr", "freedag")
            put(DayOfWeek.SATURDAY, "saturday", "sat", "samstag", "sonnabend", "sa", "sünnavend", "saterdag")
            put(DayOfWeek.SUNDAY, "sunday", "sun", "sonntag", "so", "sünndag")
        }

    /** A weekday, also in plural or adverb form: "mondays", "montags", "maandags". */
    private val day = "(?:" + names.keys.sortedByDescending { it.length }.joinToString("|") + ")s?"
    private val dayList = "$day(?:$SEPARATOR$day)*"

    private fun rx(pattern: String) = Regex("(?:^|\\s)$pattern\\s*$", RegexOption.IGNORE_CASE)

    private fun days(n: Int): Recurrence? = n.takeIf { it in 1..MAX_DAYS }?.let { Recurrence.Floating(it) }

    private fun months(n: Int): Recurrence? = n.takeIf { it in 1..MAX_MONTHS }?.let { Recurrence.Floating.months(it) }

    private val rules: List<Pair<Regex, (MatchResult) -> Recurrence?>> =
        listOf(
            rx("$EVERY\\s+(\\d+)\\s+$DAYS") to { m -> days(m.groupValues[1].toInt()) },
            rx("$EVERY\\s+(\\d+)\\s+$WEEKS") to { m -> days(m.groupValues[1].toInt() * DAYS_PER_WEEK) },
            // Calendar months (ADR-0042 rule 6).
            rx("$EVERY\\s+(\\d+)\\s+$MONTHS") to { m -> months(m.groupValues[1].toInt()) },
            rx("(?:monthly|monatlich|maandlich|$EVERY\\s+$MONTHS)") to { _ -> months(1) },
            rx("(?:every\\s+other\\s+day|jeden\\s+zweiten\\s+tag|elk\\s+tweten\\s+dag)") to { _ -> days(2) },
            rx("(?:every\\s+other\\s+week|jede\\s+zweite\\s+woche|elk\\s+twete\\s+week)") to
                { _ -> days(2 * DAYS_PER_WEEK) },
            rx("(?:daily|täglich|dääglich|daaglich|$EVERY\\s+$DAYS)") to { _ -> days(1) },
            rx("(?:weekly|wöchentlich|$EVERY\\s+$WEEKS)") to { _ -> days(DAYS_PER_WEEK) },
            rx("(?:on\\s+weekdays|every\\s+weekday|werktags|an\\s+werktagen|warkdags)") to { _ ->
                Recurrence.Weekdays(DayOfWeek.entries.take(WORKDAYS).toSet())
            },
            // A weekday needs "every/jeden/elk/on" or the plural form, so "Party Freitag" stays one task.
            rx("(?:$EVERY|on|an)\\s+($dayList)") to { m -> weekdays(m.groupValues[1]) },
            rx("($dayList)") to { m -> weekdays(m.groupValues[1], pluralOnly = true) },
        )

    private fun weekdays(
        list: String,
        pluralOnly: Boolean = false,
    ): Recurrence? {
        val words =
            list
                .lowercase()
                .split(Regex(SEPARATOR))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        if (pluralOnly && !words.all(::isPluralDay)) return null
        val days = words.mapNotNull { word -> names[word] ?: names[word.removeSuffix("s")] }
        return days.takeIf { it.size == words.size && it.isNotEmpty() }?.let { Recurrence.Weekdays(it.toSet()) }
    }

    /** "samstags", "mondays": a full day name with a plural s. Short names do not count. */
    private fun isPluralDay(word: String): Boolean =
        word.endsWith("s") && word.length > SHORT && word.removeSuffix("s") in names

    /** Monday to Friday. */
    private const val WORKDAYS = 5

    /** Short names ("mo", "sa") only count after "every"/"jeden": as plurals they are ambiguous. */
    private const val SHORT = 3

    /** About ten years, like the editor's limit. */
    private const val MAX_DAYS = 3650
    private const val MAX_MONTHS = 120
}
