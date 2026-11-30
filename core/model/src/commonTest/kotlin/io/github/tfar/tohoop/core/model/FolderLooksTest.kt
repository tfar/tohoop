package io.github.tfar.tohoop.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

/** ADR-0032: folders without a chosen look get one that no other folder uses. */
class FolderLooksTest {
    private fun look(
        color: String,
        pattern: FolderPattern,
    ) = FolderLook(ColorToken(color), pattern)

    @Test
    fun foldersWithoutALookGetDifferentColorsAndPatterns() {
        val looks = FolderLooks.resolve(listOf(null, null, null))
        assertEquals(
            listOf(
                look("teal", FolderPattern.SOLID),
                look("orange", FolderPattern.STRIPES),
                look("purple", FolderPattern.DOTS),
            ),
            looks,
        )
    }

    @Test
    fun chosenLooksStayAndAreNotGivenAgain() {
        val chosen = look("teal", FolderPattern.STRIPES)
        val looks = FolderLooks.resolve(listOf(null, chosen))
        assertEquals(chosen, looks[1])
        assertEquals(look("purple", FolderPattern.DOTS), looks[0], "teal and stripes are taken; orange has stripes")
    }

    @Test
    fun manyFoldersStillGetLooksAndThePatternNamesRoundTrip() {
        val looks = FolderLooks.resolve(List(12) { null })
        assertEquals(12, looks.toSet().size, "all different")
        FolderPattern.entries.forEach { assertEquals(it, FolderPattern.fromWire(it.wire)) }
        assertEquals(null, FolderPattern.fromWire("hexagons"))
    }
}
