package io.github.tfar.tohoop.core.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.tfar.tohoop.core.data.db.TohoopDatabase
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SessionManagerTest {
    private class MemoryAccountStore : AccountStore {
        override val account = MutableStateFlow<AccountSettings?>(null)

        override suspend fun save(settings: AccountSettings) {
            account.value = settings
        }

        override suspend fun clear() {
            account.value = null
        }
    }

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
    private val accounts = MemoryAccountStore()
    private val credentials = MemoryCredentialStore()
    private val database =
        TohoopDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { TohoopDatabase.Schema.create(it) })
    private val account = NextcloudAccount(Url("https://cloud.example.org"), DavCredentials("anna", "app-password"))

    private fun TestScope.manager() =
        SessionManager(
            accounts,
            credentials,
            RepositorySetup(HttpClient(MockEngine { respond("", HttpStatusCode.ServiceUnavailable) })),
            database,
            Compressor.None,
            PowerState { false },
            PlatformInfo("Desktop test"),
            FakeClock(),
            StandardTestDispatcher(testScheduler),
            IdGenerator { "id-" + (++nextId) },
            DeviceSettings.InMemory(),
            UploadScheduler.None,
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
            val settings = checkNotNull(accounts.account.value)
            assertEquals(false, "app-password" in settings.toString())
            val storedLines = database.replicaQueries.selectPending().executeAsList()
            assertEquals(2, storedLines.size) // user and device registration
            assertEquals(false, storedLines.any { "app-password" in it })
        }

    @Test
    fun findPersonReportsAnUnreachableServer() =
        runTest {
            assertIs<PersonLookup.Unavailable>(manager().findPerson(account, "Familie", "K7P2QX"))
        }
}
