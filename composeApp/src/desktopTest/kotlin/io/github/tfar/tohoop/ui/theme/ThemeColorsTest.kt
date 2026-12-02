package io.github.tfar.tohoop.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The fallback schemes set every brand role. A role left out takes Material's purple
 * baseline, which clashed with the teal primary on desktop.
 */
class ThemeColorsTest {
    @Test
    fun noBrandRoleKeepsTheMaterialBaseline() {
        assertNoBaseline(LightColors, lightColorScheme())
        assertNoBaseline(DarkColors, darkColorScheme())
    }

    private fun assertNoBaseline(
        scheme: ColorScheme,
        baseline: ColorScheme,
    ) {
        val same = brandRoles.filter { (_, role) -> role(scheme) == role(baseline) }.map { it.first }
        assertTrue(same.isEmpty(), "Roles with the Material baseline color: $same")
    }

    private val brandRoles: List<Pair<String, (ColorScheme) -> Any>> =
        listOf(
            "primary" to { it.primary },
            "primaryContainer" to { it.primaryContainer },
            "onPrimaryContainer" to { it.onPrimaryContainer },
            "inversePrimary" to { it.inversePrimary },
            "secondary" to { it.secondary },
            "secondaryContainer" to { it.secondaryContainer },
            "onSecondaryContainer" to { it.onSecondaryContainer },
            "tertiary" to { it.tertiary },
            "tertiaryContainer" to { it.tertiaryContainer },
            "onTertiaryContainer" to { it.onTertiaryContainer },
            "surface" to { it.surface },
            "onSurface" to { it.onSurface },
            "surfaceVariant" to { it.surfaceVariant },
            "onSurfaceVariant" to { it.onSurfaceVariant },
            "surfaceTint" to { it.surfaceTint },
            "surfaceContainer" to { it.surfaceContainer },
            "surfaceContainerHigh" to { it.surfaceContainerHigh },
            "surfaceContainerLow" to { it.surfaceContainerLow },
            "outline" to { it.outline },
            "outlineVariant" to { it.outlineVariant },
            "primaryFixed" to { it.primaryFixed },
            "secondaryFixed" to { it.secondaryFixed },
            "tertiaryFixed" to { it.tertiaryFixed },
        )
}
