package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.TaskId
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class CrdtStateTest {
    private val u = user("u")

    private fun set(
        hlc: Hlc,
        entity: EntityRef,
        vararg fields: Pair<String, String>,
    ) = Op.SetFields(hlc, u, entity, fields.associate { it.first to JsonPrimitive(it.second) })

    private fun state(vararg ops: Op) = CrdtState().apply { ops.forEach(::apply) }

    private fun withList(vararg ops: Op) = state(set(hlc(1), listRef("l"), Fields.NAME to "List"), *ops)

    @Test
    fun lastWriterWinsPerField() {
        val view =
            state(
                set(hlc(10, node = "dev_b"), listRef("l"), Fields.NAME to "New", Fields.EMOJI to "🧹"),
                set(hlc(5, node = "dev_a"), listRef("l"), Fields.NAME to "Old"),
                set(hlc(7, node = "dev_a"), listRef("l"), Fields.SORT_KEY to "m"),
            ).materialize()
        val list = view.lists.getValue(ListId("l"))
        assertEquals("New", list.name)
        assertEquals("🧹", list.emoji)
        assertEquals("m", list.sortKey) // an older op still wins for a field nobody else wrote
    }

    @Test
    fun equalWallTimeOrdersByCounterThenDevice() {
        val view =
            state(
                set(hlc(5, 0, "dev_z"), listRef("l"), Fields.NAME to "Z"),
                set(hlc(5, 1, "dev_a"), listRef("l"), Fields.NAME to "A1"),
                set(hlc(5, 1, "dev_b"), listRef("l"), Fields.NAME to "B1"),
            ).materialize()
        assertEquals("B1", view.lists.getValue(ListId("l")).name)
    }

    @Test
    fun deleteHidesEntityAndLaterSetDoesNotRevive() {
        val view =
            withList(
                Op.Delete(hlc(5), u, listRef("l")),
                set(hlc(3), listRef("l"), Fields.NAME to "Renamed"),
            ).materialize()
        assertTrue(view.lists.isEmpty())
    }

    @Test
    fun concurrentAddWinsOverRemove() {
        val task = taskRef("t")
        val ops =
            arrayOf(
                set(hlc(2), task, Fields.LIST_ID to "l"),
                // Tasks show only tags that exist as entities.
                set(hlc(2), EntityRef(EntityType.TAG, "shop"), Fields.NAME to "Shop"),
                Op.AddToSet(hlc(3, node = "dev_a"), u, task, Fields.TAGS, "shop"),
                // dev_b saw only the first add and removed it; dev_c added the same tag concurrently.
                Op.RemoveFromSet(hlc(5, node = "dev_b"), u, task, Fields.TAGS, "shop", setOf(hlc(3, node = "dev_a"))),
                Op.AddToSet(hlc(4, node = "dev_c"), u, task, Fields.TAGS, "shop"),
            )
        assertEquals(
            setOf("shop"),
            withList(*ops)
                .materialize()
                .tasks
                .getValue(TaskId("t"))
                .tags
                .map { it.value }
                .toSet(),
        )
    }

    @Test
    fun removeBeforeItsAddStillRemoves() {
        val task = taskRef("t")
        val add = Op.AddToSet(hlc(3), u, task, Fields.TAGS, "shop")
        val remove = Op.RemoveFromSet(hlc(5, node = "dev_b"), u, task, Fields.TAGS, "shop", setOf(add.hlc))
        val view = withList(set(hlc(2), task, Fields.LIST_ID to "l"), remove, add).materialize()
        assertTrue(
            view.tasks
                .getValue(TaskId("t"))
                .tags
                .isEmpty(),
        )
    }

    @Test
    fun revokeWinsEvenBeforeItsCompletion() {
        val complete = Op.Complete(hlc(3), u, TaskId("t"), Instant.parse("2026-11-28T10:00:00Z"))
        val view =
            withList(
                set(hlc(2), taskRef("t"), Fields.LIST_ID to "l"),
                Op.Revoke(hlc(4), u, complete.completionId),
                complete,
            ).materialize()
        assertTrue(view.completions.isEmpty())
    }

    @Test
    fun applyingTwiceChangesNothing() {
        val ops =
            listOf(
                set(hlc(1), listRef("l"), Fields.NAME to "A"),
                Op.AddToSet(hlc(2), u, userRef("u"), Fields.FAVORITES, "l"),
                Op.Complete(hlc(3), u, TaskId("t"), Instant.parse("2026-11-28T10:00:00Z")),
                Op.Revoke(hlc(4), u, CompletionId("x")),
            )
        val once = state(*ops.toTypedArray())
        val twice = state(*(ops + ops).toTypedArray())
        assertEquals(once.canonicalDump(), twice.canonicalDump())
    }

    @Test
    fun creationTimeIsOldestOperation() {
        val view =
            withList(
                set(hlc(9_000), taskRef("t"), Fields.TITLE to "late edit"),
                set(hlc(4_000), taskRef("t"), Fields.LIST_ID to "l"),
            ).materialize()
        assertEquals(Instant.fromEpochMilliseconds(4_000), view.tasks.getValue(TaskId("t")).createdAt)
    }
}
