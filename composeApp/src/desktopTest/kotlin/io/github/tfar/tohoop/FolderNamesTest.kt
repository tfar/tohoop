package io.github.tfar.tohoop

import io.github.tfar.tohoop.core.data.FolderInfo
import io.github.tfar.tohoop.main.sameNames
import kotlin.test.Test
import kotlin.test.assertEquals

/** ADR-0031: only folders with the same name get the server and path as a second line. */
class FolderNamesTest {
    private fun folder(
        id: String,
        name: String,
    ) = FolderInfo(id, name, active = false)

    @Test
    fun onlyDuplicatesAreMarked() {
        val folders = listOf(folder("a", "Tohoop"), folder("b", "Familie"), folder("c", " tohoop "), folder("d", "WG"))
        assertEquals(setOf("a", "c"), sameNames(folders))
        assertEquals(emptySet(), sameNames(folders.take(2)))
    }
}
