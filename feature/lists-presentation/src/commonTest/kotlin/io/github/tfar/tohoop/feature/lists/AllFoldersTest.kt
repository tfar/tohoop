package io.github.tfar.tohoop.feature.lists

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.FolderPattern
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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The merged overview of several shared folders (ADR-0032).
 *
 * Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AllFoldersTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private var nextId = 0
    private val family = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "f${++nextId}" })
    private val flat =
        inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "w${++nextId}" })
            .let { it.copy(account = it.account.copy(localId = "wg")) }
    private val teal = FolderLook(ColorToken("teal"), FolderPattern.SOLID)
    private val orange = FolderLook(ColorToken("orange"), FolderPattern.STRIPES)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.merged(): ListsViewModel =
        ListsViewModel(
            listOf(FolderSource(family, "Familie", teal), FolderSource(flat, "WG", orange)),
            ViewPreferences.InMemory(),
            clock,
            ticker = flowOf(clock.now()),
        ).also { advanceUntilIdle() }

    @Test
    fun rowsOfAllFoldersAreMarkedInFolderOrderAndFavoritesAreMixed() =
        runTest(dispatcher) {
            val shopping = family.commands.lists.create(ListDraft("Einkauf"))
            family.commands.lists.create(ListDraft("Haushalt"))
            val flatShopping = flat.commands.lists.create(ListDraft("Einkauf"))
            flat.commands.lists.create(ListDraft("Putzplan"))
            family.commands.lists.setFavorite(family.account.userId, shopping, true)
            flat.commands.lists.setFavorite(flat.account.userId, flatShopping, true)
            val state = merged().state.value

            assertEquals(
                listOf("Familie" to "Einkauf", "Familie" to "Haushalt", "WG" to "Einkauf", "WG" to "Putzplan"),
                state.tree.map { it.mark?.name to it.name },
            )
            assertEquals(listOf("main", "wg"), state.favorites.map { it.folder }, "both favorites, sorted by name")
            assertEquals(
                orange,
                state.tree
                    .last()
                    .mark
                    ?.look,
            )
            assertEquals(listOf("Familie", "WG"), state.folders.map { it.name })
        }

    @Test
    fun oneFolderHasNoMarks() =
        runTest(dispatcher) {
            family.commands.lists.create(ListDraft("Einkauf"))
            val vm =
                ListsViewModel(
                    listOf(FolderSource(family, "Familie", teal)),
                    ViewPreferences.InMemory(),
                    clock,
                    ticker = flowOf(clock.now()),
                ).also {
                    advanceUntilIdle()
                }
            assertNull(
                vm.state.value.tree
                    .single()
                    .mark,
            )
            assertEquals(emptyList(), vm.state.value.folders)
        }

    @Test
    fun aNewListGoesIntoTheChosenFolder() =
        runTest(dispatcher) {
            val vm = merged()
            vm.events.onCreate(folder = "main")
            vm.events.onSave(ListDraft("Getränke"), folder = "wg")
            advanceUntilIdle()
            assertEquals(
                listOf("Getränke"),
                flat.coordinator.view.value.lists.values
                    .map { it.name },
            )
            assertEquals(
                emptyList(),
                family.coordinator.view.value.lists.values
                    .map { it.name },
            )
        }

    @Test
    fun actionsGoToTheFolderOfTheRowAndMovesStayInTheFolder() =
        runTest(dispatcher) {
            val home = family.commands.lists.create(ListDraft("Haushalt"))
            val chores = flat.commands.lists.create(ListDraft("Putzplan"))
            flat.commands.lists.create(ListDraft("Bad"))
            val vm = merged()

            vm.events.onMove(chores, "wg")
            advanceUntilIdle()
            val move = vm.state.value.dialog as ListsDialog.Move
            assertEquals(listOf("", "Bad"), move.targets.map { it.name }, "only lists of the same folder")

            vm.events.onDismissDialog()
            vm.events.onDelete(home, "main")
            vm.events.onConfirmDelete()
            advanceUntilIdle()
            assertEquals(
                emptyList(),
                family.coordinator.view.value.lists.keys
                    .toList(),
            )
            assertEquals(2, flat.coordinator.view.value.lists.size)
        }
}
