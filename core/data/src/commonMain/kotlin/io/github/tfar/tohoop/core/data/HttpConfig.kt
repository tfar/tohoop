package io.github.tfar.tohoop.core.data

import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout

/** Shared HTTP settings. Certificate validation stays on (AGENTS.md §11.4). */
internal fun HttpClientConfig<*>.installTimeouts() {
    install(HttpTimeout) {
        connectTimeoutMillis = CONNECT_TIMEOUT_MS
        requestTimeoutMillis = REQUEST_TIMEOUT_MS
    }
}

private const val CONNECT_TIMEOUT_MS = 15_000L
private const val REQUEST_TIMEOUT_MS = 60_000L
