package io.github.tfar.tohoop.apple

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The undo state follows the shown folder (ADR-0036): UndoControl uses followLatest. */
class FollowLatestTest {
    @Test
    fun followsTheFlowOfTheNewestValueOnly() =
        runTest {
            val first = MutableStateFlow(1)
            val second = MutableStateFlow(10)
            val shown = MutableStateFlow<String?>("first")
            val target = MutableStateFlow(0)
            val job =
                launch {
                    shown.followLatest(target, empty = -1) { name ->
                        when (name) {
                            "first" -> first
                            "second" -> second
                            else -> null
                        }
                    }
                }
            testScheduler.advanceUntilIdle()
            assertEquals(1, target.value)

            shown.value = "second"
            testScheduler.advanceUntilIdle()
            first.value = 2
            testScheduler.advanceUntilIdle()
            assertEquals(10, target.value, "the old folder no longer writes")
            second.value = 11
            testScheduler.advanceUntilIdle()
            assertEquals(11, target.value)

            shown.value = null
            testScheduler.advanceUntilIdle()
            assertEquals(-1, target.value, "no folder: nothing to undo")
            job.cancel()
        }
}
