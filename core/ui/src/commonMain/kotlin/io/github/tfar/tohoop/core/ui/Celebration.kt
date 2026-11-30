package io.github.tfar.tohoop.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * A short particle burst for a milestone (ADR-0023 rule 3), for example the last open task
 * of a list. It draws over the content, takes no input and has no semantics. A new [key]
 * plays it once. [origin] is in pixels of this composable; null means the top center.
 * Nothing plays with reduced motion.
 */
@Composable
public fun CelebrationBurst(
    key: Int,
    origin: Offset?,
    /** Called once when the burst ended, or at once with reduced motion. */
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = LocalMotion.current
    if (motion.reduced) {
        LaunchedEffect(key) { onDone() }
        return
    }
    val colors =
        with(MaterialTheme.colorScheme) { listOf(primary, secondary, tertiary, primaryContainer, tertiaryContainer) }
    val particles = remember(key) { particles(key, colors) }
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        progress.animateTo(1f, motion.burst())
        onDone()
    }
    if (progress.value >= 1f) return
    Canvas(modifier.fillMaxSize()) {
        val start = origin ?: Offset(size.width / 2, size.height * TOP_CENTER)
        val t = progress.value
        val distance = BURST_DISTANCE.toPx()
        val fall = BURST_FALL.toPx()
        particles.forEach { p ->
            val x = start.x + cos(p.angle) * p.speed * distance * t
            val y = start.y + sin(p.angle) * p.speed * distance * t + fall * t * t
            drawCircle(p.color.copy(alpha = 1f - t), radius = p.size * PARTICLE_SIZE.toPx(), center = Offset(x, y))
        }
    }
}

private class Particle(
    val angle: Float,
    val speed: Float,
    val size: Float,
    val color: Color,
)

/** The same key gives the same particles: stable in screenshots and tests. */
private fun particles(
    key: Int,
    colors: List<Color>,
): List<Particle> {
    val random = Random(key)
    return List(PARTICLES) { index ->
        Particle(
            angle = (index.toFloat() / PARTICLES) * 2 * PI.toFloat() + random.nextFloat() * SPREAD,
            speed = MIN_SPEED + random.nextFloat() * (1 - MIN_SPEED),
            size = MIN_SIZE + random.nextFloat() * (1 - MIN_SIZE),
            color = colors[index % colors.size],
        )
    }
}

private const val PARTICLES = 24
private const val SPREAD = 0.4f
private const val MIN_SPEED = 0.5f
private const val MIN_SIZE = 0.5f
private const val TOP_CENTER = 0.25f
private val BURST_DISTANCE = 96.dp
private val BURST_FALL = 48.dp
private val PARTICLE_SIZE = 4.dp
