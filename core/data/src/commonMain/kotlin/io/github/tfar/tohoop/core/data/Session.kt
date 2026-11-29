package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.data.db.TohoopDatabase
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.Compactor
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.SyncEngine
import io.github.tfar.tohoop.core.sync.SyncResult
import io.github.tfar.tohoop.core.sync.materialize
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
        /** Typed changes. Feature code uses them instead of raw operations. */
        val commands: RepositoryCommands,
    ) : SessionState

    /** Account settings exist, but the app password is missing from the credential store. */
    public data class CredentialsMissing(
        val account: AccountSettings,
    ) : SessionState
}

/** How this install joins a repository (ADR-0015). */
public sealed interface JoinAs {
    /** A new person with this nickname. */
    public data class NewPerson(
        val nickname: String,
    ) : JoinAs

    /** An existing person, found by link code ([RepositoryConnector.findPerson]). */
    public data class ExistingPerson(
        val user: UserId,
    ) : JoinAs
}

/** Result of looking up a link code in a repository. */
public sealed interface PersonLookup {
    public data class Found(
        val user: UserId,
        val nickname: String,
    ) : PersonLookup

    /** No person has this code. The other device may not have synced yet. */
    public data object NotFound : PersonLookup

    public data object Expired : PersonLookup

    public data class Unavailable(
        val message: String,
    ) : PersonLookup
}

/** Connects this install to a repository. [SessionManager] implements it; tests use a fake. */
public interface RepositoryConnector {
    public suspend fun connect(
        account: NextcloudAccount,
        path: String,
        joinAs: JoinAs,
    )

    /** Finds the person with link [code] (and [expectedUser], from a QR code) in the repository at [path]. */
    public suspend fun findPerson(
        account: NextcloudAccount,
        path: String,
        code: String,
        expectedUser: UserId? = null,
    ): PersonLookup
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
    private val ids: IdGenerator,
    private val settings: DeviceSettings,
    private val uploads: UploadScheduler,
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
                    else -> connected(withRepoId(account, secret), coordinator(account, secret))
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
        joinAs: JoinAs,
    ): Unit =
        mutex.withLock {
            val user = (joinAs as? JoinAs.ExistingPerson)?.user ?: UserId("usr-" + Uuid.random())
            val settings =
                AccountSettings(
                    serverUrl = account.server.toString(),
                    loginName = account.credentials.loginName,
                    repositoryPath = path,
                    userId = user,
                    deviceId = DeviceId("dev-" + Uuid.random()),
                    repoId = (setup.inspect(account, path) as? FolderState.Repository)?.marker?.repoId,
                )
            credentials.save(settings.credentialKey, account.credentials.password)
            accounts.save(settings)
            val coordinator = coordinator(settings, account.credentials.password)
            val session = connected(settings, coordinator)
            val members = session.commands.members
            when (joinAs) {
                is JoinAs.NewPerson ->
                    members.register(
                        settings.userId,
                        settings.deviceId,
                        joinAs.nickname,
                        platform.name,
                    )
                is JoinAs.ExistingPerson -> {
                    // Never overwrite the person's profile; only add this device and use up the code.
                    members.registerDevice(settings.userId, settings.deviceId, platform.name)
                    members.clearLinkCode(settings.userId)
                }
            }
            stateFlow.value = session
        }

    override suspend fun findPerson(
        account: NextcloudAccount,
        path: String,
        code: String,
        expectedUser: UserId?,
    ): PersonLookup {
        // A throwaway in-memory replica reads the repository. It uploads nothing.
        val probe = Replica(DeviceId("probe-" + Uuid.random()), UserId("probe"), clock)
        val result = SyncEngine(setup.repositoryClient(account, path), compressor).sync(probe)
        if (result is SyncResult.Failure) return PersonLookup.Unavailable(result.failure.toString())
        val view = probe.state.materialize()
        val match =
            view.linkOffers.entries.firstOrNull { (user, offer) ->
                offer.code == code &&
                    (expectedUser == null || user == expectedUser)
            }
        return when {
            match == null -> PersonLookup.NotFound
            !match.value.isValidAt(clock.now()) -> PersonLookup.Expired
            else -> PersonLookup.Found(match.key, view.users[match.key]?.nickname.orEmpty())
        }
    }

    /** Fills in the repository id for installs from before M5, once. Offline: try again next start. */
    private suspend fun withRepoId(
        settings: AccountSettings,
        secret: String,
    ): AccountSettings {
        if (settings.repoId != null) return settings
        val account = NextcloudAccount(Url(settings.serverUrl), DavCredentials(settings.loginName, secret))
        val repoId = (setup.inspect(account, settings.repositoryPath) as? FolderState.Repository)?.marker?.repoId
        return settings.copy(repoId = repoId).also { if (repoId != null) accounts.save(it) }
    }

    private fun connected(
        settings: AccountSettings,
        coordinator: SyncCoordinator,
    ) = SessionState.Connected(settings, coordinator, RepositoryCommands(coordinator, ids, settings.userId))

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
        val remote = setup.repositoryClient(account, settings.repositoryPath)
        val engine = SyncEngine(remote, compressor)
        return SyncCoordinator(
            replica,
            engine,
            replicaDispatcher,
            power,
            clock,
            Compactor(remote, compressor, clock),
            this.settings,
            uploads,
        )
    }
}
