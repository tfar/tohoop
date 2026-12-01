package io.github.tfar.tohoop.core.webdav

import io.github.tfar.tohoop.core.sync.RemoteEntry
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.sync.RemoteStore
import io.github.tfar.tohoop.core.sync.ServerClock
import io.github.tfar.tohoop.core.sync.TaggedContent
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.TextContent
import io.ktor.http.fromHttpToGmtDate
import kotlinx.io.IOException
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Instant

/** Login data for one WebDAV account. [password] is a Nextcloud app password, not the main password. */
public data class DavCredentials(
    val loginName: String,
    val password: String,
) {
    override fun toString(): String = "DavCredentials(loginName=$loginName, password=***)"
}

/**
 * [RemoteStore] over WebDAV (ADR-0002). [root] is the folder that maps to the path `""`,
 * for example `https://cloud.example/remote.php/dav/files/anna/Tohoop`.
 *
 * Error messages never contain URLs or user names (AGENTS.md §7.4).
 */
public class WebDavClient(
    private val http: HttpClient,
    private val root: Url,
    credentials: DavCredentials,
    /** The local clock, to time server responses (ADR-0027). */
    clock: Clock = Clock.System,
) : RemoteStore {
    private val requests = DavRequests(http, root, credentials, clock)

    override val serverClock: ServerClock? get() = requests.serverClock

    override suspend fun folderTag(path: String): RemoteResult<String> =
        propfind(path, depth = "0", PROPFIND_ETAG).then { entries ->
            entries.firstOrNull()?.etag?.let { RemoteResult.Ok(it) } ?: RemoteResult.Unavailable("No ETag in response")
        }

    override suspend fun list(path: String): RemoteResult<List<RemoteEntry>> =
        propfind(path, depth = "1", PROPFIND_TYPE).then { entries ->
            val self = DavPath.fromHref(requests.url(path).encodedPath)
            RemoteResult.Ok(
                entries
                    .filter { it.path != self }
                    .map { RemoteEntry(it.path.substringAfterLast('/'), it.isCollection, it.size) },
            )
        }

    override suspend fun read(path: String): RemoteResult<ByteArray> =
        requests.call(HttpMethod.Get, path) { response ->
            when (response.status) {
                HttpStatusCode.OK -> response.limitedBody(MAX_FILE_BYTES)
                HttpStatusCode.NotFound -> RemoteResult.NotFound
                else -> unavailable(response)
            }
        }

    override suspend fun createNew(
        path: String,
        content: ByteArray,
    ): RemoteResult<Unit> =
        when (val first = put(path, content)) {
            // 409: a parent folder is missing. Create the parents once, then retry.
            CONFLICT -> createParents(path).then { put(path, content).toResult() }

            else -> first.toResult()
        }

    override suspend fun readTagged(path: String): RemoteResult<TaggedContent> =
        // No compression: Apache gives a gzip response the ETag "<tag>-gzip", which If-Match then
        // rejects. OkHttp (Android) asks for gzip unless the request names an encoding.
        requests.call(HttpMethod.Get, path, { header(HttpHeaders.AcceptEncoding, "identity") }) { response ->
            when (response.status) {
                HttpStatusCode.OK -> {
                    response.limitedBody(MAX_FILE_BYTES).then {
                        RemoteResult.Ok(TaggedContent(it, response.headers[HttpHeaders.ETag]))
                    }
                }

                HttpStatusCode.NotFound -> {
                    RemoteResult.NotFound
                }

                else -> {
                    unavailable(response)
                }
            }
        }

    override suspend fun replace(
        path: String,
        content: ByteArray,
        ifMatch: String?,
    ): RemoteResult<Unit> =
        requests.call(HttpMethod.Put, path, {
            if (ifMatch == null) header(HttpHeaders.IfNoneMatch, "*") else header(HttpHeaders.IfMatch, ifMatch)
            setBody(ByteArrayContent(content, ContentType.Application.OctetStream))
        }) { response ->
            when (response.status) {
                HttpStatusCode.Created, HttpStatusCode.NoContent, HttpStatusCode.OK -> RemoteResult.Ok(Unit)
                HttpStatusCode.PreconditionFailed -> RemoteResult.PreconditionFailed
                else -> unavailable(response)
            }
        }

    override suspend fun delete(path: String): RemoteResult<Unit> =
        requests.call(HttpMethod.Delete, path) { response ->
            when (response.status) {
                HttpStatusCode.NoContent, HttpStatusCode.OK -> RemoteResult.Ok(Unit)
                HttpStatusCode.NotFound -> RemoteResult.NotFound
                else -> unavailable(response)
            }
        }

    /** Creates the folder [path]. An existing folder counts as success. */
    public suspend fun createFolder(path: String): RemoteResult<Unit> =
        requests.call(HttpMethod(METHOD_MKCOL), path) { response ->
            when (response.status) {
                HttpStatusCode.Created, HttpStatusCode.MethodNotAllowed -> RemoteResult.Ok(Unit)
                else -> unavailable(response)
            }
        }

    private suspend fun put(
        path: String,
        content: ByteArray,
    ): PutOutcome {
        val result =
            requests.call(HttpMethod.Put, path, {
                // Never overwrite: segments are immutable (ADR-0002).
                header(HttpHeaders.IfNoneMatch, "*")
                setBody(ByteArrayContent(content, ContentType.Application.OctetStream))
            }) { response ->
                RemoteResult.Ok(
                    when (response.status) {
                        HttpStatusCode.Created, HttpStatusCode.NoContent, HttpStatusCode.OK -> CREATED
                        HttpStatusCode.PreconditionFailed -> EXISTS
                        HttpStatusCode.Conflict, HttpStatusCode.NotFound -> CONFLICT
                        else -> Failed(unavailable(response))
                    },
                )
            }
        return when (result) {
            is RemoteResult.Ok -> result.value
            is RemoteResult.Unavailable -> Failed(result)
            else -> Failed(RemoteResult.Unavailable("Unexpected result"))
        }
    }

    private suspend fun createParents(path: String): RemoteResult<Unit> {
        val parents = path.split('/').dropLast(1).runningReduce { acc, part -> "$acc/$part" }
        var result: RemoteResult<Unit> = RemoteResult.Ok(Unit)
        for (parent in parents) {
            result = createFolder(parent)
            if (result !is RemoteResult.Ok) break
        }
        return result
    }

    private suspend fun propfind(
        path: String,
        depth: String,
        body: String,
    ): RemoteResult<List<DavEntry>> =
        requests.call(HttpMethod(METHOD_PROPFIND), path, {
            header(HEADER_DEPTH, depth)
            setBody(TextContent(body, ContentType.Application.Xml))
        }) { response ->
            when (response.status) {
                HttpStatusCode.MultiStatus -> {
                    response.limitedBody(MAX_LISTING_BYTES).then { bytes ->
                        Multistatus.parse(bytes.decodeToString()).fold(
                            onSuccess = { RemoteResult.Ok(it) },
                            onFailure = { RemoteResult.Unavailable("Malformed PROPFIND response") },
                        )
                    }
                }

                HttpStatusCode.NotFound -> {
                    RemoteResult.NotFound
                }

                else -> {
                    unavailable(response)
                }
            }
        }

    private companion object {
        const val METHOD_PROPFIND = "PROPFIND"
        const val METHOD_MKCOL = "MKCOL"
        const val HEADER_DEPTH = "Depth"

        /** Compressed segments and snapshots are at most 8 MiB (SyncEngine.MAX_SEGMENT_BYTES). */
        const val MAX_FILE_BYTES = 8 * 1024 * 1024
        const val MAX_LISTING_BYTES = 4 * 1024 * 1024

        const val PROPFIND_ETAG =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:getetag/></d:prop></d:propfind>"""
        const val PROPFIND_TYPE =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:">""" +
                """<d:prop><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>"""
    }
}

