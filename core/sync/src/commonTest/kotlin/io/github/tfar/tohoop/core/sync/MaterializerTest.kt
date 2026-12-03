package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.NotificationSettings
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TagId
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MaterializerTest {
    private val u = user("u")

    private fun set(
        hlc: Hlc,
        entity: EntityRef,
        vararg fields: Pair<String, JsonElement>,
    ) = Op.SetFields(hlc, u, entity, fields.toMap())

    private fun str(value: String) = JsonPrimitive(value)

    private fun list(
        id: String,
        parent: String? = null,
        at: Hlc = hlc(1),
    ) = set(
        at,
        listRef(id),
        Fields.NAME to str(id),
        *(
            parent?.let { arrayOf(Fields.PARENT_ID to str(it)) }
                ?: emptyArray()
        ),
    )

    private fun view(vararg ops: Op) = CrdtState().apply { ops.forEach(::apply) }.materialize()

    @Test
    fun aTaskReadsItsParentTaskAndOlderTasksStayTopLevel() {
        val result =
            view(
                list("l"),
                set(hlc(2), taskRef("p"), Fields.LIST_ID to str("l"), Fields.TITLE to str("Bathroom")),
                set(hlc(3), taskRef("c"), Fields.LIST_ID to str("l"), Fields.PARENT_ID to str("p")),
                set(hlc(4), taskRef("x"), Fields.LIST_ID to str("l"), Fields.PARENT_ID to str("")),
            )
        assertEquals(TaskId("p"), result.tasks.getValue(TaskId("c")).parentId)
        assertNull(result.tasks.getValue(TaskId("p")).parentId, "tasks from before ADR-0022 have no parent")
        assertNull(result.tasks.getValue(TaskId("x")).parentId, "an empty parent means top level")
    }

    @Test
    fun concurrentSubTaskEditsGiveTheSameTreeInAnyOrder() {
        val ops =
            listOf(
                list("l"),
                set(hlc(2), taskRef("a"), Fields.LIST_ID to str("l")),
                set(hlc(3), taskRef("b"), Fields.LIST_ID to str("l")),
                set(hlc(10, node = "dev_a"), taskRef("a"), Fields.PARENT_ID to str("b")),
                set(hlc(11, node = "dev_b"), taskRef("b"), Fields.PARENT_ID to str("a")),
            )
        val forward = view(*ops.toTypedArray()).tasks
        val backward = view(*ops.reversed().toTypedArray()).tasks
        assertEquals(forward, backward)
        assertNull(forward.getValue(TaskId("a")).parentId)
        assertNull(forward.getValue(TaskId("b")).parentId)
    }

    @Test
    fun concurrentMovesIntoCycleIgnoreNewestParentWrite() {
        // a and b start as top-level lists. dev_a moves a under b, dev_b concurrently moves b under a.
        val result =
            view(
                list("a"),
                list("b"),
                set(hlc(10, node = "dev_a"), listRef("a"), Fields.PARENT_ID to str("b")),
                set(hlc(11, node = "dev_b"), listRef("b"), Fields.PARENT_ID to str("a")),
            )
        assertEquals(ListId("b"), result.lists.getValue(ListId("a")).parentId)
        assertNull(result.lists.getValue(ListId("b")).parentId)
    }

    @Test
    fun longerCycleIsBrokenOnce() {
        val result =
            view(
                list("a", parent = "c", at = hlc(5)),
                list("b", parent = "a", at = hlc(6)),
                list("c", parent = "b", at = hlc(7)),
                list("d", parent = "c", at = hlc(8)),
            )
        val parents = result.lists.mapValues { it.value.parentId?.value }.mapKeys { it.key.value }
        assertEquals(mapOf("a" to "c", "b" to "a", "c" to null, "d" to "c"), parents)
    }

    @Test
    fun selfParentAndMissingParentMakeTopLevelList() {
        val result = view(list("a", parent = "a"), list("b", parent = "gone"))
        assertTrue(result.lists.values.all { it.parentId == null })
    }

    @Test
    fun childOfDeletedListBecomesTopLevel() {
        val result = view(list("a"), list("b", parent = "a"), Op.Delete(hlc(9), u, listRef("a")))
        assertEquals(setOf(ListId("b")), result.lists.keys)
        assertNull(result.lists.getValue(ListId("b")).parentId)
    }

    @Test
    fun taskInDeletedListIsHidden() {
        val result =
            view(list("a"), set(hlc(2), taskRef("t"), Fields.LIST_ID to str("a")), Op.Delete(hlc(9), u, listRef("a")))
        assertTrue(result.tasks.isEmpty())
    }

    @Test
    fun typedFieldsAreRead() {
        val result =
            view(
                set(
                    hlc(1),
                    listRef("l"),
                    Fields.NAME to str("Bad"),
                    Fields.KIND to FieldValues.listKind(ListKind.HOUSEHOLD),
                    Fields.DEFAULT_SORT to FieldValues.sortMode(SortMode.MOST_OVERDUE),
                    Fields.SHOW_FLAT to FieldValues.bool(true),
                ),
                set(
                    hlc(2),
                    taskRef("t"),
                    Fields.LIST_ID to str("l"),
                    Fields.RECURRENCE to FieldValues.recurrence(Recurrence.Floating(7)),
                ),
            )
        val list = result.lists.getValue(ListId("l"))
        assertEquals(ListKind.HOUSEHOLD, list.kind)
        assertEquals(SortMode.MOST_OVERDUE, list.defaultSort)
        assertTrue(list.showFlat)
        assertEquals(Recurrence.Floating(7), result.tasks.getValue(TaskId("t")).recurrence)
    }

    @Test
    fun recurrenceKindsRoundTrip() {
        val kinds =
            listOf(
                Recurrence.Floating(3),
                Recurrence.EveryNDays(14, LocalDate(2026, 11, 2)),
                Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)),
            )
        kinds.forEach { assertEquals(it, FieldReader.readRecurrence(FieldValues.recurrence(it))) }
    }

    @Test
    fun monthsAndWeekRhythmsRoundTripAndKeepADayFallback() {
        val kinds =
            listOf(
                Recurrence.Floating.months(2),
                Recurrence.EveryNDays.months(1, LocalDate(2026, 1, 31)),
                Recurrence.Weekdays(setOf(DayOfWeek.MONDAY), weeks = 2, anchor = LocalDate(2026, 11, 30)),
            )
        kinds.forEach { assertEquals(it, FieldReader.readRecurrence(FieldValues.recurrence(it))) }
        // ADR-0042: an older app reads only "days", so a monthly chore repeats about every 30 days.
        val json = FieldValues.recurrence(Recurrence.Floating.months(1)) as kotlinx.serialization.json.JsonObject
        assertEquals("30", json["days"].toString())
        val older =
            buildJsonObject {
                put("kind", "floating")
                put("days", 30)
            }
        assertEquals(Recurrence.Floating(30), FieldReader.readRecurrence(older))
    }

    @Test
    fun malformedRemoteValuesFallBackToDefaults() {
        val badRecurrence =
            buildJsonObject {
                put("kind", "floating")
                put("days", 0)
            }
        val result =
            view(
                set(
                    hlc(1),
                    listRef("l"),
                    Fields.NAME to JsonPrimitive(42),
                    Fields.KIND to str("garage"),
                    Fields.SHOW_FLAT to str("yes"),
                ),
                set(hlc(2), taskRef("t"), Fields.LIST_ID to str("l"), Fields.RECURRENCE to badRecurrence),
            )
        val list = result.lists.getValue(ListId("l"))
        assertEquals("", list.name)
        assertEquals(ListKind.PLAIN, list.kind)
        assertEquals(false, list.showFlat)
        assertNull(result.tasks.getValue(TaskId("t")).recurrence)
    }

    @Test
    fun favoritesSkipDeletedLists() {
        val result =
            view(
                list("a"),
                list("b"),
                Op.AddToSet(hlc(3), u, userRef("u"), Fields.FAVORITES, "a"),
                Op.AddToSet(hlc(4), u, userRef("u"), Fields.FAVORITES, "b"),
                Op.Delete(hlc(5), u, listRef("b")),
            )
        assertEquals(mapOf(UserId("u") to setOf(ListId("a"))), result.favorites)
    }

    @Test
    fun deletedTagsAreNotShownOnTasks() {
        val result =
            view(
                list("l"),
                set(hlc(2), taskRef("t"), Fields.LIST_ID to str("l")),
                set(hlc(3), EntityRef(EntityType.TAG, "shop"), Fields.NAME to str("Shop")),
                set(hlc(3), EntityRef(EntityType.TAG, "gone"), Fields.NAME to str("Gone")),
                Op.AddToSet(hlc(4), u, taskRef("t"), Fields.TAGS, "shop"),
                Op.AddToSet(hlc(5), u, taskRef("t"), Fields.TAGS, "gone"),
                Op.AddToSet(hlc(6), u, taskRef("t"), Fields.TAGS, "never-created"),
                Op.Delete(hlc(7), u, EntityRef(EntityType.TAG, "gone")),
            )
        assertEquals(setOf(TagId("shop")), result.tasks.getValue(TaskId("t")).tags)
    }

    @Test
    fun notificationSettingsAreReadWithSafeDefaults() {
        val result =
            view(
                list("bath"),
                list("gone"),
                set(hlc(2), listRef("bath"), Fields.NOTIFY to JsonPrimitive(true)),
                set(
                    hlc(3),
                    userRef("u"),
                    Fields.NOTIFY_TIME to str("07:30"),
                    Fields.DISMISSED_SUMMARY to str("2026-11-28"),
                    Fields.notifyOverride("bath") to str("off"),
                    Fields.notifyOverride("gone") to str("on"),
                ),
                set(
                    hlc(4),
                    userRef("v"),
                    Fields.NOTIFY_TIME to str("not a time"),
                    Fields.notifyOverride("bath") to str("maybe"),
                ),
                Op.Delete(hlc(5), u, listRef("gone")),
            )
        assertTrue(result.lists.getValue(ListId("bath")).notify)
        assertEquals(
            NotificationSettings(LocalTime(7, 30), mapOf(ListId("bath") to false), LocalDate(2026, 11, 28)),
            result.notificationSettings.getValue(UserId("u")),
        )
        assertEquals(NotificationSettings(), result.notificationSettings.getValue(UserId("v")))
    }
}
