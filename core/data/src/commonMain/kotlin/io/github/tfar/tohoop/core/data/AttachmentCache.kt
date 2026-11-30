package io.github.tfar.tohoop.core.data

import kotlin.time.Clock

/**
 * The download cache of attachments (ADR-0029): at most [limit] bytes; the least recently
 * used files go first. Last use is kept in a small index file, so the order survives restarts.
 * Not thread-safe: call it from one dispatcher.
 */
internal class AttachmentCache(
    private val files: AttachmentFiles,
    private val clock: Clock,
    private val limit: Long = LIMIT,
) {
    /** Stores [bytes] as [name], trims the cache and returns the file path. */
    fun put(
        name: String,
        bytes: ByteArray,
    ): String {
        files.write(FileArea.CACHE, name, bytes)
        used(name)
        trim(keep = name)
        return checkNotNull(files.path(FileArea.CACHE, name)) { "The cache lost a file it just wrote" }
    }

    /** The path of a cached file, marked as used now; null if it is not cached. */
    fun touch(name: String): String? = files.path(FileArea.CACHE, name)?.also { used(name) }

    private fun used(name: String) {
        val index = index() + (name to clock.now().toEpochMilliseconds())
        writeIndex(index)
    }

    private fun trim(keep: String) {
        val index = index()
        val cached = files.names(FileArea.CACHE).filter { it != INDEX }
        val total = cached.sumOf { files.size(FileArea.CACHE, it) ?: 0 }
        if (total <= limit) return
        // Never used files first (by name: ids start with their creation time), then by last use.
        val candidates = cached.filter { it != keep }.sortedWith(compareBy({ index[it] ?: 0L }, { it }))
        val freed = candidates.map { files.size(FileArea.CACHE, it) ?: 0 }.runningReduce(Long::plus)
        // Remove just enough of the oldest files to get under the limit.
        val count = freed.indexOfFirst { total - it <= limit }.let { if (it < 0) candidates.size else it + 1 }
        val removed = candidates.take(count)
        removed.forEach { files.delete(FileArea.CACHE, it) }
        writeIndex(index - removed.toSet())
    }

    private fun index(): Map<String, Long> =
        files
            .read(FileArea.CACHE, INDEX)
            ?.decodeToString()
            ?.lineSequence()
            ?.mapNotNull { line ->
                line.split('\t').takeIf { it.size == 2 }?.let { (n, t) ->
                    t.toLongOrNull()?.let {
                        n to
                            it
                    }
                }
            }?.toMap()
            .orEmpty()

    private fun writeIndex(index: Map<String, Long>) {
        files.write(
            FileArea.CACHE,
            INDEX,
            index.entries.joinToString("\n") { "${it.key}\t${it.value}" }.encodeToByteArray(),
        )
    }

    companion object {
        /** 200 MB (ADR-0029). */
        const val LIMIT: Long = 200L * 1024 * 1024

        /** Not an attachment id: ids have no dot at the start. */
        const val INDEX = ".lru"
    }
}