/** Sends authorized requests below [root]. Network errors become [RemoteResult.Unavailable]. */
private class DavRequests(
    private val http: HttpClient,
    private val root: Url,
    credentials: DavCredentials,
    private val clock: Clock,
) {
    /** The `Date` of the newest response that had one (ADR-0027). */
    var serverClock: ServerClock? = null
        private set

    private val authorization =
        "Basic " + Base64.Default.encode("${credentials.loginName}:${credentials.password}".encodeToByteArray())

    suspend fun <T> call(
        method: HttpMethod,
        path: String,
        configure: HttpRequestBuilder.() -> Unit = {},
        handle: suspend (HttpResponse) -> RemoteResult<T>,
    ): RemoteResult<T> =
        try {
            val response =
                http.request(url(path)) {
                    this.method = method
                    header(HttpHeaders.Authorization, authorization)
                    configure()
                }
            noteServerTime(response)
            handle(response)
        } catch (e: IOException) {
            // Network errors are expected. Keep only the error type: messages can contain host names.
            RemoteResult.Unavailable("Network error: ${e::class.simpleName}")
        }

    private fun noteServerTime(response: HttpResponse) {
        val date = response.headers[HttpHeaders.Date] ?: return
        // A malformed header is untrusted input (AGENTS.md §11.4): ignore it.
        val millis = runCatching { date.fromHttpToGmtDate().timestamp }.getOrNull() ?: return
        serverClock = ServerClock(Instant.fromEpochMilliseconds(millis), clock.now())
    }

    fun url(path: String): Url =
        URLBuilder(root)
            .apply { if (path.isNotEmpty()) appendPathSegments(path.split('/')) }
            .build()
}
