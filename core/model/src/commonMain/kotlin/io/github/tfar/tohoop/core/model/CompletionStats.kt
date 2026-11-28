package io.github.tfar.tohoop.core.model

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * One occurrence of doing a task. Completions of the same task close together merge into
 * one occurrence, and every user in it gets credit (ADR-0005 rule 5).
 */
public data class Occurrence(
    val taskId: TaskId,
    val at: Instant,
    val users: Set<UserId>,
    val completions: List<CompletionId>,
)

public object CompletionStats {
    /** ADR-0005: completions within 30 minutes of each other merge into one occurrence. */
    public val DEFAULT_MERGE_WINDOW: Duration = 30.minutes

    /**
     * Groups [completions] into occurrences per task. A completion joins the current
     * occurrence if it is at most [window] after the occurrence's first completion.
     * The result is sorted by time, then by task id.
     */
    public fun occurrences(
        completions: Collection<Completion>,
        window: Duration = DEFAULT_MERGE_WINDOW,
    ): List<Occurrence> =
        completions
            .groupBy { it.taskId }
            .flatMap { (taskId, ofTask) ->
                groupTask(taskId, ofTask.sortedWith(compareBy<Completion> { it.at }.thenBy { it.id.value }), window)
            }.sortedWith(compareBy<Occurrence> { it.at }.thenBy { it.taskId.value })

    /** How many occurrences each user has credit for. */
    public fun countByUser(occurrences: Collection<Occurrence>): Map<UserId, Int> =
        occurrences.flatMap { it.users }.groupingBy { it }.eachCount()

    private fun groupTask(
        taskId: TaskId,
        sorted: List<Completion>,
        window: Duration,
    ): List<Occurrence> {
        val result = mutableListOf<Occurrence>()
        var group = mutableListOf<Completion>()
        for (completion in sorted) {
            val first = group.firstOrNull()
            if (first != null && completion.at - first.at > window) {
                result += group.toOccurrence(taskId)
                group = mutableListOf()
            }
            group += completion
        }
        if (group.isNotEmpty()) result += group.toOccurrence(taskId)
        return result
    }

    private fun List<Completion>.toOccurrence(taskId: TaskId) =
        Occurrence(
            taskId = taskId,
            at = first().at,
            users = mapTo(linkedSetOf()) { it.userId },
            completions = map { it.id },
        )
}
