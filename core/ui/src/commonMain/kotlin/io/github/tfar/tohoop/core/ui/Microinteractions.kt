package io.github.tfar.tohoop.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/**
 * Text that gets struck through when [struck] turns true: the line grows from start to end
 * on every line of the text (ADR-0023). With reduced motion the line is there at once. The
 * state itself must also be in the semantics, for example a checked check box.
 */
@Composable
public fun StrikeText(
    text: String,
    struck: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
) {
    val motion = LocalMotion.current
    val progress by animateFloatAsState(if (struck) 1f else 0f, motion.slowEffects(), label = "strike")
    val color by animateColorAsState(
        if (struck) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        motion.defaultEffects(),
        label = "strikeColor",
    )
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text,
        style = style,
        color = color,
        onTextLayout = { layout = it },
        modifier =
            modifier.drawWithContent {
                drawContent()
                val lines = layout ?: return@drawWithContent
                if (progress <= 0f) return@drawWithContent
                for (line in 0 until lines.lineCount) {
                    val y = (lines.getLineTop(line) + lines.getLineBottom(line)) / 2
                    val start = lines.getLineLeft(line)
                    val end = start + (lines.getLineRight(line) - start) * progress
                    drawLine(color, Offset(start, y), Offset(end, y), strokeWidth = STRIKE_WIDTH.toPx())
                }
            },
    )
}

/**
 * Scale of a check box or icon: a short pop with overshoot each time [done] turns true.
 * 1 at rest and with reduced motion.
 */
@Composable
public fun popScale(done: Boolean): Float {
    val motion = LocalMotion.current
    val scale = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(done) }
    LaunchedEffect(done) {
        val popped = done && !previous
        previous = done
        if (popped && !motion.reduced) {
            scale.snapTo(POP_START)
            // The fast spatial spring overshoots past 1 and settles: the "pop".
            scale.animateTo(1f, motion.fastSpatial())
        }
    }
    return scale.value
}

/**
 * Rotation in degrees of a status icon while [active], for example sync. This is the one
 * loop that ADR-0023 allows: it shows that work runs. 0 when idle or with reduced motion.
 */
@Composable
public fun spinAngle(active: Boolean): Float {
    if (!active || LocalMotion.current.reduced) return 0f
    val transition = rememberInfiniteTransition(label = "spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = FULL_TURN,
        animationSpec = infiniteRepeatable(tween(SPIN_MILLIS, easing = LinearEasing), RepeatMode.Restart),
        label = "spinAngle",
    )
    return angle
}

/**
 * A lazy list row that fades in, fades out and slides to its new place, for example after a
 * check, a move or an undo (ADR-0023). No animation with reduced motion. Use it on the root
 * of the item.
 */
@Composable
public fun Modifier.itemMotion(scope: LazyItemScope): Modifier {
    val motion = LocalMotion.current
    return with(scope) {
        this@itemMotion.animateItem(
            fadeInSpec = motion.orNull(motion.defaultEffects()),
            placementSpec = motion.orNull(motion.defaultSpatial()),
            fadeOutSpec = motion.orNull(motion.defaultEffects()),
        )
    }
}

/** Rotation in degrees of an expand arrow: 0 when open, a half turn when closed. */
@Composable
public fun expandTurn(expanded: Boolean): Float {
    val turn by animateFloatAsState(
        if (expanded) 0f else HALF_TURN,
        LocalMotion.current.defaultSpatial(),
        label = "expand",
    )
    return turn
}

private const val HALF_TURN = 180f
private const val POP_START = 0.8f
private const val FULL_TURN = 360f
private const val SPIN_MILLIS = 1000
private val STRIKE_WIDTH = 1.5.dp
