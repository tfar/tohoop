package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.webdav.NextcloudLogin
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Shared data bindings. The platform module must provide: `HttpClient`, `SqlDriver`,
 * `CredentialStore`, `AccountStore`, `Compressor`, `PowerState`, `PlatformInfo`, `Clock`
 * and a single-task `CoroutineDispatcher` named [REPLICA_DISPATCHER].
 */
public fun dataModule(): Module =
    module {
        single {
            io.github.tfar.tohoop.core.data.db
                .TohoopDatabase(get())
        }
        single { NextcloudLogin(get()) }
        single { RepositorySetup(get()) }
        single<RepositoryConnector> { get<SessionManager>() }
        single {
            SessionManager(
                accounts = get(),
                credentials = get(),
                setup = get(),
                database = get(),
                compressor = get(),
                power = get(),
                platform = get(),
                clock = get(),
                replicaDispatcher =
                    get(
                        org.koin.core.qualifier
                            .named(REPLICA_DISPATCHER),
                    ),
            )
        }
    }

/** Koin name of the dispatcher that confines the replica. */
public const val REPLICA_DISPATCHER: String = "replicaDispatcher"
