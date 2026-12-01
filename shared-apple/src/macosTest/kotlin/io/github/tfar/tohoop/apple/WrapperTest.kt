package io.github.tfar.tohoop.apple

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Dispatchers.setMain is experimental. AGENTS.md §9 approves it for test code.
@OptIn(ExperimentalCoroutinesApi::class)
class WrapperTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun watcherSendsCurrentValueAndChangesUntilCancelled() =
        runTest {
            val flow = MutableStateFlow(1)
            val seen = mutableListOf<Int>()
            val watching = FlowWatcher(flow, StandardTestDispatcher(testScheduler)).watch { seen += it }
            testScheduler.advanceUntilIdle()
            flow.value = 2
            testScheduler.advanceUntilIdle()
            watching.cancel()
            flow.value = 3
            testScheduler.advanceUntilIdle()
            assertEquals(listOf(1, 2), seen)
        }

    @Test
    fun watcherValueIsTheCurrentValue() {
        val flow = MutableStateFlow("a")
        val watcher = FlowWatcher(flow, UnconfinedTestDispatcher())
        flow.value = "b"
        assertEquals("b", watcher.value)
    }

    @Test
    fun closeClearsTheViewModelAndStopsItsCoroutines() {
        val screen = Screen.of(UnconfinedTestDispatcher(), { CountingViewModel() }) { it.state }
        val model = screen.viewModel
        assertTrue(model.working)
        screen.close()
        assertTrue(model.cleared)
        assertFalse(model.working)
    }

    private class CountingViewModel : ViewModel() {
        var cleared = false
        var working = false
        val state = MutableStateFlow(0)

        init {
            working = true
            viewModelScope.launch {
                try {
                    awaitCancellation()
                } finally {
                    working = false
                }
            }
        }

        override fun onCleared() {
            cleared = true
        }
    }
}
