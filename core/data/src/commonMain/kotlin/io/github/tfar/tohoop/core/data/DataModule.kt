package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.webdav.NextcloudLogin
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import kotlin.uuid.Uuid

/**
 * Shared data bindings. The platform module must provide: `HttpClient`, `FolderDatabases`,
 * `CredentialStore`, `AccountStore`, `ViewPreferences`, `DeviceSettings`, `Compressor`,
 * `PowerState`, `PlatformInfo`, `Clock`, `UpdateCrypto`, `DownloadFolder`,
 * `FolderUploadScheduler`, a single-task `CoroutineDispatcher` named [REPLICA_DISPATCHER],
 * and from the app module `UpdateTarget` and `UpdateInstaller`.
 */
public fun dataModule(): Module =
    module {
        single { NextcloudLogin(get()) }
        single { RepositorySetup(get()) }
        single<IdGenerator> { IdGenerator { Uuid.random().toString() } }
        single {
            SessionManager(
                accounts = get(),
                credentials = get(),
                setup = get(),
                databases = get(),
                compressor = get(),
                power = get(),
                platform = get(),
                clock = get(),
                replicaDispatcher = get(named(REPLICA_DISPATCHER)),
                ids = get(),
                settings = get(),
                uploads = get(),
                attachments = get(),
            )
        }
        single<RepositoryConnector> { get<SessionManager>() }
        single<ReminderLog> {
            (get<ViewPreferences>() as? DataStoreViewPreferences)?.reminderLog
                ?: ReminderLog.InMemory()
        }
        single { get<SessionManager>().let { s -> ListTargets(s::allSessions) { s.folderList.value } } }
        single { UpdateChecker(get(), get(), get(), get(), get(), get()) }
        single { SmartSync({ get<SessionManager>().allSessions() }, get(), get()) }
    }

/** Koin name of the dispatcher that confines the replica. */
public const val REPLICA_DISPATCHER: String = "replicaDispatcher"
