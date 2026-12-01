package io.github.tfar.tohoop.feature.lists

import io.github.tfar.tohoop.core.data.FolderInfo
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.FolderPattern
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Which folders the merged overview shows (ADR-0032). */
class OverviewSourcesTest {
    private val dispatcher = StandardTestDispatcher()
    private val family = inMemorySession(FakeRemoteStore.withRepository(), FakeClock(), dispatcher, { "f" })
    private val flat =
        inMemorySession(FakeRemoteStore.withRepository(), FakeClock(), dispatcher, { "w" })
            .let { it.copy(account = it.account.copy(localId = "wg")) }
    private val teal = FolderLook(ColorToken("teal"), FolderPattern.SOLID)
    private val orange = FolderLook(ColorToken("orange"), FolderPattern.STRIPES)
    private val folders =
        listOf(
            FolderInfo(family.account.localId, "Familie", active = true, look = teal),
            FolderInfo("wg", "WG", active = false, look = orange),
        )

    private fun sources(
        list: List<FolderInfo>,
        all: Boolean,
    ) = overviewSources(MutableStateFlow(list), MutableStateFlow(all)) { listOf(family, flat) }

    @Test
    fun allFoldersGivesEachOpenFolderInFolderOrderWithNameAndLook() =
        runTest(dispatcher) {
            val result = checkNotNull(sources(folders, all = true).first())
            assertEquals(listOf("Familie" to teal, "WG" to orange), result.map { it.name to it.look })
            assertEquals(listOf(family.account.localId, "wg"), result.map { it.folder })
        }

    @Test
    fun oneFolderOrAllFoldersOffShowsOneFolder() =
        runTest(dispatcher) {
            assertNull(sources(folders, all = false).first())
            assertNull(sources(folders.take(1), all = true).first())
        }

    @Test
    fun aFolderWithoutAnOpenSessionIsLeftOut() =
        runTest(dispatcher) {
            val closed = folders + FolderInfo("gone", "Alt", active = false)
            assertEquals(listOf("Familie", "WG"), sources(closed, all = true).first()?.map { it.name })
        }
}
