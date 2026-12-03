package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.QuickAddPart
import io.github.tfar.tohoop.core.model.Recurrence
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
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/**
 * Quick add in the list screen and for shared text (ADR-0030).
 *
 * Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QuickAddTest {
    private val dispatcher = StandardTestDispatcher()
    private var nextId = 0
    private val clock = FakeClock(Instant.parse("2026-11-30T10:00:00Z"))
    private val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "id${++nextId}" })
    private val commands = session.commands

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun TestScope.screen(kind: ListKind): ListDetailViewModel {
        val list = commands.lists.create(ListDraft("List", kind = kind))
        return ListDetailViewModel(
            session,
            list,
            ViewPreferences.InMemory(),
            clock,
            { TimeZone.UTC },
            flowOf(clock.now),
        ).also { advanceUntilIdle() }
    }

    private fun TestScope.type(
        vm: ListDetailViewModel,
        text: String,
    ) {
        vm.tasks.onNewTitleChange(text)
        advanceUntilIdle()
    }

    private fun task(title: String) =
        session.coordinator.view.value.tasks.values
            .single { it.title == title }

    @Test
    fun theChipsShowWhatIsFoundAndAddUsesIt() =
        runTest(dispatcher) {
            val vm = screen(ListKind.SHOPPING)
            type(vm, "2 l Milch #Rewe")
            assertEquals(
                mapOf(QuickAddPart.QUANTITY to "2 l", QuickAddPart.TAGS to "#Rewe"),
                vm.state.value.quickAdd
                    ?.found,
            )

            vm.tasks.onAdd()
            advanceUntilIdle()
            val milk = task("Milch")
            assertEquals("2 l", milk.quantity)
            assertEquals(
                listOf("Rewe"),
                milk.tags.map {
                    session.coordinator.view.value.tags
                        .getValue(it)
                        .name
                },
            )
            assertEquals("", vm.state.value.newTaskTitle)
            assertNull(vm.state.value.quickAdd)
        }

    @Test
    fun aDismissedChipKeepsItsTextUntilTheFieldIsCleared() =
        runTest(dispatcher) {
            val vm = screen(ListKind.HOUSEHOLD)
            type(vm, "Bad putzen jeden Samstag")
            vm.tasks.onKeepAsText(QuickAddPart.REPEAT)
            advanceUntilIdle()
            assertNull(vm.state.value.quickAdd, "nothing found any more")

            vm.tasks.onAdd()
            advanceUntilIdle()
            assertNull(task("Bad putzen jeden Samstag").recurrence)

            type(vm, "Bad putzen jeden Samstag")
            assertEquals(
                "jeden Samstag",
                vm.state.value.quickAdd
                    ?.found
                    ?.get(QuickAddPart.REPEAT),
                "a new item starts fresh",
            )
            vm.tasks.onAdd()
            advanceUntilIdle()
            assertEquals(Recurrence.Weekdays(setOf(DayOfWeek.SATURDAY)), task("Bad putzen").recurrence)
        }

    @Test
    fun noQuantityOutsideShoppingListsAndSuggestionsStayLiteral() =
        runTest(dispatcher) {
            val vm = screen(ListKind.HOUSEHOLD)
            type(vm, "2 Fenster putzen")
            assertNull(vm.state.value.quickAdd)
            vm.tasks.onSuggestion("Pflanzen #gießen")
            advanceUntilIdle()
            assertEquals(emptySet(), task("Pflanzen #gießen").tags)
        }

    @Test
    fun spokenTextGoesAfterTheTypedText() =
        runTest(dispatcher) {
            val vm = screen(ListKind.SHOPPING)
            vm.tasks.onSpoken("Milch")
            advanceUntilIdle()
            assertEquals("Milch", vm.state.value.newTaskTitle)
            vm.tasks.onSpoken(" und Brot ")
            advanceUntilIdle()
            assertEquals("Milch und Brot", vm.state.value.newTaskTitle)
        }

    @Test
    fun sharedTextBecomesOneItemPerLineWithoutBullets() {
        val text =
            """
            Einkauf:
            - 2 l Milch
            * [ ] 500 g Mehl #Aldi
            • Eier
            1. Butter
            - [x] Salz

            ☐ Zucker
            """.trimIndent()
        val items = QuickAddLines.parse(text, ListKind.SHOPPING)
        assertEquals(listOf("Einkauf:", "Milch", "Mehl", "Eier", "Butter", "Salz", "Zucker"), items.map { it.title })
        assertEquals("500 g", items[2].quantity)
        assertEquals(listOf("Aldi"), items[2].tags)
        assertEquals(QuickAddLines.MAX_ITEMS, QuickAddLines.parse("x\n".repeat(500), ListKind.PLAIN).size)
    }

    @Test
    fun sharedTextFindsDueDatesWhenItKnowsToday() {
        val items =
            QuickAddLines.parse(
                "Call plumber tomorrow\nMilk",
                ListKind.PLAIN,
                kotlinx.datetime.LocalDate(2026, 12, 3),
            )
        assertEquals(listOf(kotlinx.datetime.LocalDate(2026, 12, 4), null), items.map { it.due })
    }
}
