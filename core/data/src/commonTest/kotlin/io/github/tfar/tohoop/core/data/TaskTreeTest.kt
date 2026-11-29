package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sub-tasks and moves between lists (ADR-0022). */
class TaskTreeTest {
    private val clock = FakeClock()
    private var nextId = 0

    private fun TestScope.session() =
        inMemorySession(
            FakeRemoteStore.withRepository(),
            clock,
            StandardTestDispatcher(testScheduler),
            { "id${++nextId}" },
        )

    private fun SessionState.Connected.task(id: TaskId) = coordinator.view.value.tasks[id]

    /** Titles in display order: each top-level task, then its sub-tasks indented with "-". */
    private fun SessionState.Connected.tree(list: ListId): List<String> {
        val tasks =
            coordinator.view.value.tasks.values
                .filter { it.listId == list }
                .sortedWith(compareBy({ it.sortKey }, { it.id.value }))
        return tasks.filter { it.parentId == null }.flatMap { top ->
            listOf(top.title) + tasks.filter { it.parentId == top.id }.map { "-" + it.title }
        }
    }

    @Test
    fun addNestUnnestAndUndo() =
        runTest {
            val s = session()
            val c = s.commands
            val list = c.lists.create(ListDraft("Home"))
            val bath = c.tasks.create(list, TaskDraft("Bath"))
            val kitchen = c.tasks.create(list, TaskDraft("Kitchen"))
            val sink = assertNotNull(c.taskTree.addSubTask(bath, TaskDraft("Sink")))
            assertEquals(listOf("Bath", "-Sink", "Kitchen"), s.tree(list))

            assertEquals(PlaceResult.DONE, c.taskTree.nest(kitchen, bath))
            assertEquals(listOf("Bath", "-Sink", "-Kitchen"), s.tree(list))

            assertEquals(PlaceResult.DONE, c.taskTree.unnest(sink))
            assertEquals(listOf("Bath", "-Kitchen", "Sink"), s.tree(list), "out of a sub-task: right after the parent")

            s.coordinator.undo()
            assertEquals(listOf("Bath", "-Sink", "-Kitchen"), s.tree(list), "undo puts it back")
        }

    @Test
    fun onlyOneLevelAndNoRepeatingSubTasks() =
        runTest {
            val s = session()
            val c = s.commands
            val list = c.lists.create(ListDraft("Home"))
            val bath = c.tasks.create(list, TaskDraft("Bath"))
            val sink = assertNotNull(c.taskTree.addSubTask(bath, TaskDraft("Sink")))
            val weekly = c.tasks.create(list, TaskDraft("Bins"))
            c.completions.setRecurrence(weekly, Recurrence.Floating(7))

            assertNull(c.taskTree.addSubTask(sink, TaskDraft("Tap")), "a sub-task cannot get sub-tasks")
            assertEquals(PlaceResult.NOT_ALLOWED, c.taskTree.nest(bath, weekly), "a parent cannot become a sub-task")
            assertEquals(PlaceResult.NOT_ALLOWED, c.taskTree.nest(weekly, bath), "a repeating task cannot")
            assertEquals(PlaceResult.NOT_FOUND, c.taskTree.unnest(bath), "a top-level task has no parent")
        }

    @Test
    fun moveToAnotherListTakesTheSubTasksAlong() =
        runTest {
            val s = session()
            val c = s.commands
            val home = c.lists.create(ListDraft("Home"))
            val garden = c.lists.create(ListDraft("Garden"))
            val shed = c.tasks.create(home, TaskDraft("Shed"))
            c.taskTree.addSubTask(shed, TaskDraft("Paint"))
            val hose = assertNotNull(c.taskTree.addSubTask(shed, TaskDraft("Hose")))
            c.tasks.create(garden, TaskDraft("Mow"))

            assertEquals(PlaceResult.DONE, c.taskTree.moveToList(shed, garden))
            assertEquals(emptyList(), s.tree(home))
            assertEquals(listOf("Mow", "Shed", "-Paint", "-Hose"), s.tree(garden))

            assertEquals(PlaceResult.DONE, c.taskTree.moveToList(hose, home))
            assertEquals(listOf("Hose"), s.tree(home), "a moved sub-task is top level in the new list")

            s.coordinator.undo()
            s.coordinator.undo()
            assertEquals(listOf("Shed", "-Paint", "-Hose"), s.tree(home), "two undos restore the start")
        }

