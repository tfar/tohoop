package io.github.tfar.tohoop.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * Returns the platform dynamic color scheme, or null if the platform has none.
 * Android uses the wallpaper colors (Material You). Desktop returns null.
 */
@Composable
internal expect fun dynamicColorScheme(darkTheme: Boolean): ColorScheme?

/** App theme. Supports light, dark and dynamic color (AGENTS.md §7.4). */
@Composable
public fun TohoopTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = dynamicColorScheme(darkTheme) ?: if (darkTheme) DarkColors else LightColors
    MaterialTheme(colorScheme = colorScheme, content = content)
}
