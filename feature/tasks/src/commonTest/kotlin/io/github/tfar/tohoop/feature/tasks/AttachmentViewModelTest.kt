package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.Attachment
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.PickedFile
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

/**
 * Attachments in the task editor (ADR-0029).
 *
 * Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AttachmentViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var nextId = 0
    private val clock = FakeClock()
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

    private fun TestScope.viewModel(list: ListId): ListDetailViewModel =
        ListDetailViewModel(session, list, ViewPreferences.InMemory(), clock, { TimeZone.UTC }, flowOf(clock.now))
            .also { advanceUntilIdle() }

    private fun file(
        name: String,
        size: Long = 3,
    ) = PickedFile(name, "application/pdf", size) { "PDF".encodeToByteArray() }

    @Test
    fun addOpenAndRemoveFromTheEditor() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val task = commands.tasks.create(home, TaskDraft("Tap"))
            val vm = viewModel(home)
            vm.tasks.onOpen(task)
            vm.attachments.onAdd(file("manual.pdf"))
            advanceUntilIdle()
            val editor = assertNotNull(vm.state.value.editor)
            assertEquals(listOf("manual.pdf"), editor.attachments.map { it.attachment.name })
            assertNull(editor.attachmentNotice)
            assertEquals(
                1,
                vm.state.value.sections
                    .single()
                    .tasks
                    .single()
                    .attachmentCount,
            )

            vm.attachments.onOpen(editor.attachments.single().attachment)
            advanceUntilIdle()
            val request = assertNotNull(vm.state.value.openFile)
            assertEquals("application/pdf", request.mimeType)
            vm.attachments.onOpened(false)
            advanceUntilIdle()
            assertNull(vm.state.value.openFile)
            assertEquals(
                AttachmentNotice.NO_APP,
                vm.state.value.editor
                    ?.attachmentNotice,
            )

            vm.attachments.onRemove(editor.attachments.single().attachment)
            advanceUntilIdle()
            assertEquals(
                emptyList(),
                vm.state.value.editor
                    ?.attachments,
            )
        }

    @Test
    fun aTooLargeFileShowsANotice() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val task = commands.tasks.create(home, TaskDraft("Scan"))
            val vm = viewModel(home)
            vm.tasks.onOpen(task)
            vm.attachments.onAdd(file("scan.pdf", size = Attachment.MAX_SIZE + 1))
            advanceUntilIdle()
            assertEquals(
                AttachmentNotice.TOO_LARGE,
                vm.state.value.editor
                    ?.attachmentNotice,
            )
            assertEquals(
                emptyList(),
                vm.state.value.editor
                    ?.attachments,
            )
        }
}
