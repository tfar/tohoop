package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.data.db.TohoopDatabase
import io.github.tfar.tohoop.core.sync.Compactor
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.SyncEngine
import io.github.tfar.tohoop.core.webdav.DavCredentials
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.time.Clock

/** Builds a connected session: replica from the local database, sync engine and commands. */
internal class SessionFactory(
    private val setup: RepositorySetup,
    private val compressor: Compressor,
    private val power: PowerState,
    private val clock: Clock,
    private val replicaDispatcher: CoroutineDispatcher,
    private val ids: IdGenerator,
    private val settings: DeviceSettings,
    private val uploads: FolderUploadScheduler,
) {
    suspend fun open(
        account: AccountSettings,
        secret: String,
        database: TohoopDatabase,
    ): SessionState.Connected {
        val coordinator = coordinator(account, secret, database)
        return SessionState.Connected(account, coordinator, RepositoryCommands(coordinator, ids, account.userId))
    }

    private suspend fun coordinator(
        account: AccountSettings,
        secret: String,
        database: TohoopDatabase,
    ): SyncCoordinator {
        val store = SqlReplicaStore(database)
        val replica =
            withContext(replicaDispatcher) { Replica(account.deviceId, account.userId, clock, store.load(), store) }
        val remote = setup.repositoryClient(account.nextcloud(secret), account.repositoryPath)
        return SyncCoordinator(
            replica,
            SyncEngine(remote, compressor),
            replicaDispatcher,
            power,
            clock,
            Compactor(remote, compressor, clock),
            settings,
            { delay -> uploads.schedule(account.localId, delay) },
        )
    }
}

/** The Nextcloud account of these settings with the app password [secret]. */
internal fun AccountSettings.nextcloud(secret: String): NextcloudAccount =
    NextcloudAccount(Url(serverUrl), DavCredentials(loginName, secret))
