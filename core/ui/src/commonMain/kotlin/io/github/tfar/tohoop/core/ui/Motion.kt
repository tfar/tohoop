package io.github.tfar.tohoop.core.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The motion tokens of the app (ADR-0023): the spring values of the Material 3 expressive
 * scheme. Material3 1.9 keeps `MotionScheme` internal, so the values live here. With
 * [reduced], every token is an instant change.
 *
 * Use "spatial" for position and size, "effects" for color and alpha.
 */
@Immutable
public class Motion private constructor(
    public val reduced: Boolean,
) {
    public fun <T> fastSpatial(): FiniteAnimationSpec<T> = spec(SPATIAL_FAST_DAMPING, FAST_SPATIAL)

    public fun <T> defaultSpatial(): FiniteAnimationSpec<T> = spec(SPATIAL_DAMPING, DEFAULT_SPATIAL)

    public fun <T> slowSpatial(): FiniteAnimationSpec<T> = spec(SPATIAL_DAMPING, SLOW_SPATIAL)

    public fun <T> fastEffects(): FiniteAnimationSpec<T> = spec(EFFECTS_DAMPING, FAST_EFFECTS)

    public fun <T> defaultEffects(): FiniteAnimationSpec<T> = spec(EFFECTS_DAMPING, DEFAULT_EFFECTS)

    public fun <T> slowEffects(): FiniteAnimationSpec<T> = spec(EFFECTS_DAMPING, SLOW_EFFECTS)

    /** The milestone burst (ADR-0023 rule 3): a fixed time, because particles fly on a time line. */
    public fun burst(): FiniteAnimationSpec<Float> =
        if (reduced) snap() else tween(BURST_MILLIS, easing = LinearOutSlowInEasing)

    /** [value] when motion is on, null when reduced: for APIs where null means "no animation". */
    public fun <T : Any> orNull(value: T): T? = value.takeUnless { reduced }

    private fun <T> spec(
        damping: Float,
        stiffness: Float,
    ): FiniteAnimationSpec<T> = if (reduced) snap() else spring(dampingRatio = damping, stiffness = stiffness)

    public companion object {
        public val Full: Motion = Motion(reduced = false)
        public val Reduced: Motion = Motion(reduced = true)

        // Material 3 expressive tokens (ExpressiveMotionTokens in material3 1.9.0).
        private const val SPATIAL_FAST_DAMPING = 0.6f
        private const val SPATIAL_DAMPING = 0.8f
        private const val EFFECTS_DAMPING = 1f
        private const val FAST_SPATIAL = 800f
        private const val DEFAULT_SPATIAL = 380f
        private const val SLOW_SPATIAL = 200f
        private const val FAST_EFFECTS = 3800f
        private const val DEFAULT_EFFECTS = 1600f
        private const val SLOW_EFFECTS = 800f
        private const val BURST_MILLIS = 600
    }
}

/** The motion of the current screen. Tests can provide [Motion.Reduced]. */
public val LocalMotion: ProvidableCompositionLocal<Motion> = staticCompositionLocalOf { Motion.Full }

/** True if the platform asks for no animations, for example Android's "Remove animations". */
@Composable
public expect fun systemReducesMotion(): Boolean

/** Provides [LocalMotion]: reduced if the app setting [reduceSetting] or the platform asks for it. */
@Composable
public fun ProvideMotion(
    reduceSetting: Boolean,
    content: @Composable () -> Unit,
) {
    val reduced = reduceSetting || systemReducesMotion()
    CompositionLocalProvider(LocalMotion provides if (reduced) Motion.Reduced else Motion.Full, content = content)
}
