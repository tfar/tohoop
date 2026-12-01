package io.github.tfar.tohoop.feature.stats

import kotlin.test.Test
import kotlin.test.assertEquals

class HeatMapLevelTest {
    @Test
    fun levelsAreRelativeToTheBusiestDay() {
        assertEquals(listOf(0, 1, 2, 3, 4), listOf(0, 1, 4, 6, 8).map { level(it, 8) })
        assertEquals(4, level(1, 1))
        assertEquals(0, level(0, 0))
    }
}
