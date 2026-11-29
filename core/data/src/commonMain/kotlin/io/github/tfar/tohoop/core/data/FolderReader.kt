package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.AvatarEmojis
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.RepositoryView
import io.github.tfar.tohoop.core.sync.SyncEngine
import io.github.tfar.tohoop.core.sync.SyncResult
import io.github.tfar.tohoop.core.sync.materialize
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Reads a shared folder before this install joins it: link codes and avatars in use. */
internal class FolderReader(
    private val setup: RepositorySetup,
    private val compressor: Compressor,
    private val clock: Clock,
) {
    suspend fun findPerson(
        account: NextcloudAccount,
        path: String,
        code: String,
        expectedUser: UserId?,
    ): PersonLookup {
        val view =
            when (val read = read(account, path)) {
                is Read.Failed -> return PersonLookup.Unavailable(read.message)
                is Read.Done -> read.view
            }
        val match =
            view.linkOffers.entries.firstOrNull { (user, offer) ->
                offer.code == code &&
                    (expectedUser == null || user == expectedUser)
            }
        return when {
            match == null -> PersonLookup.NotFound
            !match.value.isValidAt(clock.now()) -> PersonLookup.Expired
            else -> PersonLookup.Found(PersonLabel.of(match.key, view.users[match.key]))
        }
    }

    suspend fun usedAvatars(
        account: NextcloudAccount,
        path: String,
    ): Set<String> =
        when (val read = read(account, path)) {
            is Read.Failed -> emptySet()
            is Read.Done -> AvatarEmojis.taken(read.view.users.values, me = null)
        }

    /** Reads the repository into a throwaway in-memory replica. It uploads nothing. */
    private suspend fun read(
        account: NextcloudAccount,
        path: String,
    ): Read {
        val probe = Replica(DeviceId("probe-" + Uuid.random()), UserId("probe"), clock)
        val result = SyncEngine(setup.repositoryClient(account, path), compressor).sync(probe)
        return if (result is SyncResult.Failure) {
            Read.Failed(
                result.failure.toString(),
            )
        } else {
            Read.Done(probe.state.materialize())
        }
    }

    private sealed interface Read {
        data class Done(
            val view: RepositoryView,
        ) : Read

        data class Failed(
            val message: String,
        ) : Read
    }
}
