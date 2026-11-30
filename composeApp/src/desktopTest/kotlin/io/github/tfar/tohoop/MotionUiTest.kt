package io.github.tfar.tohoop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.ui.LocalMotion
import io.github.tfar.tohoop.core.ui.Motion
import io.github.tfar.tohoop.feature.tasks.ListDetailScreen
import io.github.tfar.tohoop.feature.tasks.ListDetailViewModel
import io.github.tfar.tohoop.ui.theme.TohoopTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Motion follows ADR-0023: the milestone burst plays for a short time with full motion and
 * not at all with reduced motion, and the screen stays usable in both. Same approved
 * experimental test APIs as MainFlowUiTest.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class MotionUiTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var originalLocale: Locale

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterTest
    fun tearDown() {
        Locale.setDefault(originalLocale)
        Dispatchers.resetMain()
    }

    /** A list with one open task, "Last one". */
    private fun SampleData.oneTask(): ListId =
        runBlocking {
            session.commands.lists.create(ListDraft("Errands")).also {
                session.commands.tasks.create(it, TaskDraft("Last one"))
            }
        }

    private fun SampleData.screen(list: ListId) =
        ListDetailViewModel(session, list, preferences, clock, { TimeZone.of("Europe/Berlin") }, flowOf(clock.now))

    @Test
    fun withFullMotionTheBurstPlaysBrieflyAndEnds() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            val vm = data.screen(data.oneTask())
            mainClock.autoAdvance = false
            setContent { TohoopTheme { ListDetailScreen(vm, onBack = {}, onOpenList = {}) } }
            mainClock.advanceTimeBy(FRAME)

            onNodeWithContentDescription("Mark Last one as done").performClick()
            mainClock.advanceTimeBy(FRAME)
            assertNotNull(vm.state.value.celebration, "the burst plays")
            onNodeWithText("Last one").assertIsDisplayed()

            mainClock.advanceTimeBy(BURST_AND_MORE)
            assertNull(vm.state.value.celebration, "the burst ended after about 600 ms")
        }

    @Test
    fun withReducedMotionThereIsNoBurst() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            val vm = data.screen(data.oneTask())
            mainClock.autoAdvance = false
            setContent {
                TohoopTheme {
                    CompositionLocalProvider(LocalMotion provides Motion.Reduced) {
                        ListDetailScreen(vm, onBack = {}, onOpenList = {})
                    }
                }
            }
            mainClock.advanceTimeBy(FRAME)

            onNodeWithContentDescription("Mark Last one as done").performClick()
            mainClock.advanceTimeBy(FRAME * 2)
            assertNull(vm.state.value.celebration, "nothing to play: the burst ended at once")
            onNodeWithText("Last one").assertIsDisplayed()
        }

    private companion object {
        const val FRAME = 16L
        const val BURST_AND_MORE = 800L
    }
}
