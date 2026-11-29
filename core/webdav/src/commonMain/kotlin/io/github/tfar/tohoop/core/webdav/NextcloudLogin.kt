package io.github.tfar.tohoop.core.webdav

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import io.ktor.http.parameters
import io.ktor.http.parseUrl
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** A started Nextcloud login. Open [loginUrl] in the browser, then poll with [NextcloudLogin.poll]. */
public data class LoginSession(
    val server: Url,
    val loginUrl: Url,
    internal val pollEndpoint: Url,
    internal val token: String,
) {
    override fun toString(): String = "LoginSession(server=$server)"
}

/** A finished login: the account to use for WebDAV. */
public data class NextcloudAccount(
    val server: Url,
    val credentials: DavCredentials,
) {
    /** WebDAV root of the account's files. */
    val filesRoot: Url
        get() =
            URLBuilder(server).apply { appendPathSegments("remote.php", "dav", "files", credentials.loginName) }.build()
}

public sealed interface LoginResult<out T> {
    public data class Success<T>(
        val value: T,
    ) : LoginResult<T>

    /** The user has not finished the login in the browser yet. Poll again later. */
    public data object Pending : LoginResult<Nothing>

    /** The server answered in an unexpected way, or sent addresses on another host. */
    public data class Rejected(
        val reason: String,
    ) : LoginResult<Nothing>

    public data class NetworkError(
        val reason: String,
    ) : LoginResult<Nothing>
}

/**
 * Nextcloud Login Flow v2 (ADR-0008). The user logs in in the browser, and the app gets a
 * per-device app password. The main password never reaches the app.
 */
public class NextcloudLogin(
    private val http: HttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    public suspend fun start(server: Url): LoginResult<LoginSession> =
        request {
            val response =
                http.post(URLBuilder(server).apply { appendPathSegments("index.php", "login", "v2") }.build()) {
                    header(HttpHeaders.UserAgent, USER_AGENT)
                }
            if (response.status != HttpStatusCode.OK) {
                LoginResult.Rejected("HTTP ${response.status.value}")
            } else {
                val dto = json.decodeFromString(StartDto.serializer(), response.bodyAsText())
                // Only follow addresses on the server the user typed.
                val login = parseUrl(dto.login)?.takeIf { ServerUrl.isSameOrigin(server, it) }
                val endpoint = parseUrl(dto.poll.endpoint)?.takeIf { ServerUrl.isSameOrigin(server, it) }
                if (login == null || endpoint == null) {
                    LoginResult.Rejected("Login addresses point to another host")
                } else {
                    LoginResult.Success(LoginSession(server, login, endpoint, dto.poll.token))
                }
            }
        }

    public suspend fun poll(session: LoginSession): LoginResult<NextcloudAccount> =
        request {
            val response =
                http.submitForm(
                    session.pollEndpoint.toString(),
                    parameters { append("token", session.token) },
                )
            when (response.status) {
                HttpStatusCode.NotFound -> {
                    LoginResult.Pending
                }

                HttpStatusCode.OK -> {
                    val dto = json.decodeFromString(PollDto.serializer(), response.bodyAsText())
                    val server = parseUrl(dto.server)?.takeIf { ServerUrl.isSameOrigin(session.server, it) }
                    if (server == null || dto.loginName.isEmpty() || dto.appPassword.isEmpty()) {
                        LoginResult.Rejected("Invalid login result")
                    } else {
                        LoginResult.Success(NextcloudAccount(server, DavCredentials(dto.loginName, dto.appPassword)))
                    }
                }

                else -> {
                    LoginResult.Rejected("HTTP ${response.status.value}")
                }
            }
        }

    private inline fun <T> request(block: () -> LoginResult<T>): LoginResult<T> =
        try {
            block()
        } catch (e: IOException) {
            LoginResult.NetworkError("Network error: ${e::class.simpleName}")
        } catch (e: SerializationException) {
            LoginResult.Rejected("Malformed response: ${e::class.simpleName}")
        }

    @Serializable
    private data class StartDto(
        val poll: PollInfo,
        val login: String,
    )

    @Serializable
    private data class PollInfo(
        val token: String,
        val endpoint: String,
    )

    @Serializable
    private data class PollDto(
        val server: String,
        val loginName: String,
        val appPassword: String,
    )

    private companion object {
        // Nextcloud shows this name in the user's list of devices and sessions.
        const val USER_AGENT = "Tohoop"
    }
}
