package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.User
import io.github.tfar.tohoop.core.model.UserId

/** Reads user entities: profile and per-user settings such as favorites. */
internal class UserRecords(
    private val records: Map<String, EntityRecord>,
    private val lists: Set<ListId>,
) {
    val users: Map<UserId, User> =
        records
            .map { (id, record) ->
                UserId(id) to
                    User(
                        UserId(id),
                        record.string(Fields.NICKNAME).orEmpty(),
                        record.string(Fields.AVATAR_EMOJI),
                        record.color(),
                    )
            }.toMap()

    /** Favorite lists per user. Deleted lists are left out. */
    val favorites: Map<UserId, Set<ListId>> =
        records
            .map { (id, record) ->
                UserId(id) to
                    record.sets[Fields.FAVORITES]
                        ?.elements()
                        .orEmpty()
                        .map(::ListId)
                        .filter { it in lists }
                        .toSet()
            }.filter { it.second.isNotEmpty() }
            .toMap()
}
