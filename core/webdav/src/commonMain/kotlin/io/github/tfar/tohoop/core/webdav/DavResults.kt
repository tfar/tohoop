package io.github.tfar.tohoop.core.webdav

import io.github.tfar.tohoop.core.sync.RemoteResult
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray

/** Outcome of one PUT with `If-None-Match: *`. */
internal sealed interface PutOutcome

internal data object CREATED : PutOutcome

internal data object EXISTS : PutOutcome

internal data object CONFLICT : PutOutcome

internal data class Failed(
    val result: RemoteResult.Unavailable,
) : PutOutcome

internal fun PutOutcome.toResult(): RemoteResult<Unit> =
    when (this) {
        CREATED -> RemoteResult.Ok(Unit)
        EXISTS -> RemoteResult.AlreadyExists
        CONFLICT -> RemoteResult.Unavailable("Parent folder missing")
        is Failed -> result
    }

internal suspend fun HttpResponse.limitedBody(limit: Int): RemoteResult<ByteArray> {
    val bytes = bodyAsChannel().readBuffer(limit + 1L).readByteArray()
    return if (bytes.size > limit) RemoteResult.Unavailable("Response too large") else RemoteResult.Ok(bytes)
}

internal fun unavailable(response: HttpResponse) = RemoteResult.Unavailable("HTTP ${response.status.value}")

internal inline fun <A, B> RemoteResult<A>.then(next: (A) -> RemoteResult<B>): RemoteResult<B> =
    when (this) {
        is RemoteResult.Ok -> next(value)
        RemoteResult.NotFound -> RemoteResult.NotFound
        RemoteResult.AlreadyExists -> RemoteResult.AlreadyExists
        RemoteResult.PreconditionFailed -> RemoteResult.PreconditionFailed
        is RemoteResult.Unavailable -> this
    }
