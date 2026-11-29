package io.github.tfar.tohoop.core.model

import kotlin.time.Instant

/** A title a task had, also of done and deleted tasks, with the last time the task changed. */
public data class PastTitle(
    val title: String,
    val listId: ListId,
    val lastUsed: Instant,
)

/** Suggests titles from earlier tasks while the user types a new one. */
public object TitleSuggestions {
    public const val LIMIT: Int = 5

    /**
     * Titles from [past] in [lists] that contain [input], without those in [exclude] (for
     * example the open tasks). Titles that start with the input come first; then the most
     * used, then the most recent. Case and spaces at the ends do not count.
     */
    public fun suggest(
        input: String,
        past: List<PastTitle>,
        lists: Set<ListId>,
        exclude: Set<String>,
        limit: Int = LIMIT,
    ): List<String> {
        val query = input.trim().lowercase()
        if (query.isEmpty()) return emptyList()
        val excluded = exclude.mapTo(mutableSetOf()) { it.trim().lowercase() }
        return past
            .filter { it.listId in lists && it.title.isNotBlank() }
            .groupBy { it.title.trim().lowercase() }
            .filterKeys { key -> query in key && key !in excluded && key != query }
            .map { (key, uses) ->
                Candidate(
                    key.startsWith(query),
                    uses.size,
                    uses.maxOf { it.lastUsed },
                    uses.maxBy { it.lastUsed }.title.trim(),
                )
            }.sortedWith(
                compareByDescending<Candidate> { it.prefix }
                    .thenByDescending { it.count }
                    .thenByDescending { it.lastUsed },
            ).take(limit)
            .map { it.title }
    }

    private data class Candidate(
        val prefix: Boolean,
        val count: Int,
        val lastUsed: Instant,
        val title: String,
    )
}
