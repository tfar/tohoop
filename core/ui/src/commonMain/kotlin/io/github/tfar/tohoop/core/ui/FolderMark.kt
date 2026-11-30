package io.github.tfar.tohoop.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.FolderPattern
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.pattern_checks
import io.github.tfar.tohoop.core.ui.resources.pattern_dots
import io.github.tfar.tohoop.core.ui.resources.pattern_solid
import io.github.tfar.tohoop.core.ui.resources.pattern_stripes
import io.github.tfar.tohoop.core.ui.resources.pattern_waves
import io.github.tfar.tohoop.core.ui.resources.pattern_zigzag
import org.jetbrains.compose.resources.StringResource
import kotlin.math.PI
import kotlin.math.sin

/**
 * The strong shade of a folder color for marks (ADR-0032): the dark tone on light surfaces,
 * the light tone on dark surfaces, so the mark stands out in every theme.
 */
@Composable
public fun folderColor(look: FolderLook): Color {
    val color = ListColor.of(look.color) ?: ListColor.GREY
    return if (MaterialTheme.colorScheme.surface.luminance() < DARK_SURFACE) color.light else color.dark
}

/**
 * The folder mark of a row in the merged overview (ADR-0032): a faint tint of [color] behind
 * the row and a bar at its start in the folder pattern. The row says the folder name in words.
 */
public fun Modifier.folderMark(
    look: FolderLook,
    color: Color,
    width: Dp = MARK_WIDTH,
): Modifier =
    drawBehind {
        drawRect(color.copy(alpha = TINT_ALPHA))
        val bar = width.toPx()
        clipRect(right = bar) { drawPattern(look.pattern, color, Size(bar, size.height)) }
    }

/** A swatch of a folder look, for the folder menu and the look picker. Decorative: pair it with text. */
@Composable
public fun FolderSwatch(
    look: FolderLook,
    modifier: Modifier = Modifier,
) {
    val color = folderColor(look)
    Canvas(modifier.clipToBounds()) { drawPattern(look.pattern, color, size) }
}

/** The label of a pattern, for the look picker. */
public fun FolderPattern.label(): StringResource =
    when (this) {
        FolderPattern.SOLID -> Res.string.pattern_solid
        FolderPattern.STRIPES -> Res.string.pattern_stripes
        FolderPattern.DOTS -> Res.string.pattern_dots
        FolderPattern.WAVES -> Res.string.pattern_waves
        FolderPattern.CHECKS -> Res.string.pattern_checks
        FolderPattern.ZIGZAG -> Res.string.pattern_zigzag
    }

/** Draws [pattern] in [color] into the area [area] at the top left. Non-solid patterns lie on a pale band. */
private fun DrawScope.drawPattern(
    pattern: FolderPattern,
    color: Color,
    area: Size,
) {
    val step = STEP.toPx()
    val line = LINE.toPx()
    if (pattern == FolderPattern.SOLID) {
        drawRect(color, size = area)
        return
    }
    drawRect(color.copy(alpha = BAND_ALPHA), size = area)
    when (pattern) {
        FolderPattern.STRIPES -> stripes(color, area, step, line)
        FolderPattern.DOTS -> dots(color, area, step)
        FolderPattern.WAVES -> drawPath(wave(area, step), color, style = Stroke(line))
        FolderPattern.CHECKS -> checks(color, area, step)
        FolderPattern.ZIGZAG -> drawPath(zigzag(area, step), color, style = Stroke(line))
        FolderPattern.SOLID -> Unit
    }
}

private fun DrawScope.stripes(
    color: Color,
    area: Size,
    step: Float,
    line: Float,
) {
    var y = -area.width
    while (y < area.height + area.width) {
        drawLine(color, Offset(0f, y + area.width), Offset(area.width, y), strokeWidth = line)
        y += step
    }
}

private fun DrawScope.dots(
    color: Color,
    area: Size,
    step: Float,
) {
    var row = 0
    var y = step / 2
    while (y < area.height) {
        var x = if (row % 2 == 0) step / 2 else step
        while (x < area.width + step / 2) {
            drawCircle(color, radius = step / DOT_PARTS, center = Offset(minOf(x, area.width - step / DOT_PARTS), y))
            x += step
        }
        y += step
        row++
    }
}

private fun DrawScope.checks(
    color: Color,
    area: Size,
    step: Float,
) {
    val cell = step / 2
    var row = 0
    var y = 0f
    while (y < area.height) {
        var x = if (row % 2 == 0) 0f else cell
        while (x < area.width) {
            drawRect(color, Offset(x, y), Size(cell, cell))
            x += step
        }
        y += cell
        row++
    }
}

/** A vertical wave through the middle of the area. */
private fun wave(
    area: Size,
    step: Float,
): Path =
    Path().apply {
        val mid = area.width / 2
        val amplitude = area.width / 2 - 1f
        moveTo(mid, 0f)
        var y = 0f
        while (y <= area.height) {
            lineTo(mid + amplitude * sin(2 * PI * y / (step * 2)).toFloat(), y)
            y += 1f
        }
    }

/** A vertical zigzag from side to side. */
private fun zigzag(
    area: Size,
    step: Float,
): Path =
    Path().apply {
        moveTo(0f, 0f)
        var y = 0f
        var right = true
        while (y <= area.height) {
            y += step / 2
            lineTo(if (right) area.width else 0f, y)
            right = !right
        }
    }

/** Bar width at the start of a row in the merged overview. */
private val MARK_WIDTH = 6.dp

/** Pattern repeat distance and line width. */
private val STEP = 6.dp
private val LINE = 1.5.dp

private const val TINT_ALPHA = 0.08f
private const val BAND_ALPHA = 0.3f
private const val DOT_PARTS = 3.5f
private const val DARK_SURFACE = 0.5f
