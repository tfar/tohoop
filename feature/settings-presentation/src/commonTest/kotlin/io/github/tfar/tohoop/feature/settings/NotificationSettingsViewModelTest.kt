package io.github.tfar.tohoop.feature.settings

import io.github.tfar.tohoop.core.data.FolderInfo
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.ListKind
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
import kotlinx.datetime.LocalTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationSettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private var nextId = 0
    private val anna = UserId("anna")
    private val session =
        inMemorySession(
            FakeRemoteStore.withRepository(),
            clock,
            dispatcher,
            { "id${++nextId}" },
            anna,
            DeviceId("phone"),
        )
    private val folder = session.account.localId

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun showsAndChangesMySettingsOfEachFolder() =
        runTest(dispatcher) {
            val bath = session.commands.lists.create(ListDraft("Bath", kind = ListKind.HOUSEHOLD))
            session.commands.lists.create(ListDraft("attic", kind = ListKind.HOUSEHOLD))
            session.commands.notifications.setListNotify(bath, true)
            val viewModel = viewModel(listOf(session), "Home")
            advanceUntilIdle()

            val before =
                viewModel.state.value.folders
                    .single()
            assertEquals("Home", before.name)
            assertEquals(LocalTime(18, 0), before.summaryTime)
            assertTrue(before.behindReminder)
            assertEquals(listOf("attic" to false, "Bath" to true), before.lists.map { it.name to it.on })

            viewModel.onSummaryTime(folder, LocalTime(7, 30))
            viewModel.onBehindReminder(folder, false)
            viewModel.onListNotify(folder, bath, false)
            advanceUntilIdle()

            val after =
                viewModel.state.value.folders
                    .single()
            assertEquals(LocalTime(7, 30), after.summaryTime)
            assertFalse(after.behindReminder)
            assertFalse(after.lists.single { it.id == bath }.on)
            assertEquals(mapOf(bath to false), mine().listOverrides)
        }

    @Test
    fun aChoiceEqualToTheSharedSettingClearsMyOverride() =
        runTest(dispatcher) {
            val bath = session.commands.lists.create(ListDraft("Bath", kind = ListKind.HOUSEHOLD))
            session.commands.notifications.setMyOverride(bath, true)
            val viewModel = viewModel(listOf(session), "Home")
            advanceUntilIdle()

            viewModel.onListNotify(folder, bath, false)
            advanceUntilIdle()

            assertEquals(emptyMap(), mine().listOverrides)
            assertFalse(
                viewModel.state.value.folders
                    .single()
                    .lists
                    .single()
                    .on,
            )
        }

    @Test
    fun followsFoldersThatConnectLater() =
        runTest(dispatcher) {
            var connected = emptyList<SessionState.Connected>()
            val folders = MutableStateFlow(emptyList<FolderInfo>())
            val viewModel = NotificationSettingsViewModel({ connected }, folders)
            advanceUntilIdle()
            assertEquals(emptyList(), viewModel.state.value.folders)

            connected = listOf(session)
            folders.value = listOf(FolderInfo(folder, "Home", active = true))
            advanceUntilIdle()

            assertEquals(
                listOf("Home"),
                viewModel.state.value.folders
                    .map { it.name },
            )
        }

    private fun viewModel(
        sessions: List<SessionState.Connected>,
        name: String,
    ) = NotificationSettingsViewModel(
        { sessions },
        MutableStateFlow(sessions.map { FolderInfo(it.account.localId, name, active = true) }),
    )

    private fun mine() =
        session.coordinator.view.value.notificationSettings
            .getValue(anna)
}
