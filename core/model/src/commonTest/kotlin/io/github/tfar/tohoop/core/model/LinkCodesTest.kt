package io.github.tfar.tohoop.core.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class LinkCodesTest {
    @Test
    fun generatedCodesUseTheSafeAlphabet() {
        val random = Random(42)
        repeat(200) {
            val code = LinkCodes.generate(random)
            assertEquals(LinkCodes.LENGTH, code.length)
            assertTrue(code.all { it in LinkCodes.ALPHABET })
            assertEquals(code, LinkCodes.normalize(code))
        }
    }

    @Test
    fun generatedCodesHaveNoVowelsSoTheyCannotSpellWords() {
        // Regression: a code showed "HTP SUX" on the People screen.
        val random = Random(7)
        repeat(2_000) {
            val code = LinkCodes.generate(random)
            assertTrue(code.none { it in "AEIOUY" }, code)
        }
    }

    @Test
    fun codesWithVowelsFromOlderVersionsStillWork() {
        // Older app versions still write codes from the full alphabet (ADR-0015).
        assertEquals("SAUE23", LinkCodes.normalize("saue23"))
    }

    @Test
    fun typedInputIsForgiving() {
        assertEquals("AB2C3D", LinkCodes.normalize(" ab2-c3d "))
        assertNull(LinkCodes.normalize("AB0CD1")) // 0 and 1 are not in the alphabet
        assertNull(LinkCodes.normalize("ABC"))
        assertNull(LinkCodes.normalize("ABCDEFG"))
        assertNull(LinkCodes.normalize("AB*CDE"))
    }

    @Test
    fun uriRoundTrip() {
        val request = LinkRequest("4f1c2d3e-aaaa-bbbb-cccc-1234567890ab", UserId("usr-1234"), "K7P2QX")
        assertEquals(request, LinkCodes.parseUri(LinkCodes.toUri(request)))
    }

    @Test
    fun uriParsingRejectsForeignOrMaliciousInput() {
        listOf(
            "https://evil.example/link?v=1&repo=r&user=u&code=K7P2QX",
            "tohoop://link?v=2&repo=r&user=u&code=K7P2QX",
            "tohoop://link?v=1&repo=r&user=../../etc&code=K7P2QX",
            "tohoop://link?v=1&repo=r&user=u&code=SHORT",
            "tohoop://link?v=1&repo=r&code=K7P2QX",
            "tohoop://link?v=1&repo=" + "r".repeat(600) + "&user=u&code=K7P2QX",
        ).forEach { assertNull(LinkCodes.parseUri(it), it) }
    }

    @Test
    fun offersExpire() {
        val offer = LinkOffer("K7P2QX", Instant.parse("2026-11-28T10:15:00Z"))
        assertTrue(offer.isValidAt(Instant.parse("2026-11-28T10:14:59Z")))
        assertEquals(false, offer.isValidAt(Instant.parse("2026-11-28T10:15:00Z")))
    }
}
