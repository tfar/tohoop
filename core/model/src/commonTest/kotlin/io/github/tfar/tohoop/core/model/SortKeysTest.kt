package io.github.tfar.tohoop.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SortKeysTest {
    @Test
    fun eachKeySortsAfterTheLastOne() {
        var key: String? = null
        repeat(200) {
            val next = SortKeys.after(key)
            key?.let { assertTrue(next > it, "'$next' must sort after '$it'") }
            key = next
        }
    }

    @Test
    fun firstKeyAndForeignCharacters() {
        assertEquals("n", SortKeys.after(null))
        assertEquals("n", SortKeys.after(""))
        assertEquals("zn", SortKeys.after("z"))
        assertTrue(SortKeys.after("B?!") > "")
        assertEquals("o", SortKeys.afterAll(listOf("a", "n", "b")))
    }
}
