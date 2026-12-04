package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.Effort
import io.github.tfar.tohoop.core.model.GrocerySection
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.QuickAdd
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.Rotation
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.

/** Due bar, turns, effort, prices and sections in the list screen (ADR-0045 to ADR-0052). */
@OptIn(ExperimentalCoroutinesApi::class)
class HouseholdRowsTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private var nextId = 0
    private val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "id${++nextId}" })
    private val commands = session.commands
    private val ticker = MutableStateFlow(clock.now())

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun screen(list: io.github.tfar.tohoop.core.model.ListId) =
        ListDetailViewModel(session, list, ViewPreferences.InMemory(), clock, { TimeZone.UTC }, ticker)

    @Test
    fun choresShowABarAndWhoseTurnItIs() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val bath = commands.tasks.create(home, TaskDraft("Bath"))
            commands.completions.setRecurrence(bath, Recurrence.Floating(4))
            commands.completions.complete(bath, clock.now() - 1.days)
            commands.household.setRotation(bath, Rotation(listOf(UserId("user-1"), UserId("ben"))))
            commands.household.setEffort(bath, Effort.BIG)
            val vm = screen(home)
            advanceUntilIdle()
            val row =
                vm.state.value.sections
                    .flatMap { it.tasks }
                    .single()
            assertEquals(0.25f, row.dueFill, "a quarter of the interval has passed")
            assertEquals(Effort.BIG, row.effort)
            assertEquals(UserId("ben"), row.turn?.id, "the test user did it last, so it is Ben's turn")
        }

    @Test
    fun shoppingListsGroupBySectionAndTotalTheirPrices() =
        runTest(dispatcher) {
            val shop = commands.lists.create(ListDraft("Shop", kind = ListKind.SHOPPING))
            commands.lists.setDefaultSort(shop, SortMode.SECTION)
            commands.quickAdd.add(
                shop,
                listOf("Brot 2,10 €", "Hafermilch 1,29 €", "Geschenk").map { QuickAdd.parse(it, quantities = true) },
            )
            val vm = screen(shop)
            advanceUntilIdle()
            val state = vm.state.value
            assertEquals(
                listOf(
                    SectionTitle.Grocery(GrocerySection.BAKERY),
                    SectionTitle.Grocery(GrocerySection.DAIRY),
                    SectionTitle.Grocery(GrocerySection.OTHER),
                ),
                state.sections.map { it.title },
            )
            assertEquals(339L, state.openTotal)
        }
}
