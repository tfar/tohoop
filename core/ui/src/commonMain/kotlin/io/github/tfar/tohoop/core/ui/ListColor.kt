package io.github.tfar.tohoop.core.ui

import androidx.compose.ui.graphics.Color
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.color_blue
import io.github.tfar.tohoop.core.ui.resources.color_green
import io.github.tfar.tohoop.core.ui.resources.color_grey
import io.github.tfar.tohoop.core.ui.resources.color_orange
import io.github.tfar.tohoop.core.ui.resources.color_pink
import io.github.tfar.tohoop.core.ui.resources.color_purple
import io.github.tfar.tohoop.core.ui.resources.color_red
import io.github.tfar.tohoop.core.ui.resources.color_teal
import io.github.tfar.tohoop.core.ui.resources.color_yellow
import org.jetbrains.compose.resources.StringResource

/**
 * The colors a list or tag can have. Data stores only the [token] key (design §4). The
 * theme picks a light or dark shade. Color never carries meaning alone: the UI shows the
 * name or the emoji next to it (AGENTS.md §8.2).
 */
public enum class ListColor(
    public val token: ColorToken,
    internal val light: Color,
    internal val dark: Color,
    public val label: StringResource,
) {
    TEAL(ColorToken("teal"), TealLight, TealDark, Res.string.color_teal),
    BLUE(ColorToken("blue"), BlueLight, BlueDark, Res.string.color_blue),
    GREEN(ColorToken("green"), GreenLight, GreenDark, Res.string.color_green),
    YELLOW(ColorToken("yellow"), YellowLight, YellowDark, Res.string.color_yellow),
    ORANGE(ColorToken("orange"), OrangeLight, OrangeDark, Res.string.color_orange),
    RED(ColorToken("red"), RedLight, RedDark, Res.string.color_red),
    PINK(ColorToken("pink"), PinkLight, PinkDark, Res.string.color_pink),
    PURPLE(ColorToken("purple"), PurpleLight, PurpleDark, Res.string.color_purple),
    GREY(ColorToken("grey"), GreyLight, GreyDark, Res.string.color_grey),
    ;

    public companion object {
        /** The palette entry of [token]. Unknown tokens from newer app versions give null. */
        public fun of(token: ColorToken?): ListColor? = entries.firstOrNull { it.token == token }
    }
}

// Light shades are Material 200 tones, dark shades 700 tones, so emojis stay readable on both.
private val TealLight = Color(0xFF80CBC4)
private val TealDark = Color(0xFF00796B)
private val BlueLight = Color(0xFF90CAF9)
private val BlueDark = Color(0xFF1976D2)
private val GreenLight = Color(0xFFA5D6A7)
private val GreenDark = Color(0xFF388E3C)
private val YellowLight = Color(0xFFFFF59D)
private val YellowDark = Color(0xFFFBC02D)
private val OrangeLight = Color(0xFFFFCC80)
private val OrangeDark = Color(0xFFF57C00)
private val RedLight = Color(0xFFEF9A9A)
private val RedDark = Color(0xFFD32F2F)
private val PinkLight = Color(0xFFF48FB1)
private val PinkDark = Color(0xFFC2185B)
private val PurpleLight = Color(0xFFCE93D8)
private val PurpleDark = Color(0xFF7B1FA2)
private val GreyLight = Color(0xFFE0E0E0)
private val GreyDark = Color(0xFF616161)
