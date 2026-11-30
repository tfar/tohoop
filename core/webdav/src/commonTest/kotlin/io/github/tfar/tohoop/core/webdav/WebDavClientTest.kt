package io.github.tfar.tohoop.core.webdav

import io.github.tfar.tohoop.core.sync.RemoteEntry
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.sync.TaggedContent
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WebDavClientTest {
    private companion object {
        const val BASE = "/remote.php/dav/files/anna/Tohoop"
        const val COLLECTION = "<d:resourcetype><d:collection/></d:resourcetype>"
    }

    private val root = Url("https://cloud.example.org/remote.php/dav/files/anna/Tohoop")
    private val requests = mutableListOf<HttpRequestData>()

    private fun client(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): WebDavClient {
        val engine =
            MockEngine { request ->
                requests += request
                handler(request)
            }
        return WebDavClient(HttpClient(engine), root, DavCredentials("anna", "app-password"))
    }

    private fun davResponse(
        href: String,
        prop: String,
    ) = "<d:response><d:href>$href</d:href><d:propstat><d:prop>$prop</d:prop></d:propstat></d:response>"

    private fun davXml(vararg responses: String) =
        """<d:multistatus xmlns:d="DAV:">${responses.joinToString("")}</d:multistatus>"""

    private fun MockRequestHandleScope.multistatus(body: String) =
        respond(body, HttpStatusCode.MultiStatus, headersOf(HttpHeaders.ContentType, "application/xml"))

    @Test
    fun folderTagUsesPropfindDepthZeroWithBasicAuth() =
        runTest {
            val webDav =
                client {
                    multistatus(davXml(davResponse("$BASE/", """<d:getetag>"tag-1"</d:getetag>""")))
                }
            assertEquals(RemoteResult.Ok("tag-1"), webDav.folderTag(""))
            val request = requests.single()
            assertEquals("PROPFIND", request.method.value)
            assertEquals("0", request.headers["Depth"])
            assertEquals("Basic YW5uYTphcHAtcGFzc3dvcmQ=", request.headers[HttpHeaders.Authorization])
            assertEquals("/remote.php/dav/files/anna/Tohoop", request.url.encodedPath)
        }

    @Test
    fun listSkipsTheFolderItselfAndDecodesNames() =
        runTest {
            val webDav =
                client {
                    multistatus(
                        davXml(
                            davResponse("$BASE/ops/", COLLECTION),
                            davResponse("$BASE/ops/dev-a/", COLLECTION),
                            davResponse("$BASE/ops/notes%20.txt", "<d:resourcetype/>"),
                        ),
                    )
                }
            assertEquals(
                RemoteResult.Ok(
                    listOf(RemoteEntry("dev-a", isDirectory = true), RemoteEntry("notes .txt", isDirectory = false)),
                ),
                webDav.list("ops"),
            )
            assertEquals("1", requests.single().headers["Depth"])
        }

    @Test
    fun readMapsStatusCodes() =
        runTest {
            val webDav =
                client { request ->
                    when (request.url.encodedPath.substringAfterLast('/')) {
                        "found" -> respond(byteArrayOf(1, 2, 3), HttpStatusCode.OK)
                        "missing" -> respond("", HttpStatusCode.NotFound)
                        else -> respond("", HttpStatusCode.Unauthorized)
                    }
                }
            assertContentEquals(byteArrayOf(1, 2, 3), (webDav.read("found") as RemoteResult.Ok).value)
            assertEquals(RemoteResult.NotFound, webDav.read("missing"))
            assertEquals(RemoteResult.Unavailable("HTTP 401"), webDav.read("denied"))
        }

    @Test
    fun readRefusesOversizedFiles() =
        runTest {
            val webDav = client { respond(ByteReadChannel(ByteArray(8 * 1024 * 1024 + 1)), HttpStatusCode.OK) }
            assertEquals(RemoteResult.Unavailable("Response too large"), webDav.read("big"))
        }

    @Test
    fun createNewNeverOverwrites() =
        runTest {
            val webDav =
                client { request ->
                    if (request.url.encodedPath.endsWith("taken")) {
                        respond("", HttpStatusCode.PreconditionFailed)
                    } else {
                        respond("", HttpStatusCode.Created)
                    }
                }
            assertEquals(RemoteResult.Ok(Unit), webDav.createNew("ops/dev-a/0000000001.jsonl.zst", byteArrayOf(7)))
            assertEquals(RemoteResult.AlreadyExists, webDav.createNew("taken", byteArrayOf(7)))
            requests.forEach { assertEquals("*", it.headers[HttpHeaders.IfNoneMatch]) }
            assertContentEquals(byteArrayOf(7), requests.first().body.toByteArray())
        }

    @Test
    fun createNewCreatesMissingParentFoldersOnce() =
        runTest {
            var created = false
            val webDav =
                client { request ->
                    when {
                        request.method.value == "MKCOL" -> {
                            respond("", HttpStatusCode.Created)
                        }

                        !created -> {
                            created = true
                            respond("", HttpStatusCode.Conflict)
                        }

                        else -> {
                            respond("", HttpStatusCode.Created)
                        }
                    }
                }
            assertEquals(RemoteResult.Ok(Unit), webDav.createNew("ops/dev-a/0000000001.jsonl.zst", byteArrayOf(1)))
            assertEquals(
                listOf("PUT", "MKCOL /Tohoop/ops", "MKCOL /Tohoop/ops/dev-a", "PUT"),
                requests.map {
                    if (it.method.value ==
                        "MKCOL"
                    ) {
                        "MKCOL " + it.url.encodedPath.substringAfter("anna")
                    } else {
                        it.method.value
                    }
                },
            )
        }

    @Test
    fun networkErrorsBecomeUnavailableWithoutHostNames() =
        runTest {
            val webDav = client { throw IOException("connect to cloud.example.org failed") }
            val result = webDav.read("x")
            assertIs<RemoteResult.Unavailable>(result)
            assertFalse("cloud.example.org" in result.message)
            assertTrue(result.message.startsWith("Network error"))
        }

    @Test
    fun readTaggedReturnsTheEntityTag() =
        runTest {
            val webDav =
                client { respond(ByteReadChannel("head"), HttpStatusCode.OK, headersOf(HttpHeaders.ETag, "\"e1\"")) }
            val result = assertIs<RemoteResult.Ok<TaggedContent>>(webDav.readTagged("HEAD.json"))
            assertEquals("\"e1\"", result.value.tag)
            // A gzip response would carry another ETag ("e1-gzip"), and If-Match would fail.
            assertEquals("identity", requests.single().headers[HttpHeaders.AcceptEncoding])
            assertContentEquals("head".encodeToByteArray(), result.value.content)
        }

    @Test
    fun replaceSendsIfMatchAndReportsAConflict() =
        runTest {
            val webDav =
                client { request ->
                    respond(
                        "",
                        if (request.headers[HttpHeaders.IfMatch] ==
                            "\"e1\""
                        ) {
                            HttpStatusCode.NoContent
                        } else {
                            HttpStatusCode.PreconditionFailed
                        },
                    )
                }
            assertEquals(
                RemoteResult.Ok(Unit),
                webDav.replace("HEAD.json", "a".encodeToByteArray(), ifMatch = "\"e1\""),
            )
            assertEquals(
                RemoteResult.PreconditionFailed,
                webDav.replace("HEAD.json", "b".encodeToByteArray(), ifMatch = "\"e0\""),
            )
            assertEquals("PUT", requests.first().method.value)
        }

    @Test
    fun replaceWithoutTagOnlyCreates() =
        runTest {
            val webDav =
                client { request ->
                    respond(
                        "",
                        if (request.headers[HttpHeaders.IfNoneMatch] ==
                            "*"
                        ) {
                            HttpStatusCode.Created
                        } else {
                            HttpStatusCode.BadRequest
                        },
                    )
                }
            assertEquals(RemoteResult.Ok(Unit), webDav.replace("HEAD.json", "a".encodeToByteArray(), ifMatch = null))
            assertEquals(null, requests.single().headers[HttpHeaders.IfMatch])
        }

    @Test
    fun deleteMapsMissingFiles() =
        runTest {
            val webDav =
                client { request ->
                    val missing = request.url.encodedPath.endsWith("gone")
                    respond("", if (missing) HttpStatusCode.NotFound else HttpStatusCode.NoContent)
                }
            assertEquals(RemoteResult.Ok(Unit), webDav.delete("ops/dev/0000000001.jsonl.zst"))
            assertEquals(RemoteResult.NotFound, webDav.delete("gone"))
            assertEquals("DELETE", requests.first().method.value)
        }

    /** ADR-0027: the client keeps the server's Date header with the local arrival time. */
    @Test
    fun keepsTheServerClockFromTheDateHeader() =
        runTest {
            val local =
                object : kotlin.time.Clock {
                    override fun now() = kotlin.time.Instant.parse("2026-11-30T15:00:00Z")
                }
            val engine =
                MockEngine {
                    val date = if (it.url.encodedPath.endsWith("bad")) "not a date" else "Mon, 30 Nov 2026 12:00:00 GMT"
                    respond("x", HttpStatusCode.OK, headersOf(HttpHeaders.Date, date))
                }
            val dav = WebDavClient(HttpClient(engine), root, DavCredentials("anna", "app-password"), local)
            assertEquals(null, dav.serverClock)
            dav.read("ops/a")
            assertEquals(kotlin.time.Duration.parse("3h"), dav.serverClock?.offset)
            dav.read("ops/bad")
            assertEquals(kotlin.time.Duration.parse("3h"), dav.serverClock?.offset, "a bad header changes nothing")
        }
}
