package io.github.tfar.tohoop.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * A QR code in Tohoop style: round modules, rounded finder patterns in the person's color, and
 * the person's emoji in the center. The code stays on a white card in dark theme too, because
 * scanners need dark modules on a light background.
 */
@Composable
public fun StyledQrCode(
    text: String,
    accent: Color,
    centerEmoji: String?,
    description: String,
    modifier: Modifier = Modifier,
) {
    val matrix = remember(text) { encodeQr(text) }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(Color.White, RoundedCornerShape(24.dp))
                .padding(16.dp)
                .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) { drawQr(matrix, accent) }
        if (centerEmoji != null) {
            Box(
                Modifier.fillMaxSize(LOGO_FRACTION).background(Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(centerEmoji, style = MaterialTheme.typography.headlineMedium)
            }
        }
    }
}

private fun DrawScope.drawQr(
    matrix: QrMatrix,
    accent: Color,
) {
    val cell = size.minDimension / matrix.size
    val ink = Color(INK)
    for (y in 0 until matrix.size) {
        for (x in 0 until matrix.size) {
            if (matrix.isDark(x, y) && !isFinder(x, y, matrix.size)) {
                drawCircle(ink, radius = cell * DOT_FRACTION, center = Offset((x + HALF) * cell, (y + HALF) * cell))
            }
        }
    }
    val last = matrix.size - FINDER
    listOf(0 to 0, last to 0, 0 to last).forEach { (fx, fy) -> drawFinder(Offset(fx * cell, fy * cell), cell, accent) }
}

private fun DrawScope.drawFinder(
    origin: Offset,
    cell: Float,
    accent: Color,
) {
    val outer = cell * FINDER
    drawRoundRect(
        accent,
        topLeft = origin + Offset(cell / 2, cell / 2),
        size = Size(outer - cell, outer - cell),
        cornerRadius = CornerRadius(cell * 2),
        style = Stroke(width = cell),
    )
    drawRoundRect(
        Color(INK),
        topLeft = origin + Offset(cell * 2, cell * 2),
        size = Size(cell * FINDER_CORE, cell * FINDER_CORE),
        cornerRadius = CornerRadius(cell),
    )
}

private fun isFinder(
    x: Int,
    y: Int,
    size: Int,
): Boolean = (x < FINDER && y < FINDER) || (x >= size - FINDER && y < FINDER) || (x < FINDER && y >= size - FINDER)

// Scanners need strong contrast: the center module color is near black, the frame uses the accent.
private const val INK = 0xFF1B1B1F
private const val FINDER = 7
private const val FINDER_CORE = 3
private const val HALF = 0.5f
private const val DOT_FRACTION = 0.42f
private const val LOGO_FRACTION = 0.22f
