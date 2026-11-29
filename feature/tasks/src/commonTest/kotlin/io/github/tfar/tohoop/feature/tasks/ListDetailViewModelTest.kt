package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.SyncOutcome
import io.github.tfar.tohoop.core.data.TagDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.TaskChangeKind
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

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
    private val clock = FakeClock(Instant.parse("2026-11-28T10:00:00Z"))
    private val berlin = TimeZone.of("Europe/Berlin")
    private val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "id${++nextId}" })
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
        ListDetailViewModel(
            session,
            list,
            preferences,
            clock,
            { berlin },
            flowOf(clock.now),
        ).also { advanceUntilIdle() }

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
    fun hideDoneHidesDoneItemsAndRestingRepeatingTasks() =
        runTest(dispatcher) {
            val bath = commands.lists.create(ListDraft("Bath", kind = ListKind.HOUSEHOLD))
            val overdue = commands.tasks.create(bath, TaskDraft("Wipe sink"))
            val resting = commands.tasks.create(bath, TaskDraft("Clean tub"))
            val bought = commands.tasks.create(bath, TaskDraft("Buy mat"))
            commands.completions.setRecurrence(overdue, Recurrence.Floating(1))
            commands.completions.setRecurrence(resting, Recurrence.Floating(7))
            commands.completions.complete(overdue, clock.now - 3.days) // due again: stays
            commands.completions.complete(resting, clock.now - 1.days) // due in 6 days: hidden
            commands.tasks.setDone(bought, true)
            val viewModel = viewModel(bath)
            assertEquals(listOf("Wipe sink", "Clean tub", "Buy mat"), viewModel.state.value.allTitles())

            viewModel.view.onHideDone(true)
            advanceUntilIdle()
            val hidden = viewModel.state.value
            assertTrue(hidden.hideDone)
            assertEquals(listOf("Wipe sink"), hidden.allTitles())
            assertEquals(2, hidden.hiddenCount)
            assertEquals(1, hidden.doneCount, "remove done still sees the done item")

            clock.now += 6.days // the resting task is due again
            val later = viewModel(bath).state.value
            assertEquals(listOf("Wipe sink", "Clean tub"), later.allTitles())
        }

    @Test
    fun doneItemsShowWhenAndTheEditorShowsTheHistory() =
        runTest(dispatcher) {
            val shop = commands.lists.create(ListDraft("Shop", kind = ListKind.SHOPPING))
            val milk = commands.tasks.create(shop, TaskDraft("Milk"))
            clock.now += 2.minutes
            commands.tasks.setDone(milk, true)
            val viewModel = viewModel(shop)
            val row =
                viewModel.state.value.sections
                    .flatMap { it.tasks }
                    .single()
            val stamp = checkNotNull(row.doneStamp)
            assertTrue(stamp.isToday)
            assertEquals(LocalTime(11, 2), stamp.at.time, "10:02 UTC is 11:02 in Berlin")

            viewModel.tasks.onOpen(milk)
            advanceUntilIdle()
            val editor = checkNotNull(viewModel.state.value.editor)
            assertEquals(stamp, editor.details?.done)
            assertEquals(
                listOf(listOf(TaskChangeKind.DONE), listOf(TaskChangeKind.CREATED)),
                editor.changes.map { it.kinds },
            )
        }

    @Test
    fun suggestsEarlierTitlesFromListsOfTheSameKind() =
        runTest(dispatcher) {
            val shop = commands.lists.create(ListDraft("Shop", kind = ListKind.SHOPPING))
            val bakery = commands.lists.create(ListDraft("Bakery", kind = ListKind.SHOPPING))
            val chores = commands.lists.create(ListDraft("Chores", kind = ListKind.HOUSEHOLD))
            commands.tasks.delete(commands.tasks.create(bakery, TaskDraft("Bread rolls")))
            commands.tasks.create(chores, TaskDraft("Bring out trash"))
            val viewModel = viewModel(shop)
            viewModel.tasks.onNewTitleChange("br")
            advanceUntilIdle()
            assertEquals(
                listOf("Bread rolls"),
                viewModel.state.value.suggestions,
                "deleted items count, other kinds do not",
            )

            viewModel.tasks.onSuggestion("Bread rolls")
            advanceUntilIdle()
            assertEquals(listOf("Bread rolls"), viewModel.state.value.allTitles())
            assertEquals("", viewModel.state.value.newTaskTitle)
            assertEquals(emptyList(), viewModel.state.value.suggestions)
        }

    @Test
    fun pullToSyncRunsAManualSync() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Shop"))
            val viewModel = viewModel(list)
            viewModel.view.onPullToSync()
            assertTrue(viewModel.syncing.value)
            advanceUntilIdle()
            assertTrue(session.coordinator.lastOutcome.value is SyncOutcome.Completed)
            assertEquals(false, viewModel.syncing.value)
        }

    private fun ListDetailUiState.allTitles() = sections.flatMap { section -> section.tasks.map { it.title } }

    @Test
    fun deletedListIsReportedAsMissing() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Old"))
            val viewModel = viewModel(list)
            commands.lists.delete(list)
            advanceUntilIdle()
            assertTrue(viewModel.state.value.missing)
        }

    @Test
    fun householdListSortsByOverdueRatioAndShowsDueState() =
        runTest(dispatcher) {
            val bath = commands.lists.create(ListDraft("Bath", kind = ListKind.HOUSEHOLD))
            val daily = commands.tasks.create(bath, TaskDraft("Wipe sink"))
            val weekly = commands.tasks.create(bath, TaskDraft("Clean tub"))
            val oneTime = commands.tasks.create(bath, TaskDraft("Buy mat"))
            commands.completions.setRecurrence(daily, Recurrence.Floating(1))
            commands.completions.setRecurrence(weekly, Recurrence.Floating(7))
            commands.completions.complete(daily, clock.now - 3.days) // 2 days overdue: ratio 2
            commands.completions.complete(weekly, clock.now - 1.days) // due in 6 days
            val viewModel = viewModel(bath)
            val state = viewModel.state.value
            assertEquals(SortMode.MOST_OVERDUE, state.sortMode)
            val rows = state.sections.single().tasks
            assertEquals(listOf("Wipe sink", "Clean tub", "Buy mat"), rows.map { it.title })
            assertEquals(
                ScheduleInfo(
                    dueInDays = -2,
                    lastDoneDaysAgo = 3,
                    lastDoneBy = PersonLabel(UserId("user-1"), null, null, null),
                ),
                rows[0].schedule,
            )
            assertEquals("user-1", rows[0].schedule?.lastDoneBy?.text)
            assertEquals(6, rows[1].schedule?.dueInDays)
            assertNull(rows.single { it.id == oneTime }.schedule)
        }

    @Test
    fun doneOnARepeatingTaskRecordsACompletionThatCanBeUndone() =
        runTest(dispatcher) {
            val bath = commands.lists.create(ListDraft("Bath", kind = ListKind.HOUSEHOLD))
            val sink = commands.tasks.create(bath, TaskDraft("Wipe sink"))
            commands.completions.setRecurrence(sink, Recurrence.Floating(2))
            val viewModel = viewModel(bath)
            viewModel.tasks.onToggleDone(
                viewModel.state.value.sections
                    .single()
                    .tasks
                    .single(),
            )
            advanceUntilIdle()
            val row =
                viewModel.state.value.sections
                    .single()
                    .tasks
                    .single()
            assertEquals(2, row.schedule?.dueInDays)
            assertEquals(false, row.done) // stays open: it repeats
            assertEquals(1, session.coordinator.view.value.completions.size)

            viewModel.tasks.onOpen(sink)
            advanceUntilIdle()
            val entry = checkNotNull(viewModel.state.value.editor).history.single()
            assertTrue(entry.canUndo)
            viewModel.editor.onUndo(entry)
            advanceUntilIdle()
            assertEquals(emptyList(), session.coordinator.view.value.completions)
        }

    @Test
    fun editorSetsAndValidatesRecurrence() =
        runTest(dispatcher) {
            val bath = commands.lists.create(ListDraft("Bath", kind = ListKind.HOUSEHOLD))
            val tub = commands.tasks.create(bath, TaskDraft("Clean tub"))
            val viewModel = viewModel(bath)

            viewModel.tasks.onOpen(tub)
            advanceUntilIdle()
            viewModel.editor.onRecurrenceChange(RecurrenceDraft(RepeatKind.EVERY_N_DAYS, "14"))
            viewModel.editor.onSave()
            advanceUntilIdle()
            val today = LocalDate(2026, 11, 28)
            assertEquals(
                Recurrence.EveryNDays(14, today),
                session.coordinator.view.value.tasks
                    .getValue(tub)
                    .recurrence,
            )

            viewModel.tasks.onOpen(tub)
            advanceUntilIdle()
            assertEquals(
                RecurrenceDraft(RepeatKind.EVERY_N_DAYS, "14"),
                viewModel.state.value.editor
                    ?.recurrence,
            )
            viewModel.editor.onRecurrenceChange(RecurrenceDraft(RepeatKind.AFTER_DONE, "0")) // invalid
            viewModel.editor.onSave()
            advanceUntilIdle()
            assertEquals(
                Recurrence.EveryNDays(14, today),
                session.coordinator.view.value.tasks
                    .getValue(tub)
                    .recurrence,
            )

            viewModel.tasks.onOpen(tub)
            advanceUntilIdle()
            viewModel.editor.onRecurrenceChange(
                RecurrenceDraft(RepeatKind.WEEKDAYS, weekdays = setOf(DayOfWeek.MONDAY)),
            )
            viewModel.editor.onSave()
            advanceUntilIdle()
            assertEquals(
                Recurrence.Weekdays(setOf(DayOfWeek.MONDAY)),
                session.coordinator.view.value.tasks
                    .getValue(tub)
                    .recurrence,
            )
        }

    @Test
    fun notificationDialogChangesSharedAndPersonalSettings() =
        runTest(dispatcher) {
            val bath = commands.lists.create(ListDraft("Bath", kind = ListKind.HOUSEHOLD))
            val viewModel = viewModel(bath)
            viewModel.notifications.onOpen()
            advanceUntilIdle()
            assertEquals(NotificationDialog(false, null, LocalTime(18, 0)), viewModel.state.value.notifications)

            viewModel.notifications.onSetShared(true)
            viewModel.notifications.onSetMine(false)
            viewModel.notifications.onSetTime(LocalTime(7, 0))
            advanceUntilIdle()
            assertEquals(NotificationDialog(true, false, LocalTime(7, 0)), viewModel.state.value.notifications)

            viewModel.notifications.onSetMine(null)
            viewModel.notifications.onClose()
            advanceUntilIdle()
            assertNull(viewModel.state.value.notifications)
            val settings =
                session.coordinator.view.value.notificationSettings
                    .getValue(session.account.userId)
            assertEquals(emptyMap(), settings.listOverrides)
        }
}
