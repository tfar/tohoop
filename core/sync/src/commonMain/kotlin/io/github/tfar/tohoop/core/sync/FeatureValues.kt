package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.Effort
import io.github.tfar.tohoop.core.model.GrocerySection
import io.github.tfar.tohoop.core.model.Pause
import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.model.Rotation
import io.github.tfar.tohoop.core.model.RotationMode
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Values of the fields of ADR-0044 to ADR-0052 (format 1.x). Writing gives JSON values;
 * reading never throws: malformed or unknown values read as null.
 */
public object FeatureValues {
    public fun section(section: GrocerySection?): JsonElement =
        section?.let { JsonPrimitive(FeatureNames.SECTIONS.getValue(it)) } ?: JsonNull

    public fun effort(effort: Effort?): JsonElement =
        effort?.let { JsonPrimitive(FeatureNames.EFFORTS.getValue(it)) } ?: JsonNull

    /** "1.29" for 129 hundredths. */
    public fun price(hundredths: Long?): JsonElement =
        hundredths?.let { JsonPrimitive("${it / CENTS}.${(it % CENTS).toString().padStart(2, '0')}") } ?: JsonNull

    /** The three rotation fields; null clears them. */
    public fun rotation(rotation: Rotation?): Map<String, JsonElement> =
        mapOf(
            Fields.ROTATION to (rotation?.let { r -> JsonArray(r.people.map { JsonPrimitive(it.value) }) } ?: JsonNull),
            Fields.ROTATION_MODE to (rotation?.let { JsonPrimitive(FeatureNames.MODES.getValue(it.mode)) } ?: JsonNull),
            Fields.ROTATION_START to FieldValues.string(rotation?.start?.toString()),
        )

    /** The two pause fields; null clears them. */
    public fun pause(pause: Pause?): Map<String, JsonElement> =
        mapOf(
            Fields.PAUSE_FROM to FieldValues.string(pause?.from?.toString()),
            Fields.PAUSE_UNTIL to FieldValues.string(pause?.until?.toString()),
        )

    public fun reminder(reminder: Reminder?): JsonElement =
        when (reminder) {
            null -> JsonNull
            is Reminder.OnDueDate -> JsonPrimitive(reminder.time.toString().take(HH_MM))
            is Reminder.Once -> JsonPrimitive(reminder.at.toString().take(DATE_HH_MM))
        }

    internal const val CENTS = 100
    private const val HH_MM = 5
    private const val DATE_HH_MM = 16
}

/** Reads the fields of ADR-0044 to ADR-0052. Malformed or unknown values read as null. */
internal object FeatureReader {
    fun readSection(value: JsonElement?): GrocerySection? = read(value, FeatureNames.SECTIONS)

    fun readEffort(value: JsonElement?): Effort? = read(value, FeatureNames.EFFORTS)

    fun readPrice(value: JsonElement?): Long? {
        val text = FieldReader.readString(value)?.takeIf { FeatureNames.PRICE.matches(it) } ?: return null
        val (whole, fraction) = (text.split('.') + "").let { it[0] to it[1] }
        return whole.toLongOrNull()?.let { it * FeatureValues.CENTS + fraction.padEnd(2, '0').take(2).toLong() }
    }

    fun readRotation(
        people: JsonElement?,
        mode: JsonElement?,
        start: JsonElement?,
    ): Rotation? {
        val ids =
            (people as? JsonArray)
                ?.mapNotNull { FieldReader.readString(it)?.let(::UserId) }
                ?.distinct()
                ?.takeIf { it.isNotEmpty() } ?: return null
        val chosen = read(mode, FeatureNames.MODES) ?: RotationMode.AFTER_DONE
        val first = FieldReader.readString(start)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return Rotation(ids, chosen, first)
    }

    fun readPause(
        from: JsonElement?,
        until: JsonElement?,
    ): Pause? {
        val start = FieldReader.readString(from)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val end = FieldReader.readString(until)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return if (start != null && end != null && end > start) Pause(start, end) else null
    }

    fun readReminder(value: JsonElement?): Reminder? {
        val text = FieldReader.readString(value) ?: return null
        return runCatching {
            if ('T' in text) Reminder.Once(LocalDateTime.parse(text)) else Reminder.OnDueDate(LocalTime.parse(text))
        }.getOrNull()
    }

    private fun <E> read(
        value: JsonElement?,
        names: Map<E, String>,
    ): E? = FieldReader.readString(value)?.let { name -> names.entries.firstOrNull { it.value == name }?.key }
}

private object FeatureNames {
    val SECTIONS =
        mapOf(
            GrocerySection.PRODUCE to "produce",
            GrocerySection.BAKERY to "bakery",
            GrocerySection.DAIRY to "dairy",
            GrocerySection.MEAT_FISH to "meatFish",
            GrocerySection.FROZEN to "frozen",
            GrocerySection.PANTRY to "pantry",
            GrocerySection.SNACKS to "snacks",
            GrocerySection.DRINKS to "drinks",
            GrocerySection.HOUSEHOLD to "household",
            GrocerySection.PERSONAL_CARE to "personalCare",
            GrocerySection.BABY_PET to "babyPet",
            GrocerySection.OTHER to "other",
        )
    val EFFORTS = mapOf(Effort.QUICK to "quick", Effort.BIG to "big")
    val MODES = mapOf(RotationMode.AFTER_DONE to "afterDone", RotationMode.WEEKLY to "weekly")
    val PRICE = Regex("\\d{1,9}(\\.\\d{1,2})?")
}
