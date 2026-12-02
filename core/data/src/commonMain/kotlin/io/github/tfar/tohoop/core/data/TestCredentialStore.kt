package io.github.tfar.tohoop.core.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Credentials in a plain JSON file, for development runs of the native macOS app only: the
 * keychain asks for the login password after each rebuild of the unsigned debug app. Never use
 * it in a release: the secrets are not encrypted. See AGENTS.md §3.
 *
 * [fallback] is read once for a key that the file does not have, and the secret is copied into
 * the file, so a development folder that has its secret in the keychain keeps working.
 */
public class TestCredentialStore(
    private val read: () -> String?,
    private val write: (String) -> Unit,
    private val fallback: CredentialStore? = null,
) : CredentialStore {
    private val lock = Mutex()

    override suspend fun save(
        key: String,
        secret: String,
    ): Unit = lock.withLock { store(entries() + (key to secret)) }

    override suspend fun load(key: String): String? =
        lock.withLock { entries()[key] }
            ?: fallback?.load(key)?.also { save(key, it) }

    override suspend fun delete(key: String): Unit = lock.withLock { store(entries() - key) }

    /** The stored secrets. A missing or damaged file has none. */
    private fun entries(): Map<String, String> {
        val json = read()?.let { text -> runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() }
        return json
            ?.mapNotNull { (key, value) -> value.jsonPrimitive.contentOrNull?.let { key to it } }
            ?.toMap()
            .orEmpty()
    }

    private fun store(entries: Map<String, String>) {
        write(JsonObject(entries.mapValues { JsonPrimitive(it.value) }).toString())
    }
}
