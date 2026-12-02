package io.github.tfar.tohoop.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** Sizes of the shared folder facts (ADR-0034) and attachments: base 1000, small files never "0 kB". */
class ByteSizeTest {
    @Test
    fun unitsAndRounding() {
        assertEquals(SizeUnit.KB to 0.0, byteSize(0))
        assertEquals(SizeUnit.KB to 1.0, byteSize(224))
        assertEquals(SizeUnit.KB to 999.0, byteSize(998_500))
        assertEquals(SizeUnit.MB to 1.5, byteSize(1_500_000))
        assertEquals(SizeUnit.GB to 2.0, byteSize(2_000_000_000))
    }
}
