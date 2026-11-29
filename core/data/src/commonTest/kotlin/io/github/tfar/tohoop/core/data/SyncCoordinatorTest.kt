package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.Compactor
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.RepositoryLayout
import io.github.tfar.tohoop.core.sync.SyncEngine
import io.github.tfar.tohoop.core.sync.SyncResult
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

class SyncCoordinatorTest {
    private val clock = FakeClock()
    private val remote = FakeRemoteStore.withRepository()
    private var powerSave = false

    private fun coordinator(dispatcher: CoroutineDispatcher) =
        SyncCoordinator(
            Replica(DeviceId("dev-a"), UserId("alice"), clock),
            SyncEngine(remote, Compressor.None),
            dispatcher,
            PowerState { powerSave },
            clock,
        )

    private suspend fun SyncCoordinator.addList(id: String) =
        change { setFields(EntityRef(EntityType.LIST, id), mapOf(Fields.NAME to FieldValues.string(id))) }

    @Test
    fun timerSyncIsSkippedInPowerSaveMode() =
        runTest {
            val coordinator = coordinator(StandardTestDispatcher(testScheduler))
            coordinator.addList("l1")
            powerSave = true
            assertEquals(SyncOutcome.SkippedPowerSave, coordinator.sync(SyncTrigger.TIMER))
            assertTrue(remote.paths().none { it.startsWith("ops/") }, "nothing uploaded")
            assertEquals(SyncOutcome.SkippedPowerSave, coordinator.lastOutcome.value)
        }

    @Test
    fun manualSyncRunsInPowerSaveMode() =
        runTest {
            val coordinator = coordinator(StandardTestDispatcher(testScheduler))
            coordinator.addList("l1")
            powerSave = true
            val outcome = coordinator.sync(SyncTrigger.MANUAL)
            assertIs<SyncOutcome.Completed>(outcome)
            assertIs<SyncResult.Success>(outcome.result)
            assertEquals(1, remote.paths().count { it.startsWith("ops/dev-a/") })
        }

    @Test
    fun aLocalChangePlansAnUploadAfterTheSendDelay() =
        runTest {
            val settings = DeviceSettings.InMemory().apply { setSendDelay(SendDelay.MINUTE_1) }
            val planned = mutableListOf<Duration>()
            val coordinator =
                SyncCoordinator(
                    Replica(DeviceId("dev-a"), UserId("alice"), clock),
                    SyncEngine(remote, Compressor.None),
                    StandardTestDispatcher(testScheduler),
                    PowerState { false },
                    clock,
                    settings = settings,
                    uploads = { planned += it },
                )
            coordinator.addList("l1")
            assertEquals(listOf(1.minutes), planned)
        }

    @Test
    fun changesUpdateTheView() =
        runTest {
            val coordinator = coordinator(StandardTestDispatcher(testScheduler))
            coordinator.addList("l1")
            assertEquals(setOf(ListId("l1")), coordinator.view.value.lists.keys)
        }

    @Test
    fun aSuccessfulSyncCompactsAndCleansUpOnlyWhenEnabled() =
        runTest {
            val settings = DeviceSettings.InMemory()
            val coordinator =
                SyncCoordinator(
                    Replica(DeviceId("dev-a"), UserId("alice"), clock),
                    SyncEngine(remote, Compressor.None),
                    StandardTestDispatcher(testScheduler),
                    PowerState { false },
                    clock,
                    Compactor(remote, Compressor.None, clock),
                    settings,
                )
            coordinator.addList("l1")
            coordinator.sync(SyncTrigger.MANUAL)
            assertTrue(RepositoryLayout.HEAD in remote.paths(), "the first sync writes a snapshot")
            assertEquals(false, settings.cleanupOldFiles.value, "cleanup is off by default (ADR-0016)")

            // Forty days of syncs without cleanup keep every file.
            repeat(40) {
                clock.advance(1.days)
                coordinator.addList("x$it")
                coordinator.sync(SyncTrigger.MANUAL)
            }
            val segments = { remote.paths().count { it.startsWith("ops/dev-a/") } }
            assertEquals(41, segments())
            settings.setCleanupOldFiles(true)
            coordinator.sync(SyncTrigger.MANUAL)
            assertTrue(segments() < 41, "cleanup removed old segments")
        }
}
