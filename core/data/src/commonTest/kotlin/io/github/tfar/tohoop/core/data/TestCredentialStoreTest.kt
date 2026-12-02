package io.github.tfar.tohoop.core.data

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TestCredentialStoreTest {
    private var file: String? = null

    private fun store(fallback: CredentialStore? = null) = TestCredentialStore({ file }, { file = it }, fallback)

    @Test
    fun savesLoadsAndDeletesInTheFile() =
        runTest {
            val store = store()
            store.save("a", "secret-a")
            store.save("b", "secret-b")
            assertEquals("secret-a", store.load("a"))
            store.delete("a")
            assertNull(store.load("a"))
            assertEquals("secret-b", store().load("b"), "a new store reads the same file")
        }

    @Test
    fun copiesAKeyFromTheFallbackOnce() =
        runTest {
            val keychain = MapStore(mutableMapOf("folder" to "from-keychain"))
            val store = store(keychain)
            assertEquals("from-keychain", store.load("folder"))
            keychain.entries.clear()
            assertEquals("from-keychain", store.load("folder"), "now in the file")
            assertNull(store.load("other"))
        }

    @Test
    fun aDamagedFileIsEmpty() =
        runTest {
            file = "not json"
            assertNull(store().load("a"))
        }

    private class MapStore(
        val entries: MutableMap<String, String>,
    ) : CredentialStore {
        override suspend fun save(
            key: String,
            secret: String,
        ) {
            entries[key] = secret
        }

        override suspend fun load(key: String): String? = entries[key]

        override suspend fun delete(key: String) {
            entries.remove(key)
        }
    }
}
