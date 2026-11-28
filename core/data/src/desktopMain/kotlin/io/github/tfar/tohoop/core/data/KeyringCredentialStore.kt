package io.github.tfar.tohoop.core.data

import com.github.javakeyring.Keyring
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Stores secrets in the macOS Keychain or the Windows Credential Manager (AGENTS.md §7.4). */
internal class KeyringCredentialStore(
    private val ioDispatcher: CoroutineDispatcher,
) : CredentialStore {
    override suspend fun save(
        key: String,
        secret: String,
    ): Unit = withContext(ioDispatcher) { Keyring.create().use { it.setPassword(SERVICE, key, secret) } }

    // A missing entry throws in java-keyring. Treat every read failure as "no secret".
    override suspend fun load(key: String): String? =
        withContext(ioDispatcher) { runCatching { Keyring.create().use { it.getPassword(SERVICE, key) } }.getOrNull() }

    override suspend fun delete(key: String): Unit =
        withContext(ioDispatcher) { runCatching { Keyring.create().use { it.deletePassword(SERVICE, key) } } }

    private companion object {
        const val SERVICE = "Tohoop"
    }
}
