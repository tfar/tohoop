package io.github.tfar.tohoop.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.FolderPattern
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AccountStoreTest {
    /** DataStore in memory: unit tests do not touch the file system (AGENTS.md §9). */
    private class MemoryDataStore(
        initial: Preferences = emptyPreferences(),
    ) : DataStore<Preferences> {
        override val data = MutableStateFlow(initial)

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private fun folder(
        path: String,
        localId: String,
    ) = AccountSettings(
        "https://cloud.example.org",
        "anna",
        path,
        UserId("u-$path"),
        DeviceId("d-$path"),
        "r-$path",
        null,
        localId,
    )

    @Test
    fun anInstallFromBeforeSeveralFoldersKeepsItsFolder() =
        runTest {
            // The keys that 0.2.0 wrote.
            val old =
                mutablePreferencesOf(
                    stringPreferencesKey("server_url") to "https://cloud.example.org",
                    stringPreferencesKey("login_name") to "anna",
                    stringPreferencesKey("repository_path") to "Familie",
                    stringPreferencesKey("user_id") to "u1",
                    stringPreferencesKey("device_id") to "d1",
                )
            val store = DataStoreAccountStore(MemoryDataStore(old))
            val main = store.folders.first().single()
            assertEquals(AccountSettings.MAIN_FOLDER, main.localId)
            assertEquals(
                "https://cloud.example.org|anna",
                main.credentialKey,
                "the app password is found under the old key",
            )
        }

    @Test
    fun theDisplayNameIsNeverEmpty() {
        assertEquals("Family", folder("Familie", "a").copy(repoName = "Family").displayName)
        assertEquals("Familie", folder("Haushalt/Familie/", "a").displayName)
        assertEquals("cloud.example.org", folder("", "a").displayName, "the root folder of an account")
        assertEquals("Familie", folder("Familie", "a").copy(repoName = " ").displayName)
    }

    @Test
    fun moreFoldersRemoveAndActive() =
        runTest {
            val store = DataStoreAccountStore(MemoryDataStore())
            store.save(folder("Familie", AccountSettings.MAIN_FOLDER))
            store.save(folder("WG", "f2"))
            store.save(folder("Verein", "f3").copy(repoName = "Club"))
            store.save(folder("WG", "f2").copy(repoName = "Flat"))
            assertEquals(listOf("Familie", "Flat", "Club"), store.folders.first().map { it.displayName })
            store.setActive("f3")
            assertEquals("f3", store.active.first())
            store.remove("f3")
            assertEquals(null, store.active.first(), "removing the shown folder clears the choice")
            store.remove(AccountSettings.MAIN_FOLDER)
            assertEquals(listOf("f2"), store.folders.first().map { it.localId })
        }

    @Test
    fun theDescriptionIsStoredForEveryFolder() =
        runTest {
            val data = MemoryDataStore()
            val store = DataStoreAccountStore(data)
            val look = FolderLook(ColorToken("purple"), FolderPattern.DOTS)
            store.save(
                folder("Familie", AccountSettings.MAIN_FOLDER).copy(repoDescription = "Haushalt", repoLook = look),
            )
            store.save(folder("WG", "f2").copy(repoDescription = "Our flat", repoLook = look))
            val restored = DataStoreAccountStore(data).folders.first()
            assertEquals(listOf("Haushalt", "Our flat"), restored.map { it.repoDescription })
            assertEquals(listOf(look, look), restored.map { it.repoLook }, "the look (ADR-0032) too")
            store.save(folder("Familie", AccountSettings.MAIN_FOLDER))
            assertEquals(
                null,
                store.folders
                    .first()
                    .first()
                    .repoDescription,
                "a removed description is gone",
            )
        }
}
