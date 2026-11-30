package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.TaskId
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/** ADR-0028: only the newest write of each field goes up; the merged state stays the same. */
class OutboxMergeTest {
    private val u = user("u")

    private fun set(
        wall: Long,
        entity: EntityRef,
        vararg fields: Pair<String, String>,
    ) = Op.SetFields(hlc(wall), u, entity, fields.associate { (k, v) -> k to (JsonPrimitive(v) as JsonElement) })

    @Test
    fun dropsOverwrittenFieldsAndEmptyOperationsButKeepsTheFirst() {
        val a = taskRef("a")
        val ops =
            listOf(
                // The first operation sets the creation time: it stays whole.
                set(1, a, Fields.TITLE to "Milk", Fields.LIST_ID to "l", Fields.SORT_KEY to "m"),
                set(2, a, Fields.SORT_KEY to "n", Fields.NOTES to "2 l"),
                set(3, a, Fields.SORT_KEY to "o"),
                set(4, a, Fields.TITLE to "Oat milk"),
                set(5, a, Fields.SORT_KEY to "p"),
            )
        assertEquals(
            listOf(
                set(1, a, Fields.TITLE to "Milk", Fields.LIST_ID to "l", Fields.SORT_KEY to "m"),
                set(2, a, Fields.NOTES to "2 l"),
                set(4, a, Fields.TITLE to "Oat milk"),
                set(5, a, Fields.SORT_KEY to "p"),
            ),
            OutboxMerge.merge(ops),
        )
    }

    @Test
    fun keepsOtherEntitiesAndOtherOperationKinds() {
        val a = taskRef("a")
        val b = taskRef("b")
        val add = Op.AddToSet(hlc(2), u, a, Fields.TAGS, "t1")
        val complete = Op.Complete(hlc(3), u, TaskId("a"), Instant.fromEpochMilliseconds(3))
        val delete = Op.Delete(hlc(5), u, b)
        val ops =
            listOf(
                set(1, a, Fields.DONE to "x"),
                add,
                complete,
                set(4, b, Fields.DONE to "y"),
                delete,
                set(6, a, Fields.DONE to "w"),
                set(7, a, Fields.DONE to "z"),
            )
        assertEquals(
            listOf(
                set(1, a, Fields.DONE to "x"),
                add,
                complete,
                set(4, b, Fields.DONE to "y"),
                delete,
                set(
                    7,
                    a,
                    Fields.DONE to "z",
                ),
            ),
            OutboxMerge.merge(ops),
            "only the done write at 6 goes: 7 overwrites it",
        )
    }

    @Test
    fun theMergedOperationsGiveTheSameStateAsAll() {
        val a = taskRef("a")
        val b = taskRef("b")
        val ops =
            (1L..40L).map { wall ->
                val entity = if (wall % 3 == 0L) b else a
                val field = listOf(Fields.TITLE, Fields.NOTES, Fields.SORT_KEY)[(wall % 3).toInt()]
                set(wall, entity, field to "v$wall")
            }
        val all = CrdtState().apply { ops.forEach(::apply) }.materialize()
        val merged = CrdtState().apply { OutboxMerge.merge(ops).forEach(::apply) }.materialize()
        assertEquals(all.tasks, merged.tasks)
        assertEquals(OutboxMerge.merge(ops), OutboxMerge.merge(ops), "deterministic: a retry has the same bytes")
    }
}
