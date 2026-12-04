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
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The fields of ADR-0044 to ADR-0052 round-trip, and bad remote values read as null. */
class FeatureValuesTest {
    @Test
    fun valuesRoundTrip() {
        assertEquals(
            GrocerySection.MEAT_FISH,
            FeatureReader.readSection(FeatureValues.section(GrocerySection.MEAT_FISH)),
        )
        assertEquals(Effort.QUICK, FeatureReader.readEffort(FeatureValues.effort(Effort.QUICK)))
        assertEquals(JsonPrimitive("1.05"), FeatureValues.price(105))
        assertEquals(105L, FeatureReader.readPrice(FeatureValues.price(105)))
        assertEquals(1200L, FeatureReader.readPrice(JsonPrimitive("12")))
        val rotation = Rotation(listOf(UserId("a"), UserId("b")), RotationMode.WEEKLY, LocalDate(2026, 12, 7))
        val fields = FeatureValues.rotation(rotation)
        assertEquals(
            rotation,
            FeatureReader.readRotation(
                fields[Fields.ROTATION],
                fields[Fields.ROTATION_MODE],
                fields[Fields.ROTATION_START],
            ),
        )
        val pause = Pause(LocalDate(2026, 12, 20), LocalDate(2027, 1, 6))
        val p = FeatureValues.pause(pause)
        assertEquals(pause, FeatureReader.readPause(p[Fields.PAUSE_FROM], p[Fields.PAUSE_UNTIL]))
        assertEquals(JsonPrimitive("18:30"), FeatureValues.reminder(Reminder.OnDueDate(LocalTime(18, 30))))
        assertEquals(Reminder.OnDueDate(LocalTime(18, 30)), FeatureReader.readReminder(JsonPrimitive("18:30")))
        val once = Reminder.Once(LocalDateTime(2026, 12, 24, 9, 0))
        assertEquals(once, FeatureReader.readReminder(FeatureValues.reminder(once)))
    }

    @Test
    fun badRemoteValuesReadAsNull() {
        assertNull(FeatureReader.readSection(JsonPrimitive("aisle7")))
        assertNull(FeatureReader.readPrice(JsonPrimitive("-1")))
        assertNull(FeatureReader.readPrice(JsonPrimitive("1,29")))
        assertNull(
            FeatureReader.readPause(JsonPrimitive("2026-12-20"), JsonPrimitive("2026-12-10")),
            "ends before it starts",
        )
        assertNull(FeatureReader.readReminder(JsonPrimitive("soon")))
    }
}
