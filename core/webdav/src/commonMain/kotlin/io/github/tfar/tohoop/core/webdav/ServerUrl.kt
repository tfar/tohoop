package io.github.tfar.tohoop.core.webdav

import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.parseUrl

/** Why a server address was refused. The UI shows a localized message for each reason. */
public enum class ServerUrlProblem {
    EMPTY,
    MALFORMED,

    /** Plain `http://`. M2 accepts HTTPS only; see the proposed ADR-0012 for LAN servers. */
    NOT_HTTPS,

    /** The address contains a user name or password. Credentials never go into URLs. */
    CONTAINS_CREDENTIALS,
}

public sealed interface ServerUrlResult {
    public data class Valid(
        val url: Url,
    ) : ServerUrlResult

    public data class Invalid(
        val problem: ServerUrlProblem,
    ) : ServerUrlResult
}

/** Checks a server address typed by the user (ADR-0008). User input is untrusted. */
public object ServerUrl {
    /** Parses [input]. Adds `https://` if no scheme is given. Drops query and fragment. */
    public fun parse(input: String): ServerUrlResult {
        val text = input.trim()
        val withScheme = if ("://" in text) text else "https://$text"
        val url = parseUrl(withScheme)
        return when {
            text.isEmpty() -> ServerUrlResult.Invalid(ServerUrlProblem.EMPTY)

            url == null || url.host.isEmpty() -> ServerUrlResult.Invalid(ServerUrlProblem.MALFORMED)

            url.user != null || url.password != null -> ServerUrlResult.Invalid(ServerUrlProblem.CONTAINS_CREDENTIALS)

            url.protocol != URLProtocol.HTTPS -> ServerUrlResult.Invalid(ServerUrlProblem.NOT_HTTPS)

            else -> ServerUrlResult.Valid(Url(withScheme.substringBefore('?').substringBefore('#').trimEnd('/')))
        }
    }

    /** True if [candidate] uses HTTPS and the same host and port as [server]. */
    internal fun isSameOrigin(
        server: Url,
        candidate: Url,
    ): Boolean =
        candidate.protocol == URLProtocol.HTTPS &&
            candidate.host == server.host &&
            candidate.port == server.port
}
