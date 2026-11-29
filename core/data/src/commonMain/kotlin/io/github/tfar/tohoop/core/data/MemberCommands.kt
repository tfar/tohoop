package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.LinkCodes
import io.github.tfar.tohoop.core.model.LinkOffer
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import kotlin.random.Random
import kotlin.time.Instant

/**
 * Typed changes to users and devices. Feature code uses commands like this one and never
 * builds operation field maps itself, so the file format stays inside the data layer.
 * Registration and link codes are setup: undo does not reverse them (ADR-0019).
 */
public class MemberCommands internal constructor(
    private val coordinator: SyncCoordinator,
) {
    /** Registers [device] for a new [user] with the user's [profile]. */
    public suspend fun register(
        user: UserId,
        device: DeviceId,
        profile: Profile,
        platformName: String,
    ): Unit =
        coordinator.change(kind = null) {
            setFields(
                EntityRef(EntityType.USER, user.value),
                mapOf(
                    Fields.NICKNAME to FieldValues.string(profile.nickname?.trim().orEmpty()),
                    Fields.AVATAR_EMOJI to FieldValues.string(profile.emoji),
                ),
            )
            setFields(
                EntityRef(EntityType.DEVICE, device.value),
                mapOf(
                    Fields.USER_ID to FieldValues.string(user.value),
                    Fields.NAME to FieldValues.string(platformName),
                    Fields.PLATFORM to FieldValues.string(platformName),
                ),
            )
        }

    /** Registers [device] for an existing [user], without touching the user's profile (ADR-0015). */
    public suspend fun registerDevice(
        user: UserId,
        device: DeviceId,
        platformName: String,
    ): Unit =
        coordinator.change(kind = null) {
            setFields(
                EntityRef(EntityType.DEVICE, device.value),
                mapOf(
                    Fields.USER_ID to FieldValues.string(user.value),
                    Fields.NAME to FieldValues.string(platformName),
                    Fields.PLATFORM to FieldValues.string(platformName),
                ),
            )
        }

    /** Updates the shown profile of [user]. The nickname is optional: blank clears it. */
    public suspend fun updateProfile(
        user: UserId,
        nickname: String,
        avatarEmoji: String?,
        color: ColorToken?,
    ): Unit =
        coordinator.change {
            setFields(
                EntityRef(EntityType.USER, user.value),
                mapOf(
                    Fields.NICKNAME to FieldValues.string(nickname.trim()),
                    Fields.AVATAR_EMOJI to FieldValues.string(avatarEmoji?.trim()?.takeIf { it.isNotEmpty() }),
                    Fields.COLOR to FieldValues.string(color?.key),
                ),
            )
        }

    /** Creates a link code for [user], valid for [LinkCodes.VALIDITY] from [now] (ADR-0015). */
    public suspend fun createLinkCode(
        user: UserId,
        now: Instant,
        random: Random,
    ): LinkOffer {
        val offer = LinkOffer(LinkCodes.generate(random), now + LinkCodes.VALIDITY)
        coordinator.change(kind = null) {
            setFields(
                EntityRef(EntityType.USER, user.value),
                mapOf(
                    Fields.LINK_CODE to FieldValues.string(offer.code),
                    Fields.LINK_CODE_EXPIRES to FieldValues.string(offer.expires.toString()),
                ),
            )
        }
        return offer
    }

    public suspend fun clearLinkCode(user: UserId): Unit =
        coordinator.change(kind = null) {
            setFields(
                EntityRef(EntityType.USER, user.value),
                mapOf(
                    Fields.LINK_CODE to FieldValues.string(null),
                    Fields.LINK_CODE_EXPIRES to FieldValues.string(null),
                ),
            )
        }

    /**
     * Removes [device] from the person list. This does not revoke its Nextcloud access: revoke
     * the app password in Nextcloud for that (ADR-0004).
     */
    public suspend fun removeDevice(device: DeviceId): Unit =
        coordinator.change { delete(EntityRef(EntityType.DEVICE, device.value)) }
}

/** A new person's profile: the avatar emoji, and an optional nickname shown on hover. */
public data class Profile(
    val nickname: String?,
    val emoji: String,
)
