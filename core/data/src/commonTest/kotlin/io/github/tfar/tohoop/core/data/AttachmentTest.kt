package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.Attachment
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.PickedFile
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.RepositoryLayout
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

/** Attachments (ADR-0029): add, upload, download on demand, remove and clean up. */
class AttachmentTest {
    private val clock = FakeClock()
    private val remote = FakeRemoteStore.withRepository()
    private var nextId = 0

    /** Every image becomes "JPEG<side>": enough to see which size was asked for. */
    private val shrinker =
        ImageShrinker { bytes, side, _ ->
            if (bytes.decodeToString() ==
                "photo"
            ) {
                "JPEG$side".encodeToByteArray()
            } else {
                null
            }
        }

    private fun TestScope.device(
        name: String,
        files: AttachmentFiles = AttachmentFiles.InMemory(),
    ) = inMemorySession(
        remote,
        clock,
        StandardTestDispatcher(testScheduler),
        { "id${++nextId}" },
        UserId("user-$name"),
        DeviceId("dev-$name"),
        files = files,
        images = shrinker,
    )

    private fun picked(
        name: String,
        type: String,
        content: String,
        size: Long? = content.length.toLong(),
    ) = PickedFile(name, type, size) { content.encodeToByteArray() }

    private suspend fun SessionState.Connected.task(): io.github.tfar.tohoop.core.model.TaskId {
        val list = commands.lists.create(ListDraft("Home"))
        return commands.tasks.create(list, TaskDraft("Fix the tap"))
    }

    private fun SessionState.Connected.attachmentsOf(task: io.github.tfar.tohoop.core.model.TaskId) =
        coordinator.view.value.tasks[task]
            ?.attachments
            .orEmpty()

    @Test
    fun aDocumentGoesUpBeforeItsReferenceAndOthersOpenItOnDemand() =
        runTest {
            val files = AttachmentFiles.InMemory()
            val anna = device("anna", files)
            val task = anna.task()
            val added =
                assertIs<AddAttachmentResult.Added>(
                    anna.attachments.add(task, picked("manual.pdf", "application/pdf", "PDF")),
                )
            assertEquals(listOf(added.attachment), anna.attachmentsOf(task))
            assertEquals(false, added.attachment.hasThumbnail)
            assertNotNull(files.read(FileArea.OUTBOX, added.attachment.id.value), "waits for upload")

            anna.coordinator.sync(SyncTrigger.MANUAL)
            assertContentEquals(
                "PDF".encodeToByteArray(),
                remote.content(RepositoryLayout.attachmentPath(added.attachment.id)),
            )
            assertEquals(emptyList(), files.names(FileArea.OUTBOX), "the outbox is empty after upload")

            val ben = device("ben")
            ben.coordinator.sync(SyncTrigger.MANUAL)
            val seen = ben.attachmentsOf(task).single()
            assertEquals("manual.pdf", seen.name)
            assertIs<OpenAttachmentResult.Ready>(ben.attachments.open(seen))
        }

    @Test
    fun photosAreScaledAndGetAThumbnail() =
        runTest {
            val anna = device("anna")
            val task = anna.task()
            val added =
                assertIs<AddAttachmentResult.Added>(
                    anna.attachments.add(task, picked("IMG_1.HEIC", "image/heic", "photo")),
                )
            assertEquals("IMG_1.jpg", added.attachment.name)
            assertEquals("image/jpeg", added.attachment.mimeType)
            assertTrue(added.attachment.hasThumbnail)
            assertEquals("JPEG2048".length.toLong(), added.attachment.size)
            anna.coordinator.sync(SyncTrigger.MANUAL)

            val ben = device("ben")
            ben.coordinator.sync(SyncTrigger.MANUAL)
            assertContentEquals(
                "JPEG256".encodeToByteArray(),
                ben.attachments.thumbnail(ben.attachmentsOf(task).single()),
            )
        }

    @Test
    fun aPictureNamedByItsMediaIdGetsAReadableName() =
        runTest {
            val anna = device("anna")
            val task = anna.task()
            val added =
                assertIs<AddAttachmentResult.Added>(anna.attachments.add(task, picked("25", "image/jpeg", "photo")))
            assertEquals("picture.jpg", added.attachment.name)
        }

    @Test
    fun tooLargeFilesAreRefused() =
        runTest {
            val anna = device("anna")
            val task = anna.task()
            val big = picked("scan.pdf", "application/pdf", "x", size = Attachment.MAX_SIZE + 1)
            assertEquals(AddAttachmentResult.TooLarge, anna.attachments.add(task, big))
            assertEquals(emptyList(), anna.attachmentsOf(task))
        }

    @Test
    fun aFileThatIsNotUploadedYetIsNotAvailable() =
        runTest {
            val anna = device("anna")
            val task = anna.task()
            val added =
                assertIs<AddAttachmentResult.Added>(anna.attachments.add(task, picked("a.txt", "text/plain", "hi")))
            // The reference arrives through another path than the file: simulate a file still missing.
            anna.coordinator.sync(SyncTrigger.MANUAL)
            remote.remove(RepositoryLayout.attachmentPath(added.attachment.id))
            val ben = device("ben")
            ben.coordinator.sync(SyncTrigger.MANUAL)
            assertEquals(OpenAttachmentResult.NotYetAvailable, ben.attachments.open(ben.attachmentsOf(task).single()))
        }

    @Test
    fun removingCanBeUndone() =
        runTest {
            val anna = device("anna")
            val task = anna.task()
            val added =
                assertIs<AddAttachmentResult.Added>(anna.attachments.add(task, picked("a.txt", "text/plain", "hi")))
            anna.attachments.remove(task, added.attachment)
            assertEquals(emptyList(), anna.attachmentsOf(task))
            anna.coordinator.undo()
            assertEquals(listOf(added.attachment), anna.attachmentsOf(task))
        }

    @Test
    fun orphanFilesGoOnlyWhenOldEnough() =
        runTest {
            val anna = device("anna")
            val task = anna.task()
            val kept =
                assertIs<AddAttachmentResult.Added>(anna.attachments.add(task, picked("keep.txt", "text/plain", "k")))
            val dropped =
                assertIs<AddAttachmentResult.Added>(anna.attachments.add(task, picked("drop.txt", "text/plain", "d")))
            anna.coordinator.sync(SyncTrigger.MANUAL)
            anna.attachments.remove(task, dropped.attachment)
            val sync = AttachmentSync(remote, AttachmentFiles.InMemory(), clock, StandardTestDispatcher(testScheduler))

            sync.deleteOrphans(anna.coordinator.view.value)
            assertNotNull(
                remote.content(RepositoryLayout.attachmentPath(dropped.attachment.id)),
                "too young: its reference may be on the way",
            )

            clock.now += 31.days
            sync.deleteOrphans(anna.coordinator.view.value)
            assertNull(remote.content(RepositoryLayout.attachmentPath(dropped.attachment.id)))
            assertNotNull(remote.content(RepositoryLayout.attachmentPath(kept.attachment.id)), "still referenced")
        }

    @Test
    fun theCacheDropsTheLeastRecentlyUsedFiles() {
        val files = AttachmentFiles.InMemory()
        val cache = AttachmentCache(files, clock, limit = 10)
        cache.put("a", ByteArray(4))
        clock.now += 1.days
        cache.put("b", ByteArray(4))
        clock.now += 1.days
        cache.touch("a")
        clock.now += 1.days
        cache.put("c", ByteArray(4))
        assertEquals(listOf(".lru", "a", "c"), files.names(FileArea.CACHE), "b was used least recently")
    }
}
