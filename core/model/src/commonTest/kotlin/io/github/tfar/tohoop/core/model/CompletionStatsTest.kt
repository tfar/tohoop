package io.github.tfar.tohoop.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class CompletionStatsTest {
    private val start = Instant.parse("2026-11-28T10:00:00Z")

    private fun done(
        id: String,
        task: String,
        user: String,
        at: Instant,
    ) = Completion(CompletionId(id), TaskId(task), UserId(user), DeviceId("dev_$user"), at)

    @Test
    fun completionsWithinWindowMergeAndCreditEveryone() {
        val occurrences =
            CompletionStats.occurrences(
                listOf(done("1", "t", "anna", start), done("2", "t", "ben", start + 30.minutes)),
            )
        assertEquals(1, occurrences.size)
        assertEquals(setOf(UserId("anna"), UserId("ben")), occurrences.single().users)
        assertEquals(start, occurrences.single().at)
    }

    @Test
    fun completionJustOutsideWindowStartsNewOccurrence() {
        val occurrences =
            CompletionStats.occurrences(
                listOf(done("1", "t", "anna", start), done("2", "t", "ben", start + 30.minutes + 1.seconds)),
            )
        assertEquals(2, occurrences.size)
    }

    @Test
    fun windowCountsFromFirstCompletionNotFromPrevious() {
        val occurrences =
            CompletionStats.occurrences(
                listOf(
                    done("1", "t", "a", start),
                    done("2", "t", "b", start + 20.minutes),
                    done(
                        "3",
                        "t",
                        "c",
                        start + 40.minutes,
                    ),
                ),
            )
        assertEquals(listOf(listOf("1", "2"), listOf("3")), occurrences.map { o -> o.completions.map { it.value } })
    }

    @Test
    fun differentTasksNeverMerge() {
        val occurrences = CompletionStats.occurrences(listOf(done("1", "t1", "a", start), done("2", "t2", "a", start)))
        assertEquals(2, occurrences.size)
    }

    @Test
    fun countsPerUser() {
        val occurrences =
            CompletionStats.occurrences(
                listOf(
                    done("1", "t", "anna", start),
                    done("2", "t", "anna", start + 5.minutes), // same occurrence, counted once
                    done("3", "t", "ben", start + 1.minutes),
                    done("4", "t", "anna", start + 120.minutes),
                ),
            )
        assertEquals(mapOf(UserId("anna") to 2, UserId("ben") to 1), CompletionStats.countByUser(occurrences))
    }
}
