package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.data.db.TohoopDatabase
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.SyncEngine
import io.github.tfar.tohoop.core.webdav.DavCredentials
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** The state of this install's connection to a repository. */
public sealed interface SessionState {
    /** Not checked yet. */
    public data object Loading : SessionState

    /** No repository is connected. Show the onboarding. */
    public data object NotConnected : SessionState

    public data class Connected(
        val account: AccountSettings,
        val coordinator: SyncCoordinator,
    ) : SessionState

    /** Account settings exist, but the app password is missing from the credential store. */
    public data class CredentialsMissing(
        val account: AccountSettings,
    ) : SessionState
}

/** Connects this install to a repository. [SessionManager] implements it; tests use a fake. */
public fun interface RepositoryConnector {
    public suspend fun connect(
        account: NextcloudAccount,
        path: String,
        nickname: String,
    )
}

/**
 * Opens the connected repository and keeps one [SyncCoordinator] for it. Use it as a
 * singleton.
 */
public class SessionManager internal constructor(
    private val accounts: AccountStore,
    private val credentials: CredentialStore,
    private val setup: RepositorySetup,
    private val database: TohoopDatabase,
    private val compressor: Compressor,
    private val power: PowerState,
    private val platform: PlatformInfo,
    private val clock: Clock,
    private val replicaDispatcher: CoroutineDispatcher,
) : RepositoryConnector {
    private val mutex = Mutex()
    private val stateFlow = MutableStateFlow<SessionState>(SessionState.Loading)

    public val state: StateFlow<SessionState> = stateFlow.asStateFlow()

    /** Loads the saved account, if any. Call once on app start. Safe to call again. */
    public suspend fun open(): SessionState =
        mutex.withLock {
            (stateFlow.value as? SessionState.Connected)?.let { return@withLock it }
            val account = accounts.current()
            val secret = account?.let { credentials.load(it.credentialKey) }
            val state =
                when {
                    account == null -> SessionState.NotConnected
                    secret == null -> SessionState.CredentialsMissing(account)
                    else -> SessionState.Connected(account, coordinator(account, secret))
                }
            stateFlow.value = state
            state
        }

    /**
     * Connects this install to the repository at [path] and registers this device for a new
     * user called [nickname]. The repository must exist (see [RepositorySetup]).
     */
    override suspend fun connect(
        account: NextcloudAccount,
        path: String,
        nickname: String,
    ): Unit =
        mutex.withLock {
            val settings =
                AccountSettings(
                    serverUrl = account.server.toString(),
                    loginName = account.credentials.loginName,
                    repositoryPath = path,
                    userId = UserId("usr-" + Uuid.random()),
                    deviceId = DeviceId("dev-" + Uuid.random()),
                )
            credentials.save(settings.credentialKey, account.credentials.password)
            accounts.save(settings)
            val coordinator = coordinator(settings, account.credentials.password)
            coordinator.change {
                setFields(
                    EntityRef(EntityType.USER, settings.userId.value),
                    mapOf(
                        Fields.NICKNAME to FieldValues.string(nickname),
                    ),
                )
                setFields(
                    EntityRef(EntityType.DEVICE, settings.deviceId.value),
                    mapOf(
                        Fields.USER_ID to FieldValues.string(settings.userId.value),
                        Fields.NAME to FieldValues.string(platform.name),
                        Fields.PLATFORM to FieldValues.string(platform.name),
                    ),
                )
            }
            stateFlow.value = SessionState.Connected(settings, coordinator)
        }

    private suspend fun coordinator(
        settings: AccountSettings,
        secret: String,
    ): SyncCoordinator {
        val account = NextcloudAccount(Url(settings.serverUrl), DavCredentials(settings.loginName, secret))
        val store = SqlReplicaStore(database)
        val replica =
            withContext(replicaDispatcher) {
                Replica(settings.deviceId, settings.userId, clock, store.load(), store)
            }
        val engine = SyncEngine(setup.repositoryClient(account, settings.repositoryPath), compressor)
        return SyncCoordinator(replica, engine, replicaDispatcher, power, clock)
    }
}
