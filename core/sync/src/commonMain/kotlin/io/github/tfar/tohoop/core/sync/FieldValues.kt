package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.Postponement
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TagKind
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Converts typed values to and from the JSON values of the file format. Reading never
 * throws: malformed remote values read as null, and callers use a default.
 */
public object FieldValues {
    public fun string(value: String?): JsonElement = JsonPrimitive(value)

    public fun bool(value: Boolean): JsonElement = JsonPrimitive(value)

    /** A "postpone.<date>" value (ADR-0040); null clears it, for undo. */
    public fun postponement(value: Postponement?): JsonElement =
        when (value) {
            null -> JsonNull
            Postponement.Skip -> JsonPrimitive(Fields.SKIP)
            is Postponement.To -> JsonPrimitive(value.date.toString())
        }

    public fun listKind(kind: ListKind): JsonElement = JsonPrimitive(WireNames.LIST_KINDS.getValue(kind))

    public fun sortMode(mode: SortMode): JsonElement = JsonPrimitive(WireNames.SORT_MODES.getValue(mode))

    public fun tagKind(kind: TagKind): JsonElement = JsonPrimitive(WireNames.TAG_KINDS.getValue(kind))

    public fun recurrence(recurrence: Recurrence?): JsonElement =
        when (recurrence) {
            null -> {
                JsonNull
            }

            is Recurrence.Floating -> {
                buildJsonObject {
                    put(WireNames.KEY_KIND, WireNames.KIND_FLOATING)
                    put(WireNames.KEY_DAYS, recurrence.days)
                    // ADR-0042: older apps ignore it and repeat every `days`.
                    if (recurrence.months > 0) put(WireNames.KEY_MONTHS, recurrence.months)
                }
            }

            is Recurrence.EveryNDays -> {
                buildJsonObject {
                    put(WireNames.KEY_KIND, WireNames.KIND_EVERY_N_DAYS)
                    put(WireNames.KEY_DAYS, recurrence.days)
                    put(WireNames.KEY_ANCHOR, recurrence.anchor.toString())
                    if (recurrence.months > 0) put(WireNames.KEY_MONTHS, recurrence.months)
                }
            }

            is Recurrence.Weekdays -> {
                buildJsonObject {
                    put(WireNames.KEY_KIND, WireNames.KIND_WEEKDAYS)
                    put(
                        WireNames.KEY_WEEKDAYS,
                        JsonArray(
                            recurrence.days
                                .map { it.isoDayNumber }
                                .sorted()
                                .map(::JsonPrimitive),
                        ),
                    )
                    // ADR-0042: older apps ignore both and repeat every week.
                    if (recurrence.weeks > 1) put(WireNames.KEY_WEEKS, recurrence.weeks)
                    recurrence.anchor?.let { put(WireNames.KEY_ANCHOR, it.toString()) }
                }
            }
        }
}

/** Reads typed values. Malformed remote values read as null. */
internal object FieldReader {
    fun readString(value: JsonElement?): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun readInt(value: JsonElement?): Int? = (value as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toIntOrNull()

    fun readBool(value: JsonElement?): Boolean? =
        when ((value as? JsonPrimitive)?.takeUnless { it.isString }?.content) {
            "true" -> true
            "false" -> false
            else -> null
        }

    fun readPostponement(value: JsonElement?): Postponement? =
        when (val text = readString(value)) {
            null -> null
            Fields.SKIP -> Postponement.Skip
            else -> runCatching { LocalDate.parse(text) }.getOrNull()?.let(Postponement::To)
        }

    fun readListKind(value: JsonElement?): ListKind? = readEnum(value, WireNames.LIST_KINDS)

    fun readSortMode(value: JsonElement?): SortMode? = readEnum(value, WireNames.SORT_MODES)

    fun readTagKind(value: JsonElement?): TagKind? = readEnum(value, WireNames.TAG_KINDS)

    fun readRecurrence(value: JsonElement?): Recurrence? {
        val obj = value as? JsonObject ?: return null
        val days = (obj[WireNames.KEY_DAYS] as? JsonPrimitive)?.intOrNull
        val months = (obj[WireNames.KEY_MONTHS] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..MAX_MONTHS } ?: 0
        val anchor = runCatching { readString(obj[WireNames.KEY_ANCHOR])?.let(LocalDate::parse) }.getOrNull()
        return runCatching {
            when (readString(obj[WireNames.KEY_KIND])) {
                WireNames.KIND_FLOATING -> {
                    days?.let { Recurrence.Floating(it, months) }
                }

                WireNames.KIND_EVERY_N_DAYS -> {
                    if (days != null && anchor != null) Recurrence.EveryNDays(days, anchor, months) else null
                }

                WireNames.KIND_WEEKDAYS -> {
                    (obj[WireNames.KEY_WEEKDAYS] as? JsonArray)
                        ?.mapNotNull {
                            (it as? JsonPrimitive)?.intOrNull?.takeIf { n ->
                                n in 1..DayOfWeek.entries.size
                            }
                        }?.map { DayOfWeek(it) }
                        ?.toSet()
                        ?.let { Recurrence.Weekdays(it, weeks(obj), anchor) }
                }

                else -> {
                    null
                }
            }
        }.getOrNull() // Invalid remote values (for example days = 0) read as "no recurrence".
    }

    /** The week rhythm; out-of-range values read as every week. */
    private fun weeks(obj: JsonObject): Int =
        (obj[WireNames.KEY_WEEKS] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..MAX_WEEKS } ?: 1

    private const val MAX_MONTHS = 120
    private const val MAX_WEEKS = 52

    private fun <E> readEnum(
        value: JsonElement?,
        names: Map<E, String>,
    ): E? {
        val name = readString(value) ?: return null
        return names.entries.firstOrNull { it.value == name }?.key
    }
}

private object WireNames {
    val LIST_KINDS =
        mapOf(ListKind.PLAIN to "plain", ListKind.SHOPPING to "shopping", ListKind.HOUSEHOLD to "household")
    val SORT_MODES =
        mapOf(
            SortMode.MANUAL to "manual",
            SortMode.MOST_OVERDUE to "mostOverdue",
            SortMode.ALPHABETICAL to "alphabetical",
            SortMode.TAG to "tag",
            SortMode.SECTION to "section",
        )
    val TAG_KINDS = mapOf(TagKind.GENERAL to "general", TagKind.SHOP to "shop")

    const val KEY_KIND = "kind"
    const val KEY_DAYS = "days"
    const val KEY_ANCHOR = "anchor"
    const val KEY_WEEKDAYS = "weekdays"

    /** Calendar months of `floating` and `everyNDays` (ADR-0042). */
    const val KEY_MONTHS = "months"

    /** The week rhythm of `weekdays` (ADR-0042). */
    const val KEY_WEEKS = "weeks"
    const val KIND_FLOATING = "floating"
    const val KIND_EVERY_N_DAYS = "everyNDays"
    const val KIND_WEEKDAYS = "weekdays"
}
