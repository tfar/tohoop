package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TagDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class ListDetailViewModelTest {
    private class MemoryViewPreferences : ViewPreferences {
        override val flatOverrides = MutableStateFlow<Map<ListId, Boolean>>(emptyMap())

        override suspend fun setFlatOverride(
            list: ListId,
            flat: Boolean?,
        ) {
            flatOverrides.value = if (flat == null) flatOverrides.value - list else flatOverrides.value + (list to flat)
        }
    }

    private val dispatcher = StandardTestDispatcher()
    private var nextId = 0
    private val session =
        inMemorySession(FakeRemoteStore.withRepository(), FakeClock(), dispatcher, { "id${++nextId}" })
    private val preferences = MemoryViewPreferences()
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
        ListDetailViewModel(session, list, preferences).also { advanceUntilIdle() }

    private fun ListDetailUiState.titles() = sections.map { section -> section.title to section.tasks.map { it.title } }

    @Test
    fun treeViewShowsSubListsAndFlatViewShowsTheirTasks() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val kitchen = commands.lists.create(ListDraft("Kitchen"), parent = home)
            commands.tasks.create(home, TaskDraft("Water plants"))
            commands.tasks.create(kitchen, TaskDraft("Clean sink"))
            val viewModel = viewModel(home)
            assertEquals(
                listOf("Kitchen"),
                viewModel.state.value.subLists
                    .map { it.name },
            )
            assertEquals(listOf(SectionTitle.None to listOf("Water plants")), viewModel.state.value.titles())

            viewModel.view.onToggleFlat() // this device only
            advanceUntilIdle()
            val flat = viewModel.state.value
            assertTrue(flat.flat)
            assertEquals(false, flat.sharedFlat)
            assertEquals(emptyList(), flat.subLists)
            assertEquals(
                listOf("Water plants", "Clean sink"),
                flat.sections
                    .single()
                    .tasks
                    .map { it.title },
            )
            assertEquals(
                listOf(null, "Kitchen"),
                flat.sections
                    .single()
                    .tasks
                    .map { it.listName },
            )

            viewModel.view.onShareFlat()
            advanceUntilIdle()
            assertEquals(
                true,
                session.coordinator.view.value.lists
                    .getValue(home)
                    .showFlat,
            )
            assertEquals(emptyMap(), preferences.flatOverrides.value)
            assertTrue(viewModel.state.value.flat)
        }

    @Test
    fun shoppingListGroupsByShopAndShowsDoneLast() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Groceries", kind = ListKind.SHOPPING))
            val bakery = commands.tags.create(TagDraft("Bakery", TagKind.SHOP))
            val market = commands.tags.create(TagDraft("Market", TagKind.SHOP))
            val bread = commands.tasks.create(list, TaskDraft("Bread"))
            val apples = commands.tasks.create(list, TaskDraft("Apples"))
            val salt = commands.tasks.create(list, TaskDraft("Salt"))
            val milk = commands.tasks.create(list, TaskDraft("Milk"))
            commands.tasks.setTagged(bread, bakery, true)
            commands.tasks.setTagged(apples, market, true)
            commands.tasks.setDone(milk, true)
            val viewModel = viewModel(list)
            assertEquals(SortMode.TAG, viewModel.state.value.sortMode)
            assertEquals(
                listOf(
                    SectionTitle.Tag("Bakery") to listOf("Bread"),
                    SectionTitle.Tag("Market") to listOf("Apples"),
                    SectionTitle.NoTag to listOf("Salt"),
                    SectionTitle.Done to listOf("Milk"),
                ),
                viewModel.state.value.titles(),
            )
            assertEquals(1, viewModel.state.value.doneCount)
            val breadRow =
                viewModel.state.value.sections
                    .first()
                    .tasks
                    .single()
            assertEquals(emptyList(), breadRow.tags, "the section header already names the shop")
            salt.let {
                assertTrue(
                    viewModel.state.value.sections
                        .flatMap { s -> s.tasks }
                        .any { row -> row.id == it },
                )
            }
        }

    @Test
    fun tagFilterLimitsTasksAndTagsNewOnes() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Groceries"))
            val bakery = commands.tags.create(TagDraft("Bakery", TagKind.SHOP))
            val bread = commands.tasks.create(list, TaskDraft("Bread"))
            commands.tasks.create(list, TaskDraft("Salt"))
            commands.tasks.setTagged(bread, bakery, true)
            val viewModel = viewModel(list)
            viewModel.view.onFilter(bakery)
            viewModel.tasks.onNewTitleChange("Rolls")
            viewModel.tasks.onAdd()
            advanceUntilIdle()
            assertEquals(
                listOf("Bread", "Rolls"),
                viewModel.state.value.sections
                    .single()
                    .tasks
                    .map { it.title },
            )
            assertEquals("", viewModel.state.value.newTaskTitle)
        }

    @Test
    fun removeDoneDeletesOnlyDoneTasks() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Groceries"))
            val milk = commands.tasks.create(list, TaskDraft("Milk"))
            commands.tasks.create(list, TaskDraft("Salt"))
            commands.tasks.setDone(milk, true)
            val viewModel = viewModel(list)
            viewModel.tasks.onRemoveDone()
            advanceUntilIdle()
            assertEquals(listOf(SectionTitle.None to listOf("Salt")), viewModel.state.value.titles())
        }

    @Test
    fun editorEditsTextAndTags() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Groceries"))
            val milk = commands.tasks.create(list, TaskDraft("Milk"))
            val viewModel = viewModel(list)
            viewModel.tasks.onOpen(milk)
            advanceUntilIdle()
            val editor = checkNotNull(viewModel.state.value.editor)
            viewModel.editor.onDraftChange(editor.draft.copy(quantity = "2 l"))
            viewModel.editor.onNewTagNameChange("Dairy shop")
            viewModel.editor.onCreateTag()
            advanceUntilIdle()
            assertEquals(
                listOf("Dairy shop" to true),
                viewModel.state.value.editor?.tags?.map {
                    it.tag.name to
                        it.selected
                },
            )
            viewModel.editor.onSave()
            advanceUntilIdle()
            assertNull(viewModel.state.value.editor)
            val row =
                viewModel.state.value.sections
                    .single()
                    .tasks
                    .single()
            assertEquals("2 l", row.quantity)
            assertEquals(listOf("Dairy shop"), row.tags.map { it.name })
        }

    @Test
    fun deletedListIsReportedAsMissing() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Old"))
            val viewModel = viewModel(list)
            commands.lists.delete(list)
            advanceUntilIdle()
            assertTrue(viewModel.state.value.missing)
        }
}
