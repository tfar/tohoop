package io.github.tfar.tohoop.core.ui

import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.color_blue
import io.github.tfar.tohoop.core.ui.resources.color_red
import kotlin.test.Test
import kotlin.test.assertEquals

class CountTextTest {
    @Test
    fun oneOnlyForExactlyOne() {
        val one = Res.string.color_red
        val other = Res.string.color_blue
        assertEquals(one, pluralForm(1, one, other))
        listOf(0, 2, 11, 21, 101).forEach { assertEquals(other, pluralForm(it, one, other), "count $it") }
    }
}
