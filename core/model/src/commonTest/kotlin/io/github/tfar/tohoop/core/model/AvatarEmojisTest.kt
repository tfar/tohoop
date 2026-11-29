package io.github.tfar.tohoop.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AvatarEmojisTest {
    private fun user(
        id: String,
        emoji: String?,
    ) = User(UserId(id), id, emoji, null)

    @Test
    fun theSetHasSixtyDifferentEmojis() {
        assertEquals(60, AvatarEmojis.all.size)
        assertEquals(AvatarEmojis.all.size, AvatarEmojis.all.toSet().size)
        assertTrue(AvatarEmojis.all.none { it.isBlank() })
    }

    @Test
    fun takenAreTheAvatarsOfOtherPeople() {
        val users = listOf(user("anna", "🌻"), user("ben", "🦊"), user("carla", null), user("dana", " "))
        assertEquals(setOf("🦊"), AvatarEmojis.taken(users, me = UserId("anna")))
        assertEquals(setOf("🌻", "🦊"), AvatarEmojis.taken(users, me = null))
    }

    @Test
    fun labelTextPrefersNicknameThenEmoji() {
        assertEquals("Anna", PersonLabel.of(UserId("u1"), user("Anna", "🌻")).text)
        assertEquals("🌻", PersonLabel.of(UserId("u1"), User(UserId("u1"), " ", "🌻", null)).text)
        assertEquals("u1", PersonLabel.of(UserId("u1"), null).text)
    }
}
