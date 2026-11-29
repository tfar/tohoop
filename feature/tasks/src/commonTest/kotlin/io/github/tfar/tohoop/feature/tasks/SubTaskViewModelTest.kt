package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TagDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant

/**
 * Sub-tasks, row actions and "Move to…" on the list screen (ADR-0022).
 *
 * Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SubTaskViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var nextId = 0
    private val clock = FakeClock(Instant.parse("2026-11-28T10:00:00Z"))
    private val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "id${++nextId}" })
    private val preferences = ViewPreferences.InMemory()
    private val commands = session.commands

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(list: ListId): ListDetailViewModel =
        ListDetailViewModel(session, list, preferences, clock, { TimeZone.UTC }, flowOf(clock.now))
            .also { advanceUntilIdle() }

    /** Rows of all sections; sub-tasks start with "-". */
    private fun ListDetailUiState.rows() =
        sections.flatMap { s ->
            s.tasks.map {
                (if (it.indented) "-" else "") +
                    it.title
            }
        }

    private fun ListDetailUiState.row(title: String) = sections.flatMap { it.tasks }.first { it.title == title }

    @Test
    fun subTasksFollowTheirParentWithProgressAndCollapse() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val bath = commands.tasks.create(home, TaskDraft("Bath"))
            val sink = assertNotNull(commands.taskTree.addSubTask(bath, TaskDraft("Sink")))
            commands.taskTree.addSubTask(bath, TaskDraft("Floor"))
            commands.tasks.create(home, TaskDraft("Kitchen"))
            commands.tasks.setDone(sink, true)
            val vm = viewModel(home)
            assertEquals(listOf("Bath", "-Sink", "-Floor", "Kitchen"), vm.state.value.rows())
            assertEquals(
                SubTaskProgress(done = 1, total = 2),
                vm.state.value
                    .row("Bath")
                    .subTasks,
            )

            vm.tree.onToggleSubTasks(bath)
            advanceUntilIdle()
            assertEquals(listOf("Bath", "Kitchen"), vm.state.value.rows(), "collapsed on this device")
            assertEquals(
                true,
                vm.state.value
                    .row("Bath")
                    .collapsed,
            )
        }

    @Test
    fun sortModesOrderOnlyTopLevelTasks() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val zoo = commands.tasks.create(home, TaskDraft("Zoo"))
            commands.taskTree.addSubTask(zoo, TaskDraft("Tickets"))
            commands.taskTree.addSubTask(zoo, TaskDraft("Bag"))
            commands.tasks.create(home, TaskDraft("Apples"))
            commands.lists.setDefaultSort(home, SortMode.ALPHABETICAL)
            val vm = viewModel(home)
            assertEquals(listOf("Apples", "Zoo", "-Tickets", "-Bag"), vm.state.value.rows())
        }

    @Test
    fun hideDoneHidesDoneSubTasksAndKeepsADoneParentWithOpenOnes() =
        runTest(dispatcher) {
            val shop = commands.lists.create(ListDraft("Shop"))
            val tacos = commands.tasks.create(shop, TaskDraft("Tacos"))
            val salsa = assertNotNull(commands.taskTree.addSubTask(tacos, TaskDraft("Salsa")))
            commands.taskTree.addSubTask(tacos, TaskDraft("Shells"))
            val milk = commands.tasks.create(shop, TaskDraft("Milk"))
            listOf(tacos, salsa, milk).forEach { commands.tasks.setDone(it, true) }
            commands.lists.setHideDone(shop, true)
            val vm = viewModel(shop)
            assertEquals(listOf("Tacos", "-Shells"), vm.state.value.rows())
            assertEquals(2, vm.state.value.hiddenCount, "Salsa and Milk")
        }

    @Test
    fun aTagFilterShowsMatchingSubTasksWithTheirParent() =
        runTest(dispatcher) {
            val shop = commands.lists.create(ListDraft("Shop"))
            val tacos = commands.tasks.create(shop, TaskDraft("Tacos"))
            val salsa = assertNotNull(commands.taskTree.addSubTask(tacos, TaskDraft("Salsa")))
            val market = commands.tags.create(TagDraft("Market"))
            commands.tasks.setTagged(salsa, market, true)
            val vm = viewModel(shop)
            vm.view.onFilter(market)
            advanceUntilIdle()
            val row = vm.state.value.row("Salsa")
            assertEquals(listOf("Salsa"), vm.state.value.rows())
            assertEquals("Tacos", row.parentTitle)
        }

    @Test
    fun rowActionsNestUnnestAndMoveAmongSiblings() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val bath = commands.tasks.create(home, TaskDraft("Bath"))
            commands.tasks.create(home, TaskDraft("Sink"))
            val weekly = commands.tasks.create(home, TaskDraft("Bins"))
            commands.completions.setRecurrence(weekly, Recurrence.Floating(7))
            val vm = viewModel(home)
            assertNull(
                vm.state.value
                    .row("Bath")
                    .nestTarget,
                "nothing above the first task",
            )
            assertEquals(
                bath,
                vm.state.value
                    .row("Sink")
                    .nestTarget,
            )

            vm.tree.onNest(vm.state.value.row("Sink"))
            advanceUntilIdle()
            assertEquals(listOf("Bath", "-Sink", "Bins"), vm.state.value.rows())
            assertNull(
                vm.state.value
                    .row("Bins")
                    .nestTarget,
                "a repeating task cannot become a sub-task",
            )

            vm.tree.onMoveUp(vm.state.value.row("Bins"))
            advanceUntilIdle()
            assertEquals(listOf("Bins", "Bath", "-Sink"), vm.state.value.rows(), "a top-level task skips sub-tasks")

            vm.tree.onUnnest(vm.state.value.row("Sink"))
            advanceUntilIdle()
            assertEquals(listOf("Bins", "Bath", "Sink"), vm.state.value.rows())
        }

    @Test
    fun moveToAnotherListRemembersRecentTargets() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val garden = commands.lists.create(ListDraft("Garden"))
            commands.lists.create(ListDraft("Shed"), parent = garden)
            val hose = commands.tasks.create(home, TaskDraft("Hose"))
            val vm = viewModel(home)
            vm.move.onOpen(hose)
            advanceUntilIdle()
            val move = assertNotNull(vm.state.value.move)
            assertEquals(listOf("Home" to 0, "Garden" to 0, "Shed" to 1), move.targets.map { it.name to it.depth })
            assertEquals(listOf(true, false, false), move.targets.map { it.current }, "the task's list is current")

            vm.move.onPick(garden)
            advanceUntilIdle()
            assertNull(vm.state.value.move)
            assertEquals(emptyList(), vm.state.value.rows())
            assertEquals(
                garden,
                session.coordinator.view.value.tasks[hose]
                    ?.listId,
            )
            assertEquals(listOf(garden), preferences.recentMoveTargets.value)
        }

    @Test
    fun theEditorListsSubTasksAndAddsOne() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val bath = commands.tasks.create(home, TaskDraft("Bath"))
            val vm = viewModel(home)
            vm.tasks.onOpen(bath)
            vm.tree.onNewSubTaskTitleChange(" Mirror ")
            vm.tree.onAddSubTask()
            advanceUntilIdle()
            val editor = assertNotNull(vm.state.value.editor)
            assertEquals(listOf("Mirror"), editor.subTasks?.map { it.title })
            assertEquals("", editor.newSubTaskTitle)

            val mirror = TaskId(requireNotNull(editor.subTasks).single().id.value)
            vm.tasks.onOpen(mirror)
            advanceUntilIdle()
            val sub = assertNotNull(vm.state.value.editor)
            assertNull(sub.subTasks, "a sub-task cannot have sub-tasks")
            assertEquals("Bath", sub.parentTitle)
        }
}
