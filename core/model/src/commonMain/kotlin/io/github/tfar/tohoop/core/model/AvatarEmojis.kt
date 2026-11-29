package io.github.tfar.tohoop.core.model

/**
 * The avatar emojis a person can choose. A fixed set of single-codepoint emojis that render on
 * Android, macOS and Windows, so every device shows the same avatar.
 */
public object AvatarEmojis {
    public val all: List<String> =
        listOf(
            // Animals
            "🐶",
            "🐱",
            "🐭",
            "🐹",
            "🐰",
            "🦊",
            "🐻",
            "🐼",
            "🐨",
            "🐯",
            "🦁",
            "🐮",
            "🐷",
            "🐸",
            "🐵",
            "🐔",
            "🐧",
            "🐦",
            "🦉",
            "🦄",
            "🐝",
            "🦋",
            "🐢",
            "🐙",
            "🐳",
            "🐬",
            "🦀",
            "🦔",
            "🦦",
            "🦥",
            // Plants and nature
            "🌻",
            "🌷",
            "🌵",
            "🌲",
            "🍀",
            "🍄",
            "🌈",
            "⭐",
            "🌙",
            "🔥",
            // Food
            "🍎",
            "🍋",
            "🍉",
            "🍓",
            "🍒",
            "🥕",
            "🥑",
            "🍕",
            "🧁",
            "🍩",
            // Objects
            "⚽",
            "🎸",
            "🎨",
            "🚲",
            "🚀",
            "🎈",
            "📚",
            "🧩",
            "🎲",
            "🪁",
        )

    /** The avatars that people other than [me] use. Older data may hold emojis outside [all]. */
    public fun taken(
        users: Collection<User>,
        me: UserId?,
    ): Set<String> = users.filter { it.id != me }.mapNotNull { it.avatarEmoji?.takeIf(String::isNotBlank) }.toSet()
}
