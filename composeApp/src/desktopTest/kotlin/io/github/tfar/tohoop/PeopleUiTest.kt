package io.github.tfar.tohoop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.feature.people.PeopleScreen
import io.github.tfar.tohoop.feature.people.PeopleViewModel
import io.github.tfar.tohoop.ui.theme.TohoopTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertNull

/** Removing a device. Same approved experimental test APIs as MainFlowUiTest. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PeopleUiTest {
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
    fun everyPersonShowsTheirNicknameNotOnlyOnHover() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            val viewModel = PeopleViewModel(data.session, data.clock, ticker = flowOf(data.clock.now))
            setContent { TohoopTheme { PeopleScreen(viewModel, onBack = null) } }
            // Ben has the avatar 🦊; a touch screen has no hover to show his name.
            onNodeWithText("Ben").assertExists()
        }

    @Test
    fun theRemoveDialogSaysRemoveAsItsTitleDoes() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            val viewModel = PeopleViewModel(data.session, data.clock, ticker = flowOf(data.clock.now))
            setContent { TohoopTheme { PeopleScreen(viewModel, onBack = null) } }
            onNodeWithContentDescription("Remove macOS").performClick()
            onNodeWithText("Remove macOS?").assertExists()
            onNodeWithText("Remove").performClick()
            waitForIdle()
            assertNull(data.session.coordinator.view.value.devices[DeviceId("laptop")], "the device left the list")
        }
}
