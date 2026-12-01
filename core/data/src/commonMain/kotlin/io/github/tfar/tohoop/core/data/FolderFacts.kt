package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.Scheduler
import io.github.tfar.tohoop.core.sync.RemoteEntry
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.sync.RemoteStore
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

/** What a shared folder holds, from the local state (ADR-0034). */
public data class FolderFacts(
    val lists: Int,
    val tasks: Int,
    /** One-time tasks not done, and repeating tasks due today or overdue (#23). */
    val open: Int,
    /** Done one-time tasks, plus completions of repeating tasks, folded ones included (ADR-0003). */
    val done: Int,
    val people: Int,
    val devices: Int,
)

/** The facts of [view] at [now]. Pure, so tests call it directly. */
public fun folderFacts(
    view: RepositoryView,
    now: Instant,
    timeZone: TimeZone,
): FolderFacts =
    FolderFacts(
        lists = view.lists.size,
        tasks = view.tasks.size,
        open = view.tasks.values.count { Scheduler.isOpen(it, view.completions, now, timeZone) },
        done =
            view.tasks.values.count { it.recurrence == null && it.done } +
                view.completions.size +
                view.folded.sumOf { it.count },
        people = view.users.size,
        devices = view.devices.size,
    )

/** The files of a shared folder on the server (ADR-0034). */
public data class FolderFileStats(
    val files: Int,
    val bytes: Long,
)

/** Reads [FolderFileStats] from the server when asked. */
public fun interface FolderFiles {
    /** The current numbers, or null if the server cannot be reached. */
    public suspend fun stats(): FolderFileStats?

    public companion object {
        /** No server, for tests and previews: the numbers are always unknown. */
        public val None: FolderFiles = FolderFiles { null }
    }
}

/**
 * Walks the folder on [remote], one listing per folder level. The server is untrusted, so the
 * walk stops after [MAX_FOLDERS] folders and reports the numbers as unknown.
 */
internal class RemoteFolderFiles(
    private val remote: RemoteStore,
) : FolderFiles {
    override suspend fun stats(): FolderFileStats? {
        var files = 0
        var bytes = 0L
        var visited = 0
        val pending = ArrayDeque(listOf(""))
        while (pending.isNotEmpty() && visited < MAX_FOLDERS) {
            visited++
            val folder = pending.removeFirst()
            for (entry in entries(folder) ?: return null) {
                val path = if (folder.isEmpty()) entry.name else "$folder/${entry.name}"
                if (entry.isDirectory) {
                    pending += path
                } else {
                    files++
                    bytes += entry.size ?: 0
                }
            }
        }
        // Folders left over: the walk hit the limit, so the numbers would be wrong.
        return FolderFileStats(files, bytes).takeIf { pending.isEmpty() }
    }

    /** The entries of [folder]: empty if it is missing, null if the server cannot answer. */
    private suspend fun entries(folder: String): List<RemoteEntry>? =
        when (val result = remote.list(folder)) {
            is RemoteResult.Ok -> result.value
            RemoteResult.NotFound -> emptyList()
            else -> null
        }

    private companion object {
        const val MAX_FOLDERS = 1000
    }
}
