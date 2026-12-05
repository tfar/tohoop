package io.github.tfar.tohoop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.feature.stats.StatsScreen
import io.github.tfar.tohoop.feature.stats.StatsViewModel
import io.github.tfar.tohoop.ui.theme.TohoopTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** The statistics layout. Same approved experimental test APIs as MainFlowUiTest. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class StatsUiTest {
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

    @Test
    fun aNewAwardPushesThePeriodChipsDownInsteadOfCoveringThem() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            setContent {
                TohoopTheme {
                    StatsScreen(
                        StatsViewModel(data.session, data.clock, TimeZone.UTC),
                        onBack = null,
                    )
                }
            }
            val banner = onNodeWithText("New award", substring = true).getUnclippedBoundsInRoot()
            val chip = onNodeWithText("This week").getUnclippedBoundsInRoot()
            assertTrue(banner.bottom <= chip.top, "the banner ends above the chips: $banner, $chip")
        }

    @Test
    fun theTasksOfThePeriodComeBeforeTheThirteenWeekCalendar() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            setContent {
                TohoopTheme {
                    StatsScreen(
                        StatsViewModel(data.session, data.clock, TimeZone.UTC),
                        onBack = null,
                    )
                }
            }
            val list = onNode(hasScrollAction())
            list.performScrollToNode(hasText("Per task"))
            val tasks = onNodeWithText("Per task").getUnclippedBoundsInRoot()
            list.performScrollToNode(hasText("Last 13 weeks"))
            val calendar = onNodeWithText("Last 13 weeks").getUnclippedBoundsInRoot()
            assertTrue(tasks.top < calendar.top, "Per task follows the period chips: $tasks, $calendar")
        }
}
