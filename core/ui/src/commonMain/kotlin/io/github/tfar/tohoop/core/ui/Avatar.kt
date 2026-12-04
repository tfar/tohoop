package io.github.tfar.tohoop.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import io.github.tfar.tohoop.core.model.PersonLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * A person's avatar: the emoji on the person's color, or the first letter of the nickname.
 * If the person has an emoji, the nickname shows only on hover or long press. Screen readers
 * get [PersonLabel.text].
 */
@Composable
public fun Avatar(
    person: PersonLabel,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    val background = ListColor.of(person.color)?.shade() ?: MaterialTheme.colorScheme.surfaceVariant
    val hoverLabel = person.nickname?.takeIf { person.emoji != null }
    var pressed by remember { mutableStateOf(false) }
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val longPress = LocalViewConfiguration.current.longPressTimeoutMillis
    Box(
        modifier =
            modifier
                .size(size)
                .background(background, CircleShape)
                .hoverable(hover)
                .pointerInput(hoverLabel) {
                    if (hoverLabel == null) return@pointerInput
                    // Watches for a long press without consuming events, so a clickable parent still works.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        if (withTimeoutOrNull(longPress) { waitForUpOrCancellation() } == null) pressed = true
                    }
                }.semantics { contentDescription = person.text },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            person.emoji ?: person.text.take(1).uppercase(),
            // The emoji is a picture in a circle of fixed size: it follows the circle, not the font
            // scale, or a large font scale would cut it off. The name scales where it is shown.
            style =
                with(LocalDensity.current) {
                    val glyph = (size * EMOJI_SHARE).toSp()
                    TextStyle(
                        fontSize = glyph,
                        lineHeight = glyph,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                    )
                },
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (hoverLabel != null && (hovered || pressed)) HoverLabel(hoverLabel)
    }
    if (pressed) {
        LaunchedEffect(Unit) {
            delay(PRESS_LABEL_TIME)
            pressed = false
        }
    }
}

@Composable
private fun HoverLabel(text: String) {
    val gap = with(LocalDensity.current) { LABEL_GAP.roundToPx() }
    Popup(popupPositionProvider = remember(gap) { AboveOrBelow(gap) }) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        ) {
            // Screen readers already read the avatar's description; the label is visual only.
            Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(8.dp, 4.dp))
        }
    }
}

/**
 * The avatar, followed by the nickname only if the person has no emoji. Places that name a
 * person use this, so emoji avatars replace names everywhere.
 */
@Composable
public fun PersonName(
    person: PersonLabel,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(person, size = size)
        if (person.emoji == null) Text(person.text, style = MaterialTheme.typography.bodyMedium)
    }
}

private val PRESS_LABEL_TIME = 2.seconds

/**
 * Places the label above the avatar, or below it at the top edge of the window. The label never
 * covers the avatar: covering it would end the hover and hide the label again.
 */
private class AboveOrBelow(
    private val gap: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x =
            (anchorBounds.center.x - popupContentSize.width / 2)
                .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val above = anchorBounds.top - gap - popupContentSize.height
        return IntOffset(x, if (above >= 0) above else anchorBounds.bottom + gap)
    }
}

private val LABEL_GAP = 4.dp

private const val EMOJI_SHARE = 0.55f
