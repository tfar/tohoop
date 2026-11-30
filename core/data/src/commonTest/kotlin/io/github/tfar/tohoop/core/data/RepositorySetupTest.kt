package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.FolderPattern
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.webdav.DavCredentials
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RepositorySetupTest {
    private val account = NextcloudAccount(Url("https://cloud.example.org"), DavCredentials("anna", "pw"))
    private val requests = mutableListOf<HttpRequestData>()

    private fun setup(status: (HttpRequestData) -> Pair<HttpStatusCode, String>) =
        RepositorySetup(
            HttpClient(
                MockEngine { request ->
                    requests += request
                    val (code, body) = status(request)
                    respond(body, code)
                },
            ),
        )

    @Test
    fun createRepositoryWritesMarkerWithoutOverwriteAndOpsFolder() =
        runTest {
            val result = setup { HttpStatusCode.Created to "" }.createRepository(account, "Haushalt/Tohoop")
            val marker = (result as RemoteResult.Ok).value
            assertEquals("1.0", marker.formatVersion)
            val put = requests.first()
            assertEquals("PUT", put.method.value)
            assertEquals("/remote.php/dav/files/anna/Haushalt/Tohoop/tohoop.json", put.url.encodedPath)
            assertEquals("*", put.headers[HttpHeaders.IfNoneMatch])
            assertEquals("MKCOL", requests[1].method.value)
            assertEquals("/remote.php/dav/files/anna/Haushalt/Tohoop/ops", requests[1].url.encodedPath)
        }

    @Test
    fun existingMarkerIsNeverOverwritten() =
        runTest {
            val result = setup { HttpStatusCode.PreconditionFailed to "" }.createRepository(account, "Tohoop")
            assertEquals(RemoteResult.AlreadyExists, result)
            assertEquals(1, requests.size)
        }

    @Test
    fun createRepositoryWritesTheSharedName() =
        runTest {
            setup { HttpStatusCode.Created to "" }.createRepository(account, "Familie", name = " Family ")
            val json =
                requests.first().body.let {
                    (it as io.ktor.http.content.ByteArrayContent)
                        .bytes()
                        .decodeToString()
                }
            assertEquals(true, "\"name\":\"Family\"" in json, json)
        }

    @Test
    fun renameWritesWithIfMatchKeepsOtherKeysAndRetriesOnce() =
        runTest {
            var puts = 0
            val marker = """{"formatVersion":"1.3","repoId":"r","future":true}"""
            val renamer =
                RepositorySetup(
                    HttpClient(
                        MockEngine { request ->
                            requests += request
                            if (request.method.value == "GET") {
                                respond(
                                    marker,
                                    HttpStatusCode.OK,
                                    io.ktor.http.headersOf(HttpHeaders.ETag, "\"e${requests.size}\""),
                                )
                            } else {
                                puts++
                                // The first write loses against another device.
                                respond(
                                    "",
                                    if (puts ==
                                        1
                                    ) {
                                        HttpStatusCode.PreconditionFailed
                                    } else {
                                        HttpStatusCode.NoContent
                                    },
                                )
                            }
                        },
                    ),
                )
            assertEquals(
                RemoteResult.Ok(Unit),
                renamer.describe(
                    account,
                    "Familie",
                    "Family Müller",
                    " Hauptstraße 5 ",
                    FolderLook(ColorToken("orange"), FolderPattern.WAVES),
                ),
            )
            val writes = requests.filter { it.method.value == "PUT" }
            assertEquals(2, writes.size)
            assertEquals(listOf("\"e1\"", "\"e3\""), writes.map { it.headers[HttpHeaders.IfMatch] })
            val body = (writes.last().body as io.ktor.http.content.ByteArrayContent).bytes().decodeToString()
            assertEquals(true, "\"future\":true" in body && "\"name\":\"Family Müller\"" in body, body)
            assertEquals(true, "\"description\":\"Hauptstraße 5\"" in body, body)
            assertEquals(true, "\"color\":\"orange\"" in body && "\"pattern\":\"waves\"" in body, body)
        }

    @Test
    fun inspectRecognizesFolderStates() =
        runTest {
            assertEquals(FolderState.NotARepository, setup { HttpStatusCode.NotFound to "" }.inspect(account, "x"))
            val newer = setup { HttpStatusCode.OK to """{"formatVersion":"2.1","repoId":"r"}""" }.inspect(account, "x")
            assertEquals(FolderState.NewerFormat("2.1"), newer)
            val current =
                setup { HttpStatusCode.OK to """{"formatVersion":"1.0","repoId":"r"}""" }.inspect(
                    account,
                    "x",
                )
            assertIs<FolderState.Repository>(current)
        }
}
