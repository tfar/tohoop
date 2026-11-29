package io.github.tfar.tohoop.core.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

// Virtual time (advanceTimeBy, runCurrent) tests timers without waiting; the APIs are still experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class CoroutineUploadSchedulerTest {
    @Test
    fun changesWithinTheDelayGoUpTogether() =
        runTest {
            var uploads = 0
            val scheduler = CoroutineUploadScheduler(backgroundScope) { uploads++ }
            scheduler.schedule(30.seconds)
            advanceTimeBy(10.seconds)
            scheduler.schedule(30.seconds)
            advanceTimeBy(19.seconds)
            assertEquals(0, uploads, "waits for the first change's delay")
            advanceTimeBy(2.seconds)
            runCurrent()
            assertEquals(1, uploads, "one upload for both changes")
        }

    @Test
    fun aChangeDuringTheUploadPlansANewOne() =
        runTest {
            var uploads = 0
            val release = CompletableDeferred<Unit>()
            val scheduler =
                CoroutineUploadScheduler(backgroundScope) {
                    uploads++
                    if (uploads == 1) release.await()
                }
            scheduler.schedule(30.seconds)
            advanceTimeBy(31.seconds)
            runCurrent()
            assertEquals(1, uploads, "the first upload runs and waits")
            launch { scheduler.schedule(30.seconds) }
            runCurrent()
            release.complete(Unit)
            advanceTimeBy(31.seconds)
            runCurrent()
            assertEquals(2, uploads)
        }
}