    @Test
    fun deletingAParentDeletesItsSubTasksAndOneUndoRestoresThem() =
        runTest {
            val s = session()
            val c = s.commands
            val list = c.lists.create(ListDraft("Home"))
            val bath = c.tasks.create(list, TaskDraft("Bath"))
            c.taskTree.addSubTask(bath, TaskDraft("Sink"))
            c.tasks.delete(bath)
            assertEquals(emptyList(), s.tree(list))
            s.coordinator.undo()
            assertEquals(listOf("Bath", "-Sink"), s.tree(list))
        }

    @Test
    fun removeDoneKeepsADoneParentWithOpenSubTasks() =
        runTest {
            val s = session()
            val c = s.commands
            val list = c.lists.create(ListDraft("Shop"))
            val tacos = c.tasks.create(list, TaskDraft("Tacos"))
            val salsa = assertNotNull(c.taskTree.addSubTask(tacos, TaskDraft("Salsa")))
            c.taskTree.addSubTask(tacos, TaskDraft("Shells"))
            val milk = c.tasks.create(list, TaskDraft("Milk"))
            listOf(tacos, salsa, milk).forEach { c.tasks.setDone(it, true) }

            c.tasks.deleteDone(setOf(list))
            assertEquals(listOf("Tacos", "-Shells"), s.tree(list), "Shells is open, so Tacos stays")
        }

    @Test
    fun doneIsIndependentAndARepeatingParentResetsItsChecklist() =
        runTest {
            val s = session()
            val c = s.commands
            val list = c.lists.create(ListDraft("Home"))
            val once = c.tasks.create(list, TaskDraft("Party"))
            val cake = assertNotNull(c.taskTree.addSubTask(once, TaskDraft("Cake")))
            c.tasks.setDone(once, true)
            assertEquals(false, s.task(cake)?.done, "a done parent leaves its sub-tasks open")

            val bath = c.tasks.create(list, TaskDraft("Bath"))
            c.completions.setRecurrence(bath, Recurrence.Floating(7))
            val sink = assertNotNull(c.taskTree.addSubTask(bath, TaskDraft("Sink")))
            val floor = assertNotNull(c.taskTree.addSubTask(bath, TaskDraft("Floor")))
            c.tasks.setDone(sink, true)
            c.tasks.setDone(floor, true)

            c.completions.complete(bath)
            assertEquals(listOf(false, false), listOf(sink, floor).map { s.task(it)?.done }, "the checklist resets")
            s.coordinator.undo()
            assertEquals(listOf(true, true), listOf(sink, floor).map { s.task(it)?.done }, "undo restores it")
            assertTrue(
                s.coordinator.view.value.completions
                    .none { it.taskId == bath },
            )
        }

    @Test
    fun dragReorderStaysAmongSiblings() =
        runTest {
            val s = session()
            val c = s.commands
            val list = c.lists.create(ListDraft("Home"))
            val bath = c.tasks.create(list, TaskDraft("Bath"))
            val sink = assertNotNull(c.taskTree.addSubTask(bath, TaskDraft("Sink")))
            val floor = assertNotNull(c.taskTree.addSubTask(bath, TaskDraft("Floor")))
            c.tasks.create(list, TaskDraft("Kitchen"))
            c.tasks.move(floor, previous = null, next = sink)
            assertEquals(listOf("Bath", "-Floor", "-Sink", "Kitchen"), s.tree(list))
        }
}
