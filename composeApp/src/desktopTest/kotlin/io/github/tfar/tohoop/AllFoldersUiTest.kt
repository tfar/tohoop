package io.github.tfar.tohoop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.FolderLooks
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import io.github.tfar.tohoop.feature.lists.FolderSource
import io.github.tfar.tohoop.feature.lists.ListsScreen
import io.github.tfar.tohoop.feature.lists.ListsViewModel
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

/**
 * The merged overview (ADR-0032): screen readers hear the folder of each row, and a row opens
 * its list in its own folder. Same approved experimental test APIs as MainFlowUiTest.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class AllFoldersUiTest {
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
    fun rowsSayTheirFolderAndOpenInIt() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            val flat =
                inMemorySession(FakeRemoteStore.withRepository(), data.clock, dispatcher, { "wg-1" })
                    .let { it.copy(account = it.account.copy(localId = "wg")) }
            val chores = runBlocking { flat.commands.lists.create(ListDraft("Putzplan")) }
            val looks = FolderLooks.resolve(listOf(null, null))
            val vm =
                ListsViewModel(
                    listOf(FolderSource(data.session, "Familie", looks[0]), FolderSource(flat, "WG", looks[1])),
                    data.preferences,
                    data.clock,
                    { TimeZone.UTC },
                    flowOf(data.clock.now),
                )
            var opened: Pair<String, ListId>? = null
            setContent {
                TohoopTheme { ListsScreen(vm, onOpenList = {}, onOpenListIn = { folder, id -> opened = folder to id }) }
            }

            onNodeWithContentDescription("Putzplan, in WG").assertIsDisplayed()
            // Einkauf is a favorite in the sample data: it shows under favorites and in the tree.
            val rows =
                vm.state.value
                    .let { it.favorites + it.tree }
                    .count { it.name == "Einkauf" }
            assertEquals(rows, onAllNodesWithContentDescription("Einkauf, in Familie").fetchSemanticsNodes().size)
            onNodeWithText("Putzplan", useUnmergedTree = true).performClick()
            assertEquals("wg" to chores, opened)
        }
}
