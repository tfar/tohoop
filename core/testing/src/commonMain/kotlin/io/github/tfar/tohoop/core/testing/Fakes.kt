package io.github.tfar.tohoop.core.testing

import io.github.tfar.tohoop.core.sync.RemoteEntry
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.sync.RemoteStore
import io.github.tfar.tohoop.core.sync.RepositoryLayout
import io.github.tfar.tohoop.core.sync.ServerClock
import io.github.tfar.tohoop.core.sync.TaggedContent
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/** A clock that tests move by hand. */
public class FakeClock(
    public var now: Instant = Instant.parse("2026-11-28T10:00:00Z"),
) : Clock {
    override fun now(): Instant = now

    public fun advance(by: Duration = 1.milliseconds) {
        now += by
    }
}

/**
 * In-memory [RemoteStore]. Folder tags change when any file below the folder changes, like
 * Nextcloud folder ETags.
 */
public class FakeRemoteStore : RemoteStore {
    private val files = mutableMapOf<String, Pair<ByteArray, Long>>()
    private var version = 0L

    private val gate = RequestGate()

    /** Paths for which every request fails with [RemoteResult.Unavailable]. */
    public val unavailable: MutableSet<String> get() = gate.unavailable

    /** If true, [createNew] stores the file but reports a network error (a lost response). */
    public var loseNextCreateResponse: Boolean = false

    public val requestCount: Int get() = gate.count

    /** What the server clock said at the last response (ADR-0027). Null: no `Date` header. */
    override var serverClock: ServerClock? = null

    public fun put(
        path: String,
        content: ByteArray,
    ) {
        files[path] = content to ++version
    }

    /** Removes a file without a request, for test setup. */
    public fun remove(path: String) {
        files.remove(path)
        version++
    }

    public fun paths(): Set<String> = files.keys.toSet()

    public fun content(path: String): ByteArray? = files[path]?.first

    override suspend fun folderTag(path: String): RemoteResult<String> =
        gate.request(path) {
            val below = files.filterKeys { isBelow(it, path) }
            if (below.isEmpty() &&
                path.isNotEmpty()
            ) {
                RemoteResult.NotFound
            } else {
                RemoteResult.Ok("v${below.values.maxOfOrNull { it.second } ?: 0}-${below.size}")
            }
        }

    override suspend fun list(path: String): RemoteResult<List<RemoteEntry>> =
        gate.request(path) {
            val prefix = if (path.isEmpty()) "" else "$path/"
            val children = files.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
            if (children.isEmpty()) {
                RemoteResult.NotFound
            } else {
                RemoteResult.Ok(
                    children
                        .map { rest ->
                            val isDirectory = '/' in rest
                            // Like getcontentlength: files have a size, folders do not.
                            val size =
                                if (isDirectory) {
                                    null
                                } else {
                                    files
                                        .getValue(prefix + rest)
                                        .first.size
                                        .toLong()
                                }
                            RemoteEntry(rest.substringBefore('/'), isDirectory, size)
                        }.distinct(),
                )
            }
        }

    override suspend fun read(path: String): RemoteResult<ByteArray> =
        gate.request(path) {
            files[path]?.let { RemoteResult.Ok(it.first.copyOf()) } ?: RemoteResult.NotFound
        }

    override suspend fun createNew(
        path: String,
        content: ByteArray,
    ): RemoteResult<Unit> =
        gate.request(path) {
            when {
                path in files -> {
                    RemoteResult.AlreadyExists
                }

                loseNextCreateResponse -> {
                    loseNextCreateResponse = false
                    put(path, content.copyOf())
                    RemoteResult.Unavailable("Connection reset")
                }

                else -> {
                    put(path, content.copyOf())
                    RemoteResult.Ok(Unit)
                }
            }
        }

    override suspend fun readTagged(path: String): RemoteResult<TaggedContent> =
        gate.request(path) {
            files[path]?.let { (content, version) -> RemoteResult.Ok(TaggedContent(content.copyOf(), "\"$version\"")) }
                ?: RemoteResult.NotFound
        }

    /** Like a WebDAV server: the tag is the file version, so any write changes it. */
    override suspend fun replace(
        path: String,
        content: ByteArray,
        ifMatch: String?,
    ): RemoteResult<Unit> =
        gate.request(path) {
            val current = files[path]?.let { "\"${it.second}\"" }
            if (current == ifMatch) {
                put(path, content.copyOf())
                RemoteResult.Ok(Unit)
            } else {
                RemoteResult.PreconditionFailed
            }
        }

    override suspend fun delete(path: String): RemoteResult<Unit> =
        gate.request(path) {
            if (path in files) {
                remove(path)
                RemoteResult.Ok(Unit)
            } else {
                RemoteResult.NotFound
            }
        }

    public companion object {
        /** A store that already holds a valid repository marker. */
        public fun withRepository(): FakeRemoteStore =
            FakeRemoteStore().apply {
                put(RepositoryLayout.MARKER, """{"formatVersion":"1.0","repoId":"repo-1"}""".encodeToByteArray())
            }
    }
}

/** Counts requests and fails those below an [unavailable] path, like an offline server. */
private class RequestGate {
    val unavailable = mutableSetOf<String>()
    var count = 0
        private set

    fun <T> request(
        path: String,
        block: () -> RemoteResult<T>,
    ): RemoteResult<T> {
        count++
        return if (unavailable.any { isBelow(path, it) }) RemoteResult.Unavailable("Offline") else block()
    }
}

private fun isBelow(
    path: String,
    folder: String,
) = folder.isEmpty() || path == folder || path.startsWith("$folder/")
