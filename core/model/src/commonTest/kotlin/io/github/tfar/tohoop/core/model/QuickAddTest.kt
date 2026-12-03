package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** ADR-0030: quantity, tags and repeat phrases in en, de and nds. */
class QuickAddTest {
    private fun shop(text: String) = QuickAdd.parse(text, quantities = true)

    private fun task(text: String) = QuickAdd.parse(text, quantities = false)

    @Test
    fun quantitiesInShoppingLists() {
        assertEquals(QuickAddResult("Milch", "2 l", found = mapOf(QuickAddPart.QUANTITY to "2 l")), shop("2 l Milch"))
        assertEquals("3x", shop("3x Brot").quantity)
        assertEquals("3x", shop("3 x Brot").quantity)
        assertEquals("500 g", shop("500 g Mehl").quantity)
        assertEquals("1,5 kg", shop("1,5 kg Kartoffeln").quantity)
        assertEquals("6", shop("6 Eier").quantity)
        assertEquals("Eier", shop("6 Eier").title)
    }

    @Test
    fun noQuantityOutsideShoppingListsOrWithoutATitle() {
        assertEquals(QuickAddResult("2 Fenster putzen"), task("2 Fenster putzen"))
        assertEquals(QuickAddResult("500"), shop("500"))
    }

    @Test
    fun tagsAreFoundAnywhere() {
        val result = shop("2 l Milch #Rewe #bio")
        assertEquals("Milch", result.title)
        assertEquals(listOf("Rewe", "bio"), result.tags)
        assertEquals("#Rewe #bio", result.found[QuickAddPart.TAGS])
        assertEquals(QuickAddResult("C# lernen"), task("C# lernen"), "a # inside a word is no tag")
        assertEquals(QuickAddResult("#Rewe"), task("#Rewe"), "a tag alone is the title")
    }

    @Test
    fun intervalsInAllThreeLanguages() {
        val cases =
            mapOf(
                "Water plants every 3 days" to 3,
                "Blumen gießen alle 3 Tage" to 3,
                "Blomen geten alle 3 Daag" to 3,
                "Clean the fridge every 2 weeks" to 14,
                "Kühlschrank putzen alle 2 Wochen" to 14,
                "Köhlschapp schoonmaken alle 2 Weken" to 14,
                "Feed the cat daily" to 1,
                "Katze füttern täglich" to 1,
                "Katze füttern jeden Tag" to 1,
                "Katt fodern elk Dag" to 1,
                "Hoover weekly" to 7,
                "Staubsaugen jede Woche" to 7,
                "Stoffsugen elk Week" to 7,
                "Bins every other week" to 14,
                "Müll jede zweite Woche" to 14,
            )
        cases.forEach { (text, days) ->
            val result = task(text)
            assertEquals(Recurrence.Floating(days), result.recurrence, text)
            assertEquals(text.substringBefore(result.found.getValue(QuickAddPart.REPEAT)).trim(), result.title, text)
        }
    }

    @Test
    fun weekdays() {
        assertEquals(Recurrence.Weekdays(setOf(DayOfWeek.SATURDAY)), task("Bad putzen jeden Samstag").recurrence)
        assertEquals("Bad putzen", task("Bad putzen jeden Samstag").title)
        assertEquals(Recurrence.Weekdays(setOf(DayOfWeek.SATURDAY)), task("Bad putzen samstags").recurrence)
        assertEquals(Recurrence.Weekdays(setOf(DayOfWeek.SATURDAY)), task("Baad schoonmaken elk Sünnavend").recurrence)
        assertEquals(
            Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)),
            task("Bins out every Mon and Thu").recurrence,
        )
        assertEquals(
            Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)),
            task("Müll jeden Mo und Do").recurrence,
        )
        assertEquals(Recurrence.Weekdays(DayOfWeek.entries.take(5).toSet()), task("Lunch boxes on weekdays").recurrence)
    }

    @Test
    fun aDayWithoutEveryStaysPartOfTheTitle() {
        assertEquals(QuickAddResult("Party Freitag"), task("Party Freitag"))
        assertNull(task("Gift for Mo").recurrence, "a name, not Monday")
        assertNull(task("Pick up Sam").recurrence)
    }

    @Test
    fun ignoredPartsStayLiteral() {
        val result =
            QuickAdd.parse(
                "2 l Milch #Rewe jeden Samstag",
                quantities = true,
                ignore = setOf(QuickAddPart.REPEAT, QuickAddPart.QUANTITY),
            )
        assertEquals("2 l Milch jeden Samstag", result.title)
        assertEquals(listOf("Rewe"), result.tags)
        assertNull(result.recurrence)
        assertNull(result.quantity)
    }

    @Test
    fun allTogether() {
        val result = shop("2 l Milch #Rewe every week")
        assertEquals(QuickAddResult("Milch", "2 l", listOf("Rewe"), Recurrence.Floating(7), result.found), result)
        assertEquals(setOf(QuickAddPart.QUANTITY, QuickAddPart.TAGS, QuickAddPart.REPEAT), result.found.keys)
    }

    @Test
    fun monthsAreCalendarMonths() {
        assertEquals(Recurrence.Floating.months(1), task("Filter wechseln monatlich").recurrence)
        assertEquals(Recurrence.Floating.months(1), task("Pay rent every month").recurrence)
        assertEquals(Recurrence.Floating.months(3), task("Rauchmelder prüfen alle 3 Monate").recurrence)
        assertEquals(Recurrence.Floating.months(1), task("Filter wesseln elk Maand").recurrence)
        assertEquals("Rauchmelder prüfen", task("Rauchmelder prüfen alle 3 Monate").title)
    }
}
