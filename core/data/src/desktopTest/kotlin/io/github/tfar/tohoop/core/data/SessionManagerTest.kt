package io.github.tfar.tohoop.core.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.tfar.tohoop.core.data.db.TohoopDatabase
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.FolderPattern
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.webdav.DavCredentials
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SessionManagerTest {
    private class MemoryCredentialStore : CredentialStore {
        val secrets = mutableMapOf<String, String>()

        override suspend fun save(
            key: String,
            secret: String,
        ) {
            secrets[key] = secret
        }

        override suspend fun load(key: String): String? = secrets[key]

        override suspend fun delete(key: String) {
            secrets.remove(key)
        }
    }

    private var nextId = 0
    private val accounts = AccountStore.InMemory()
    private val credentials = MemoryCredentialStore()

    // In-memory databases per file name, kept across managers so a restart finds its data.
    private val drivers = mutableMapOf<String, JdbcSqliteDriver>()
    private val databases =
        FolderDatabases(
            driver = { name ->
                drivers.getOrPut(
                    name,
                ) { JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { TohoopDatabase.Schema.create(it) } }
            },
            deleteFile = { name -> drivers.remove(name) },
        )
    private val account = NextcloudAccount(Url("https://cloud.example.org"), DavCredentials("anna", "app-password"))

    /** `tohoop.json` per folder path, as the server has it. Paths without one answer 503. */
    private val markers = mutableMapOf<String, String>()

    private val server =
        MockEngine { request ->
            val folder =
                request.url.encodedPath
                    .removeSuffix("/tohoop.json")
                    .substringAfterLast('/')
            markers[folder]?.let { respond(it, HttpStatusCode.OK) } ?: respond("", HttpStatusCode.ServiceUnavailable)
        }

    private fun TestScope.manager() =
        SessionManager(
            accounts,
            credentials,
            RepositorySetup(HttpClient(server)),
            databases,
            Compressor.None,
            PowerState { false },
            PlatformInfo("Desktop test"),
            FakeClock(),
            StandardTestDispatcher(testScheduler),
            IdGenerator { "id-" + (++nextId) },
            DeviceSettings.InMemory(),
            { _, _ -> },
            AttachmentPlatform(
                { AttachmentFiles.InMemory() },
                { _, _, _ -> null },
                StandardTestDispatcher(testScheduler),
            ),
        )

    @Test
    fun connectRegistersUserAndDeviceAndSurvivesARestart() =
        runTest {
            val first = manager()
            assertEquals(SessionState.NotConnected, first.open())
            first.connect(account, "Familie", JoinAs.NewPerson(emoji = "🌻", nickname = "Anna"))
            val connected = assertIs<SessionState.Connected>(first.state.value)
            assertEquals("app-password", credentials.secrets[connected.account.credentialKey])
            assertEquals("Familie", connected.account.repositoryPath)

            val view = connected.coordinator.view.value
            val userId = connected.account.userId
            assertEquals("Anna", view.users.getValue(userId).nickname)
            assertEquals(UserId(userId.value), view.devices.getValue(connected.account.deviceId).userId)

            // "Restart": a new manager on the same stores and database.
            val restored = assertIs<SessionState.Connected>(manager().open())
            assertEquals(connected.account, restored.account)
            assertEquals(view, restored.coordinator.view.value)
        }

    @Test
    fun missingAppPasswordAsksForANewLogin() =
        runTest {
            manager().connect(account, "Familie", JoinAs.NewPerson(emoji = "🌻", nickname = "Anna"))
            credentials.secrets.clear()
            assertIs<SessionState.CredentialsMissing>(manager().open())
        }

    @Test
    fun appPasswordIsStoredOnlyInTheCredentialStore() =
        runTest {
            manager().connect(account, "Familie", JoinAs.NewPerson(emoji = "🌻", nickname = "Anna"))
            val settings = accounts.folders.value.single()
            assertEquals(false, "app-password" in settings.toString())
            val storedLines =
                databases
                    .open(AccountSettings.MAIN_FOLDER)
                    .replicaQueries
                    .selectPending()
                    .executeAsList()
            assertEquals(2, storedLines.size) // user and device registration
            assertEquals(false, storedLines.any { "app-password" in it })
        }

    @Test
    fun aSecondFolderHasItsOwnDatabaseLoginAndUser() =
        runTest {
            val manager = manager()
            manager.connect(account, "Familie", JoinAs.NewPerson(emoji = "🌻", nickname = "Anna"))
            val family = assertIs<SessionState.Connected>(manager.state.value)
            manager.folders.startAdding()
            assertEquals(SessionState.AddingFolder, manager.state.value)
            assertEquals(1, manager.allSessions().size, "the first folder stays open while adding")
            manager.connect(account, "WG", JoinAs.NewPerson(emoji = "🦊"))

            val flat = assertIs<SessionState.Connected>(manager.state.value)
            assertEquals(AccountSettings.MAIN_FOLDER, family.account.localId)
            assertEquals(false, flat.account.localId == AccountSettings.MAIN_FOLDER)
            assertEquals(false, flat.account.credentialKey == family.account.credentialKey, "separate login per folder")
            assertEquals(false, flat.account.userId == family.account.userId)
            assertEquals(
                listOf("Familie" to false, "WG" to true),
                manager.folderList.value.map { it.name to it.active },
            )
            assertEquals(1, flat.coordinator.view.value.users.size, "own database: only the new person")

            manager.folders.switchTo(family.account.localId)
            assertEquals(family.account.localId, (manager.state.value as SessionState.Connected).account.localId)

            // Restart: both folders come back, with the last shown one.
            val restarted = manager()
            val shown = assertIs<SessionState.Connected>(restarted.open())
            assertEquals(family.account.localId, shown.account.localId)
            assertEquals(2, restarted.allSessions().size)
        }

    @Test
    fun removingAFolderDeletesItsDataOnThisDevice() =
        runTest {
            val manager = manager()
            manager.connect(account, "Familie", JoinAs.NewPerson(emoji = "🌻"))
            manager.folders.startAdding()
            manager.connect(account, "WG", JoinAs.NewPerson(emoji = "🦊"))
            val flat = (manager.state.value as SessionState.Connected).account
            manager.folders.remove(flat.localId)
            assertEquals(listOf("Familie"), manager.folderList.value.map { it.name })
            assertEquals(AccountSettings.MAIN_FOLDER, (manager.state.value as SessionState.Connected).account.localId)
            assertEquals(null, credentials.secrets[flat.credentialKey])
            assertEquals(false, FolderDatabases.fileName(flat.localId) in drivers.keys)

            manager.folders.remove(AccountSettings.MAIN_FOLDER)
            assertEquals(SessionState.NotConnected, manager.state.value)
        }

    @Test
    fun cancelAddingShowsTheFolderAgain() =
        runTest {
            val manager = manager()
            manager.connect(account, "Familie", JoinAs.NewPerson(emoji = "🌻"))
            manager.folders.startAdding()
            manager.folders.cancelAdding()
            assertIs<SessionState.Connected>(manager.state.value)
        }

    @Test
    fun findPersonReportsAnUnreachableServer() =
        runTest {
            assertIs<PersonLookup.Unavailable>(manager().findPerson(account, "Familie", "K7P2QX"))
        }

    @Test
    fun namesAndDescriptionsOfAllFoldersAreRefreshedAndKept() =
        runTest {
            val manager = manager()
            manager.connect(account, "Familie", JoinAs.NewPerson(emoji = "🌻"))
            manager.folders.startAdding()
            manager.connect(account, "WG", JoinAs.NewPerson(emoji = "🦊"))
            assertEquals(listOf("Familie", "WG"), manager.folderList.value.map { it.name })

            // Someone else names both folders "Tohoop" and describes the flat (ADR-0031).
            markers["Familie"] = """{"formatVersion":"1.0","repoId":"r1","name":"Tohoop"}"""
            markers["WG"] =
                """{"formatVersion":"1.0","repoId":"r2","name":"Tohoop","description":"Our flat","color":"teal","pattern":"stripes"}"""
            manager.folders.refreshFolderNames()

            val folders = manager.folderList.value
            assertEquals(listOf("Tohoop", "Tohoop"), folders.map { it.name }, "also the folder that is not shown")
            assertEquals(listOf(null, "Our flat"), folders.map { it.description })
            assertEquals(listOf("cloud.example.org · /Familie", "cloud.example.org · /WG"), folders.map { it.location })
            // ADR-0032: WG shares its look; Familie gets one that WG does not use.
            assertEquals(FolderLook(ColorToken("teal"), FolderPattern.STRIPES), folders[1].look)
            assertEquals(listOf(false, true), folders.map { it.lookChosen })
            assertEquals(FolderLook(ColorToken("purple"), FolderPattern.DOTS), folders[0].look)

            val restarted = manager()
            restarted.open()
            assertEquals(folders, restarted.folderList.value, "cached on this device")
        }
}
