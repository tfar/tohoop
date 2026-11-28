package io.github.tfar.tohoop.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Brand seed colors. Composables must use MaterialTheme.colorScheme roles, never these values.
private val Teal40 = Color(0xFF00696E)
private val Teal80 = Color(0xFF4CD9E0)
private val Clay40 = Color(0xFF8B5000)
private val Clay80 = Color(0xFFFFB86E)

private val LightColors = lightColorScheme(primary = Teal40, secondary = Clay40)
private val DarkColors = darkColorScheme(primary = Teal80, secondary = Clay80)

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
