package io.github.tfar.tohoop.core.webdav

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class NextcloudLoginTest {
    private companion object {
        const val POLL_OK = """{"server":"https://cloud.example.org","loginName":"anna","appPassword":"pw"}"""
    }

    private val server = Url("https://cloud.example.org")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun startBody(host: String = "cloud.example.org") =
        """{"poll":{"token":"tok","endpoint":"https://$host/login/v2/poll"},"login":"https://$host/login/v2/flow/abc"}"""

    @Test
    fun startReturnsTheBrowserUrl() =
        runTest {
            var userAgent: String? = null
            val login =
                NextcloudLogin(
                    HttpClient(
                        MockEngine { request ->
                            userAgent = request.headers[HttpHeaders.UserAgent]
                            respond(startBody(), HttpStatusCode.OK, json)
                        },
                    ),
                )
            val session = (login.start(server) as LoginResult.Success).value
            assertEquals(Url("https://cloud.example.org/login/v2/flow/abc"), session.loginUrl)
            assertEquals("Tohoop", userAgent)
        }

    @Test
    fun startRejectsAddressesOnAnotherHost() =
        runTest {
            val login =
                NextcloudLogin(HttpClient(MockEngine { respond(startBody("evil.example"), HttpStatusCode.OK, json) }))
            assertIs<LoginResult.Rejected>(login.start(server))
        }

    @Test
    fun pollIsPendingUntilTheUserFinishes() =
        runTest {
            var finished = false
            val login =
                NextcloudLogin(
                    HttpClient(
                        MockEngine { request ->
                            when {
                                request.url.encodedPath == "/index.php/login/v2" -> {
                                    respond(
                                        startBody(),
                                        HttpStatusCode.OK,
                                        json,
                                    )
                                }

                                !finished -> {
                                    respond("", HttpStatusCode.NotFound)
                                }

                                else -> {
                                    respond(
                                        POLL_OK,
                                        HttpStatusCode.OK,
                                        json,
                                    )
                                }
                            }
                        },
                    ),
                )
            val session = (login.start(server) as LoginResult.Success).value
            assertEquals(LoginResult.Pending, login.poll(session))
            finished = true
            val account = (login.poll(session) as LoginResult.Success).value
            assertEquals(DavCredentials("anna", "pw"), account.credentials)
            assertEquals(Url("https://cloud.example.org/remote.php/dav/files/anna"), account.filesRoot)
        }

    @Test
    fun malformedAnswerIsRejected() =
        runTest {
            val login = NextcloudLogin(HttpClient(MockEngine { respond("{not json", HttpStatusCode.OK, json) }))
            assertIs<LoginResult.Rejected>(login.start(server))
        }

    @Test
    fun credentialsAreNotPrinted() {
        assertEquals("DavCredentials(loginName=anna, password=***)", DavCredentials("anna", "secret").toString())
    }
}
