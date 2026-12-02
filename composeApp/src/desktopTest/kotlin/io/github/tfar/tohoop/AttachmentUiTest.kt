package io.github.tfar.tohoop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.model.PickedFile
import io.github.tfar.tohoop.core.ui.AttachmentPicker
import io.github.tfar.tohoop.core.ui.AttachmentSources
import io.github.tfar.tohoop.core.ui.LocalAttachmentSources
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

/** The editor adds a file from the platform picker; the row shows a paperclip (ADR-0029). */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class AttachmentUiTest {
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

    /** "Add file" delivers a small PDF at once, like a user picking one. */
    private object FakeSources : AttachmentSources {
        @Composable
        override fun rememberPicker(onPicked: (PickedFile) -> Unit): AttachmentPicker {
            val deliver by rememberUpdatedState(onPicked)
            return object : AttachmentPicker {
                override val canTakePhoto = false

                override fun takePhoto() = Unit

                override fun pickPicture() = Unit

                override fun pickFile() =
                    deliver(PickedFile("receipt.pdf", "application/pdf", 2048) { ByteArray(2048) })
            }
        }
    }

    @Test
    fun addAFileInTheEditor() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            val list =
                runBlocking {
                    data.session.commands.lists
                        .create(ListDraft("Repairs"))
                }
            runBlocking {
                data.session.commands.tasks
                    .create(list, TaskDraft("Fix the tap"))
            }
            val vm =
                ListDetailViewModel(
                    data.session,
                    list,
                    data.preferences,
                    data.clock,
                    { TimeZone.UTC },
                    flowOf(data.clock.now),
                )
            setContent {
                TohoopTheme {
                    CompositionLocalProvider(LocalAttachmentSources provides FakeSources) {
                        ListDetailScreen(vm, onBack = {}, onOpenList = {})
                    }
                }
            }
            onNodeWithText("Fix the tap").performClick()
            onNodeWithText("Add file").performScrollTo().performClick()
            waitUntil(timeoutMillis = 5_000) {
                vm.state.value.editor
                    ?.attachments
                    ?.isNotEmpty() == true
            }
            onNodeWithText("receipt.pdf").performScrollTo().assertIsDisplayed()
            // 2048 bytes: base 1000 and rounded up, as every size in the app (ADR-0034).
            onNodeWithText("3 kB").assertIsDisplayed()
            onNodeWithContentDescription("Remove receipt.pdf").assertIsDisplayed()
            onNodeWithText("Save").performClick()
            onNodeWithContentDescription("1 attachment").assertIsDisplayed()
        }
}
