package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.UserId
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/** A clock that tests move by hand. */
class FakeClock(
    var now: Instant = Instant.parse("2026-11-28T10:00:00Z"),
) : Clock {
    override fun now(): Instant = now

    fun advance(by: Duration = 1.milliseconds) {
        now += by
    }
}

/**
 * In-memory [RemoteStore]. Folder tags change when any file below the folder changes, like
 * Nextcloud folder ETags.
 */
class FakeRemoteStore : RemoteStore {
    private val files = mutableMapOf<String, Pair<ByteArray, Long>>()
    private var version = 0L

    /** Paths for which every request fails with [RemoteResult.Unavailable]. */
    val unavailable = mutableSetOf<String>()

    /** If true, [createNew] stores the file but reports a network error (a lost response). */
    var loseNextCreateResponse = false

    var requestCount = 0
        private set

    fun put(
        path: String,
        content: ByteArray,
    ) {
        files[path] = content to ++version
    }

    fun delete(path: String) {
        files.remove(path)
        version++
    }

    fun paths(): Set<String> = files.keys.toSet()

    fun content(path: String): ByteArray? = files[path]?.first

    override suspend fun folderTag(path: String): RemoteResult<String> =
        request(path) {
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
        request(path) {
            val prefix = if (path.isEmpty()) "" else "$path/"
            val children = files.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
            if (children.isEmpty()) {
                RemoteResult.NotFound
            } else {
                RemoteResult.Ok(
                    children
                        .map { rest ->
                            RemoteEntry(rest.substringBefore('/'), isDirectory = '/' in rest)
                        }.distinct(),
                )
            }
        }

    override suspend fun read(path: String): RemoteResult<ByteArray> =
        request(path) {
            files[path]?.let { RemoteResult.Ok(it.first.copyOf()) } ?: RemoteResult.NotFound
        }

    override suspend fun createNew(
        path: String,
        content: ByteArray,
    ): RemoteResult<Unit> =
        request(path) {
            when {
                path in files -> RemoteResult.AlreadyExists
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

    private fun <T> request(
        path: String,
        block: () -> RemoteResult<T>,
    ): RemoteResult<T> {
        requestCount++
        return if (unavailable.any { isBelow(path, it) }) RemoteResult.Unavailable("Offline") else block()
    }

    private fun isBelow(
        path: String,
        folder: String,
    ) = folder.isEmpty() || path == folder || path.startsWith("$folder/")

    companion object {
        /** A store that already holds a valid repository marker. */
        fun withRepository(): FakeRemoteStore =
            FakeRemoteStore().apply {
                put(RepositoryLayout.MARKER, """{"formatVersion":"1.0","repoId":"repo-1"}""".encodeToByteArray())
            }
    }
}

fun device(name: String) = DeviceId(name)

fun user(name: String) = UserId(name)

fun hlc(
    wall: Long,
    counter: Int = 0,
    node: String = "dev_a",
) = Hlc(wall, counter, DeviceId(node))

fun listRef(id: String) = EntityRef(EntityType.LIST, id)

fun taskRef(id: String) = EntityRef(EntityType.TASK, id)

fun userRef(id: String) = EntityRef(EntityType.USER, id)
