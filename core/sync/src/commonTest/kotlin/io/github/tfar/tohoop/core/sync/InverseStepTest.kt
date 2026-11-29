package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.testing.FakeClock
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class InverseStepTest {
    private val clock = FakeClock()
    private val alice = Replica(device("dev_a"), user("alice"), clock)
    private val ben = Replica(device("dev_b"), user("ben"), clock)
    private val task = taskRef("t1")

    /**
     * The visible content, without times and history: undo restores content, not clocks. A
     * revoked completion comes back as a new completion at the same time, so ids do not count.
     */
    private fun Replica.content() =
        state.materialize().let { view ->
            listOf(view.lists, view.tasks, view.tags, view.completions.map { Triple(it.taskId, it.userId, it.at) })
        }

    private fun Replica.undoes(change: Replica.() -> Unit) {
        val before = content()
        clock.now += 1.seconds
        val (_, steps) = captureInverse(change)
        assertTrue(content() != before, "the change changed something")
        clock.now += 1.seconds
        applyInverse(steps)
        assertEquals(before, content())
    }

    private fun Replica.setUp() {
        setFields(listRef("l1"), mapOf(Fields.NAME to JsonPrimitive("Shop")))
        setFields(task, mapOf(Fields.LIST_ID to JsonPrimitive("l1"), Fields.TITLE to JsonPrimitive("Milk")))
        setFields(EntityRef(EntityType.TAG, "g1"), mapOf(Fields.NAME to JsonPrimitive("Bakery")))
    }

    @Test
    fun undoRestoresFieldsThatHadValuesAndThatHadNone() {
        alice.setUp()
        alice.undoes {
            setFields(task, mapOf(Fields.TITLE to JsonPrimitive("Oat milk"), Fields.QUANTITY to JsonPrimitive("2 l")))
        }
    }

    @Test
    fun undoOfACreationDeletesTheEntity() {
        alice.setUp()
        alice.undoes {
            setFields(
                taskRef("t2"),
                mapOf(Fields.LIST_ID to JsonPrimitive("l1"), Fields.TITLE to JsonPrimitive("Eggs")),
            )
            addToSet(taskRef("t2"), Fields.TAGS, "g1")
        }
    }

    @Test
    fun undoOfTagsAndCompletions() {
        alice.setUp()
        alice.undoes { addToSet(task, Fields.TAGS, "g1") }
        alice.addToSet(task, Fields.TAGS, "g1")
        alice.undoes { removeFromSet(task, Fields.TAGS, "g1") }
        alice.undoes { complete(TaskId("t1")) }
        val done = alice.complete(TaskId("t1"))
        alice.undoes { revoke(done.completionId) }
    }

    @Test
    fun undoingMyTagAddKeepsAConcurrentAddByAnotherPerson() {
        alice.setUp()
        alice.pendingOps.forEach(ben.state::apply)
        val (_, steps) = alice.captureInverse { addToSet(task, Fields.TAGS, "g1") }
        val bensAdd = ben.addToSet(task, Fields.TAGS, "g1")
        alice.state.apply(bensAdd)
        alice.applyInverse(steps)
        val tags =
            alice.state
                .materialize()
                .tasks
                .getValue(TaskId("t1"))
                .tags
        assertEquals(setOf("g1"), tags.map { it.value }.toSet(), "Ben's add survives")
    }

    @Test
    fun deletesHaveNoInverse() {
        alice.setUp()
        val (_, steps) = alice.captureInverse { delete(task) }
        assertEquals(emptyList(), steps)
    }
}
