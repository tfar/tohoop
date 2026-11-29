package io.github.tfar.tohoop.core.model

/** How the app shows a person: an avatar emoji in the person's color, and an optional nickname. */
public data class PersonLabel(
    val id: UserId,
    val nickname: String?,
    val emoji: String?,
    val color: ColorToken?,
) {
    /**
     * Words for this person, for screen readers and the hover label: the nickname, else the
     * emoji (screen readers read its name), else the user id.
     */
    val text: String get() = nickname ?: emoji ?: id.value

    public companion object {
        /** The label of [id]. [user] is null for a person whose profile has not synced yet. */
        public fun of(
            id: UserId,
            user: User?,
        ): PersonLabel =
            PersonLabel(
                id,
                user?.nickname?.takeIf { it.isNotBlank() },
                user?.avatarEmoji?.takeIf { it.isNotBlank() },
                user?.color,
            )
    }
}
