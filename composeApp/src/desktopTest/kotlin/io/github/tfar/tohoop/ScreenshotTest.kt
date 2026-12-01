package io.github.tfar.tohoop

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.PlatformInfo
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.FolderLooks
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import io.github.tfar.tohoop.feature.lists.AllTasksScreen
import io.github.tfar.tohoop.feature.lists.AllTasksViewModel
import io.github.tfar.tohoop.feature.lists.FolderSource
import io.github.tfar.tohoop.feature.lists.ListsScreen
import io.github.tfar.tohoop.feature.lists.ListsViewModel
import io.github.tfar.tohoop.feature.people.PeopleScreen
import io.github.tfar.tohoop.feature.people.PeopleViewModel
import io.github.tfar.tohoop.feature.settings.SettingsScreen
import io.github.tfar.tohoop.feature.settings.SettingsViewModel
import io.github.tfar.tohoop.feature.stats.StatsScreen
import io.github.tfar.tohoop.feature.stats.StatsViewModel
import io.github.tfar.tohoop.feature.tasks.ListDetailScreen
import io.github.tfar.tohoop.feature.tasks.ListDetailViewModel
import io.github.tfar.tohoop.ui.theme.TohoopTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import java.util.Locale
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Renders key screens in all app languages, light and dark (AGENTS.md §8.1). The test fails on
 * an exception (for example a missing translation or plural rule) or a blank image. The images
 * go to `build/screenshots` for review; CI uploads them. There is no golden image comparison:
 * font rendering differs between macOS and the Linux CI runner.
 *
 * Experimental APIs, approved for test code only on 2026-11-28: ImageComposeScene
 * (ExperimentalComposeUiApi) and Dispatchers.setMain (ExperimentalCoroutinesApi).
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ScreenshotTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var originalLocale: Locale
    private val output = File("build/screenshots").apply { mkdirs() }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        originalLocale = Locale.getDefault()
    }

    @AfterTest
    fun tearDown() {
        Locale.setDefault(originalLocale)
        Dispatchers.resetMain()
    }

    @Test
    fun keyScreensRenderInAllLanguagesAndThemes() =
        runTest(dispatcher) {
            val data = SampleData(dispatcher).apply { fill() }
            val folders = allFolders(data)
            val screens = keyScreens(data, folders)
            for (language in listOf("en", "de", "nds")) {
                Locale.setDefault(Locale.forLanguageTag(language))
                for (dark in listOf(false, true)) {
                    for ((name, screen) in screens) {
                        val image = render { TohoopTheme(darkTheme = dark) { screen() } }
                        val file = File(output, "$name-$language-${if (dark) "dark" else "light"}.png")
                        file.writeBytes(checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).bytes)
                        assertTrue(image.hasContent(), "blank image: ${file.name}")
                    }
                }
            }
        }

    /** The screens of the screenshot test, with sample data at a fixed time. */
    private fun keyScreens(
        data: SampleData,
        folders: List<FolderSource>,
    ): Map<String, @Composable () -> Unit> =
        mapOf<String, @Composable () -> Unit>(
            "lists" to
                {
                    ListsScreen(
                        listsOf(data, listOf(FolderSource(data.session))),
                        onOpenList = {},
                    )
                },
            // ADR-0032: three folders with three looks, to check the marks in both themes.
            "all-folders" to
                {
                    ListsScreen(
                        listsOf(data, folders),
                        onOpenList = {},
                    )
                },
            "shopping" to { ListDetailScreen(detail(data, data.shopping.value), onBack = {}, onOpenList = {}) },
            "household" to
                { ListDetailScreen(detail(data, data.household.value), onBack = {}, onOpenList = {}) },
            "settings" to {
                SettingsScreen(
                    SettingsViewModel(
                        DeviceSettings.InMemory(),
                        offlineUpdateChecker(data.clock),
                        PlatformInfo("macOS"),
                    ) { },
                    onBack = {},
                )
            },
            "all-tasks" to {
                AllTasksScreen(allTasksOf(data), onOpenList = { _, _ -> }, onBack = {})
            },
            "stats" to { StatsScreen(StatsViewModel(data.session, data.clock, TimeZone.UTC), onBack = {}) },
            "people" to
                {
                    PeopleScreen(
                        PeopleViewModel(data.session, data.clock, Random(1), flowOf(data.clock.now)),
                        onBack = {},
                    )
                },
            "add-device" to {
                val viewModel =
                    PeopleViewModel(
                        data.session,
                        data.clock,
                        Random(1),
                        flowOf(data.clock.now),
                    ).also { it.onAddDevice() }
                PeopleScreen(viewModel, onBack = {})
            },
            "notifications" to {
                val viewModel = detail(data, data.household.value).also { it.notifications.onOpen() }
                ListDetailScreen(viewModel, onBack = {}, onOpenList = {})
            },
        )

    private fun detail(
        data: SampleData,
        id: String,
    ) = ListDetailViewModel(
        data.session,
        io.github.tfar.tohoop.core.model
            .ListId(id),
        data.preferences,
        data.clock,
        { TimeZone.of("Europe/Berlin") },
        flowOf(data.clock.now),
    )

    private fun render(content: @Composable () -> Unit): Image =
        ImageComposeScene(
            width = PHONE_WIDTH_PX,
            height = PHONE_HEIGHT_PX,
            density = Density(2f),
            content = content,
        ).use { scene ->
            // Several frames: resources and state load asynchronously.
            repeat(FRAMES) { scene.render(it * FRAME_NANOS) }
            scene.render(FRAMES * FRAME_NANOS)
        }

    /** True if the image has more than one color, so something was drawn. */
    private fun Image.hasContent(): Boolean {
        val bitmap =
            org.jetbrains.skia.Bitmap
                .makeFromImage(this)
        val first = bitmap.getColor(0, 0)
        return (0 until width step SAMPLE_STEP).any { x ->
            (0 until height step SAMPLE_STEP).any { y ->
                bitmap.getColor(x, y) !=
                    first
            }
        }
    }

    private companion object {
        const val PHONE_WIDTH_PX = 824
        const val PHONE_HEIGHT_PX = 1520
        const val FRAMES = 5
        const val FRAME_NANOS = 100_000_000L
        const val SAMPLE_STEP = 8
    }

    /** The sample folder and two more, each with its own look (ADR-0032). */
    private suspend fun allFolders(data: SampleData): List<FolderSource> {
        var next = 0

        fun folder(id: String) =
            inMemorySession(FakeRemoteStore.withRepository(), data.clock, dispatcher, { "$id-${++next}" })
                .let { it.copy(account = it.account.copy(localId = id)) }
        val flat = folder("wg")
        flat.commands.lists.create(ListDraft("Einkauf", "🛒", ColorToken("green"), ListKind.SHOPPING))
        flat.commands.lists.create(ListDraft("Putzplan", "🧹", null, ListKind.HOUSEHOLD))
        val club = folder("club")
        club.commands.lists.create(ListDraft("Training", "⚽", null, ListKind.PLAIN))
        val looks = FolderLooks.resolve(listOf(null, null, null))
        return listOf(
            FolderSource(data.session, "Familie", looks[0]),
            FolderSource(flat, "WG", looks[1]),
            FolderSource(club, "Verein", looks[2]),
        )
    }

    /** The overview at the sample time, so the open counts do not depend on the test day (#23). */
    private fun listsOf(
        data: SampleData,
        folders: List<FolderSource>,
    ) = ListsViewModel(folders, data.preferences, data.clock, { TimeZone.UTC }, flowOf(data.clock.now))

    /** All open tasks at the sample time (ADR-0035). */
    private fun allTasksOf(data: SampleData) =
        AllTasksViewModel(listOf(FolderSource(data.session)), data.clock, { TimeZone.UTC }, flowOf(data.clock.now))
}
