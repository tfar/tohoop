package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.TaskChangeKind
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.testing.FakeClock
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class TaskHistoryTest {
    private val clock = FakeClock(Instant.parse("2026-11-29T10:00:00Z"))
    private val alice = Replica(device("dev_a"), user("alice"), clock)
    private val task = taskRef("t1")

    private fun Replica.createTask() =
        setFields(task, mapOf(Fields.LIST_ID to JsonPrimitive("l1"), Fields.TITLE to JsonPrimitive("Milk")))

    @Test
    fun recordsCreationEditsTagsAndDone() {
        alice.setFields(listRef("l1"), mapOf(Fields.NAME to JsonPrimitive("Shop")))
        alice.createTask()
        clock.now += 1.minutes
        alice.setFields(task, mapOf(Fields.TITLE to JsonPrimitive("Oat milk"), Fields.QUANTITY to JsonPrimitive("2")))
        clock.now += 1.minutes
        alice.addToSet(task, Fields.TAGS, "tag1")
        clock.now += 1.minutes
        alice.setFields(task, mapOf(Fields.DONE to JsonPrimitive(true)))

        val view = alice.state.materialize()
        val history = view.taskHistory.getValue(TaskId("t1"))
        assertEquals(
            listOf(
                listOf(TaskChangeKind.DONE),
                listOf(TaskChangeKind.TAG_ADDED),
                listOf(TaskChangeKind.TITLE, TaskChangeKind.QUANTITY),
                listOf(TaskChangeKind.CREATED),
            ),
            history.map { it.kinds },
        )
        assertEquals("Oat milk", history[2].title)
        assertEquals(user("alice"), history.first().author)

        val times = view.taskTimes.getValue(TaskId("t1"))
        assertEquals(Instant.parse("2026-11-29T10:00:00Z"), times.created.at)
        assertEquals(Instant.parse("2026-11-29T10:03:00Z"), times.done?.at)
        assertEquals(device("dev_a"), times.changed.device)
    }

    @Test
    fun keepsTheNewestFiftyChanges() {
        alice.createTask()
        repeat(60) {
            clock.now += 1.minutes
            alice.setFields(task, mapOf(Fields.NOTES to JsonPrimitive("note $it")))
        }
        val history =
            alice.state.history
                .all()
                .getValue("t1")
        assertEquals(TaskHistory.MAX_PER_TASK, history.size)
        assertEquals("note 59", (history.first().changes[Fields.NOTES] as JsonPrimitive).content)
    }

    @Test
    fun aSnapshotCarriesTheHistoryToANewDevice() {
        alice.createTask()
        clock.now += 1.minutes
        alice.setFields(task, mapOf(Fields.NOTES to JsonPrimitive("fresh")))
        val snapshot =
            alice.state.export(
                Hlc(clock.now.toEpochMilliseconds(), 0, device("dev_a")),
                emptyMap(),
                foldBefore = clock.now - 90.days,
                gcBefore = clock.now - 400.days,
            )
        val decoded = checkNotNull(SnapshotCodec.decode(SnapshotCodec.encode(snapshot)))
        val fresh = CrdtState().apply { merge(decoded) }
        assertEquals(alice.state.history.all(), fresh.history.all())
    }

    @Test
    fun aSnapshotWithoutHistoryStillMerges() {
        alice.createTask()
        val text =
            """{"formatVersion":1,"id":"${Hlc(1, 0, device("dev_b")).encode()}","createdBy":"dev_b","frontier":{}}"""
        val old = checkNotNull(SnapshotCodec.decodeText(text)) { "a 0.2.0 snapshot has no history key" }
        alice.state.merge(old)
        assertEquals(
            1,
            alice.state.history
                .all()
                .getValue("t1")
                .size,
        )
    }

    @Test
    fun historyIgnoresOtherEntitiesAndCompletions() {
        alice.setFields(listRef("l1"), mapOf(Fields.NAME to JsonPrimitive("Shop")))
        alice.complete(TaskId("t1"))
        assertNull(alice.state.history.all()["l1"])
        assertEquals(emptyMap(), alice.state.history.all())
    }
}
