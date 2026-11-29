package io.github.tfar.tohoop.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class SubTasksTest {
    private fun task(
        id: String,
        parent: String? = null,
        list: String = "l",
        sortKey: String = id,
        recurrence: Recurrence? = null,
    ) = Task(
        id = TaskId(id),
        listId = ListId(list),
        title = id,
        notes = "",
        quantity = null,
        sortKey = sortKey,
        recurrence = recurrence,
        done = false,
        tags = emptySet(),
        createdAt = Instant.fromEpochMilliseconds(0),
        parentId = parent?.let(::TaskId),
    )

    private fun resolve(vararg tasks: Task) = SubTasks.resolve(tasks.associateBy { it.id })

    private fun Map<TaskId, Task>.parentOf(id: String) = getValue(TaskId(id)).parentId?.value

    @Test
    fun aValidParentStays() {
        val result = resolve(task("p"), task("c", parent = "p"))
        assertEquals("p", result.parentOf("c"))
        assertNull(result.parentOf("p"))
    }

    @Test
    fun aMissingParentOrOneInAnotherListMeansTopLevel() {
        val result = resolve(task("p", list = "other"), task("c", parent = "p"), task("d", parent = "gone"))
        assertNull(result.parentOf("c"), "the parent is in another list")
        assertNull(result.parentOf("d"), "the parent does not exist")
    }

    @Test
    fun aConcurrentCycleShowsBothTasksAtTopLevel() {
        val result = resolve(task("a", parent = "b"), task("b", parent = "a"))
        assertNull(result.parentOf("a"))
        assertNull(result.parentOf("b"))
    }

    @Test
    fun aChainKeepsOnlyTheLowestLevel() {
        // c under b under a: b has a valid parent, so c shows at top level and b stays under a.
        val result = resolve(task("a"), task("b", parent = "a"), task("c", parent = "b"))
        assertEquals("a", result.parentOf("b"))
        assertNull(result.parentOf("c"))
    }

    @Test
    fun aParentWithAMissingParentKeepsItsChildren() {
        val result = resolve(task("p", parent = "gone"), task("c", parent = "p"))
        assertNull(result.parentOf("p"))
        assertEquals("p", result.parentOf("c"))
    }

    @Test
    fun canNestOnlyOneLevelInTheSameListAndNoRepeatingSubTasks() {
        val parent = task("p")
        val child = task("c", parent = "p")
        val free = task("f")
        val all = listOf(parent, child, free)
        assertTrue(SubTasks.canNest(free, parent, all))
        assertFalse(SubTasks.canNest(parent, free, all), "a task with sub-tasks cannot become one")
        assertFalse(SubTasks.canNest(free, child, all), "a sub-task cannot get sub-tasks")
        assertFalse(SubTasks.canNest(free, free, all))
        assertFalse(SubTasks.canNest(task("x", list = "other"), parent, all))
        assertFalse(SubTasks.canNest(task("r", recurrence = Recurrence.Floating(7)), parent, all))
    }

    @Test
    fun childrenAreInManualOrder() {
        val all = listOf(task("p"), task("b", "p", sortKey = "2"), task("a", "p", sortKey = "1"), task("x"))
        assertEquals(listOf("a", "b"), SubTasks.childrenOf(TaskId("p"), all).map { it.id.value })
    }
}
