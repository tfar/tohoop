package io.github.tfar.tohoop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.data.FolderInfo
import io.github.tfar.tohoop.core.data.ListTargets
import io.github.tfar.tohoop.feature.tasks.ListDetailScreen
import io.github.tfar.tohoop.feature.tasks.ListDetailViewModel
import io.github.tfar.tohoop.feature.tasks.QuickAddScreen
import io.github.tfar.tohoop.feature.tasks.QuickAddViewModel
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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Quick add (ADR-0030): the chips in the add field and the add screen for shared text. Same
 * approved experimental test APIs as MainFlowUiTest.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class QuickAddUiTest {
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

    private fun SampleData.list(name: String) =
        session.coordinator.view.value.lists.values
            .single { it.name == name }

    @Test
    fun theAddFieldShowsWhatItFoundAndAChipKeepsItAsText() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            val shopping = data.list("Einkauf").id
            val vm =
                ListDetailViewModel(
                    data.session,
                    shopping,
                    data.preferences,
                    data.clock,
                    { TimeZone.UTC },
                    flowOf(data.clock.now),
                )
            setContent { TohoopTheme { ListDetailScreen(vm, onBack = {}, onOpenList = {}) } }

            onNodeWithText("Add an item").performTextInput("3x Äpfel #Markt every week")
            onNodeWithText("Quantity: 3x").assertIsDisplayed()
            onNodeWithText("Tags: #Markt").assertIsDisplayed()
            onNodeWithContentDescription("Keep “every week” as text").performClick()
            onNodeWithContentDescription("Add").performClick()

            val apples =
                data.session.coordinator.view.value.tasks.values
                    .single { it.title == "Äpfel every week" }
            assertEquals("3x", apples.quantity)
            assertEquals(null, apples.recurrence)
        }

    @Test
    fun sharedTextBecomesItemsInTheChosenList() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            val folders = { listOf(FolderInfo(data.session.account.localId, "Familie", active = true)) }
            val vm = QuickAddViewModel(ListTargets({ listOf(data.session) }, folders), "- 500 g Mehl\n- [ ] Eier")
            var closed = false
            setContent { TohoopTheme { QuickAddScreen(vm, onClose = { closed = true }) } }

            onNodeWithText("2 items").assertIsDisplayed()
            onNodeWithText("Einkauf").performClick()
            onNodeWithText("Add").performClick()

            waitUntil { closed }
            val inShopping =
                data.session.coordinator.view.value.tasks.values
                    .filter { it.listId == data.list("Einkauf").id }
                    .associate { it.title to it.quantity }
            assertEquals("500 g", inShopping["Mehl"])
            assertTrue("Eier" in inShopping)
        }

    @Test
    fun withoutTextNothingCanBeAdded() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            val vm = QuickAddViewModel(ListTargets({ listOf(data.session) }, { emptyList() }), "")
            setContent { TohoopTheme { QuickAddScreen(vm, onClose = {}) } }
            onNodeWithText("0 items").assertIsDisplayed()
            onNodeWithText("Add").assertIsNotEnabled()
        }
}
