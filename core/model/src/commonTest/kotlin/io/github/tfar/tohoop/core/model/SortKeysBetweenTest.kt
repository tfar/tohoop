package io.github.tfar.tohoop.core.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SortKeysBetweenTest {
    @Test
    fun aKeyBetweenTwoKeysSortsBetweenThem() {
        assertEquals("o", SortKeys.between(null, null)?.let { SortKeys.after("n") })
        listOf("n" to "p", "n" to "o", "nz" to "o", "z" to null, null to "n", "c" to "cb").forEach { (low, high) ->
            val key = checkNotNull(SortKeys.between(low, high)) { "$low..$high" }
            assertTrue(low == null || key > low, "$key > $low")
            assertTrue(high == null || key < high, "$key < $high")
        }
    }

    @Test
    fun noKeyFitsBelowA() {
        assertNull(SortKeys.between(null, "a"))
        assertNull(SortKeys.between("p", "n"), "bounds in the wrong order")
    }

    @Test
    fun repeatedMovesKeepWorking() {
        val random = Random(7)
        val keys = SortKeys.spread(10).toMutableList()
        repeat(500) {
            val index = random.nextInt(keys.size + 1)
            val key = SortKeys.between(keys.getOrNull(index - 1), keys.getOrNull(index)) ?: return@repeat
            keys.add(index, key)
            assertEquals(keys.sorted(), keys, "insert at $index")
        }
        assertEquals(keys.toSet().size, keys.size)
    }

    @Test
    fun spreadKeysAreSorted() {
        val keys = SortKeys.spread(40)
        assertEquals(keys.sorted(), keys)
        assertEquals(40, keys.toSet().size)
    }
}
