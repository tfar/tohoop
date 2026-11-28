package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields

/**
 * Typed changes to users and devices. Feature code uses commands like this one and never
 * builds operation field maps itself, so the file format stays inside the data layer.
 */
public class MemberCommands internal constructor(
    private val coordinator: SyncCoordinator,
) {
    /** Registers [device] for [user] with the user's [nickname]. */
    public suspend fun register(
        user: UserId,
        device: DeviceId,
        nickname: String,
        platformName: String,
    ): Unit =
        coordinator.change {
            setFields(EntityRef(EntityType.USER, user.value), mapOf(Fields.NICKNAME to FieldValues.string(nickname)))
            setFields(
                EntityRef(EntityType.DEVICE, device.value),
                mapOf(
                    Fields.USER_ID to FieldValues.string(user.value),
                    Fields.NAME to FieldValues.string(platformName),
                    Fields.PLATFORM to FieldValues.string(platformName),
                ),
            )
        }
}
