package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.TimeEntry
import io.github.tfar.tohoop.core.model.UserId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/** The `timeLog` elements of ADR-0053: other devices' elements are untrusted. */
class TimeEntryCodecTest {
    @Test
    fun aStretchSurvivesTheRoundTripAndKeepsItsElement() {
        val entry =
            TimeEntry(
                "e1",
                UserId("anna"),
                Instant.parse("2026-12-04T10:00:00Z"),
                Instant.parse("2026-12-04T10:30:00Z"),
            )
        val element = TimeEntryCodec.encode(entry)
        assertEquals(entry.copy(element = element), TimeEntryCodec.decode(element))
        val running = entry.copy(end = null)
        assertEquals(null, TimeEntryCodec.decode(TimeEntryCodec.encode(running))?.end)
    }

    @Test
    fun malformedElementsAreIgnored() {
        assertNull(TimeEntryCodec.decode("not json"))
        assertNull(TimeEntryCodec.decode("""{"id":"e","user":"a","start":"yesterday"}"""))
        assertNull(TimeEntryCodec.decode("""{"id":"","user":"a","start":"2026-12-04T10:00:00Z"}"""))
        assertNull(
            TimeEntryCodec.decode(
                """{"id":"e","user":"a","start":"2026-12-04T10:00:00Z","end":"2026-12-04T09:00:00Z"}""",
            ),
            "an end before the start",
        )
        assertEquals(
            "e",
            TimeEntryCodec.decode("""{"id":"e","user":"a","start":"2026-12-04T10:00:00Z","extra":1}""")?.id,
            "unknown keys from newer apps are fine",
        )
    }
}
