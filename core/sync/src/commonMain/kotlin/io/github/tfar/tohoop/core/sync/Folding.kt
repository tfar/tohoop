package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.Completion
import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.CompletionStats
import io.github.tfar.tohoop.core.model.FoldedCount
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth

/** Folds old completions into monthly occurrence credits (ADR-0003 rule 3, ADR-0011 rule 5). */
internal object Folding {
    /** [existing] plus the occurrences of [completions], one credit per user, by month in UTC. */
    fun add(
        existing: List<FoldedDto>,
        completions: Collection<Op.Complete>,
    ): List<FoldedDto> {
        val credits =
            existing
                .groupingBy {
                    Key(it.task, it.user, it.month)
                }.fold(0) { sum, entry -> sum + entry.count }
                .toMutableMap()
        val asCompletions =
            completions.map {
                Completion(CompletionId(it.hlc.encode()), it.task, it.author, it.hlc.node, it.at)
            }
        for (occurrence in CompletionStats.occurrences(asCompletions)) {
            val month =
                occurrence.at
                    .toLocalDateTime(TimeZone.UTC)
                    .date.yearMonth
                    .toString()
            occurrence.users.forEach { user ->
                val key = Key(occurrence.taskId.value, user.value, month)
                credits[key] = (credits[key] ?: 0) + 1
            }
        }
        return credits.entries
            .map { (key, count) -> FoldedDto(key.task, key.user, key.month, count) }
            .sortedWith(compareBy({ it.month }, { it.task }, { it.user }))
    }

    fun toModel(folded: List<FoldedDto>): List<FoldedCount> =
        folded.map { FoldedCount(TaskId(it.task), UserId(it.user), YearMonth.parse(it.month), it.count) }

    private data class Key(
        val task: String,
        val user: String,
        val month: String,
    )
}
