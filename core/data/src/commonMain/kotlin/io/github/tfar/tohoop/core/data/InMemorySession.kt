package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.sync.RemoteStore
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.SyncEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.time.Clock

/**
 * A connected session that keeps everything in memory. For tests and UI previews only: it
 * persists nothing and syncs with [remote] (usually a fake).
 */
public fun inMemorySession(
    remote: RemoteStore,
    clock: Clock,
    dispatcher: CoroutineDispatcher,
    ids: IdGenerator,
    user: UserId = UserId("user-1"),
    device: DeviceId = DeviceId("device-1"),
    power: PowerState = PowerState { false },
    repoId: String? = null,
): SessionState.Connected {
    val coordinator =
        SyncCoordinator(Replica(device, user, clock), SyncEngine(remote, Compressor.None), dispatcher, power, clock)
    val account = AccountSettings("https://example.invalid", "test", "Tohoop", user, device, repoId)
    return SessionState.Connected(account, coordinator, RepositoryCommands(coordinator, ids, user))
}
