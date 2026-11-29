package io.github.tfar.tohoop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.ui.Avatar
import io.github.tfar.tohoop.core.ui.AvatarPicker
import io.github.tfar.tohoop.core.ui.PersonName
import io.github.tfar.tohoop.ui.theme.TohoopTheme
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Emoji avatars replace names; the nickname shows only on hover. Approved test APIs as in MainFlowUiTest. */
@OptIn(ExperimentalTestApi::class)
class AvatarUiTest {
    private lateinit var originalLocale: Locale
    private val anna = PersonLabel(UserId("u1"), "Anna", "🌻", ColorToken("green"))

    @BeforeTest
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterTest
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun theNicknameShowsOnlyOnHover() =
        runComposeUiTest {
            setContent { TohoopTheme { Avatar(anna) } }
            assertEquals(0, onAllNodesWithText("Anna").fetchSemanticsNodes().size, "no visible nickname")
            onNodeWithContentDescription("Anna").performMouseInput { enter(center) }
            waitForIdle()
            onNodeWithText("Anna").assertExists()
            onNodeWithContentDescription("Anna").performMouseInput { exit() }
            waitForIdle()
            assertEquals(0, onAllNodesWithText("Anna").fetchSemanticsNodes().size)
        }

    @Test
    fun withoutAnEmojiTheNicknameIsShown() =
        runComposeUiTest {
            setContent { TohoopTheme { PersonName(anna.copy(emoji = null)) } }
            onNodeWithText("Anna").assertExists()
        }

    @Test
    fun takenAvatarsCannotBeChosen() =
        runComposeUiTest {
            var chosen: String? = null
            setContent { TohoopTheme { AvatarPicker(chosen, taken = setOf("🦊"), onSelect = { chosen = it }) } }
            onNodeWithContentDescription("🦊, already taken").assertIsNotEnabled()
            onNodeWithContentDescription("🐢").performClick()
            assertEquals("🐢", chosen)
        }
}
