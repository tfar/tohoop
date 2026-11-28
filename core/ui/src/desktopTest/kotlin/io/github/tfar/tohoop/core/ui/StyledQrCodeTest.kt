package io.github.tfar.tohoop.core.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.jetbrains.skia.Bitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StyledQrCodeTest {
    private val uri = "tohoop://link?v=1&repo=4f1c2d3e-aaaa-bbbb-cccc-1234567890ab&user=user-1&code=HTPSUX"

    @Test
    fun paleAccentsAreDarkened() {
        // Material green 200, the light-theme list shade that scanners could not read.
        val pale = Color(0xFFA5D6A7)
        assertTrue(scannable(pale).luminance() <= 0.18f)
        val dark = Color(0xFF1B5E20)
        assertEquals(dark, scannable(dark))
    }

    @Test
    fun aPaleAccentQrCodeStillDecodes() {
        assertEquals(uri, decode(render(Color(0xFFA5D6A7), "🌻")))
        assertEquals(uri, decode(render(Color(0xFFFFF59D), null)))
    }

    // ImageComposeScene is experimental. It is approved for test code only (AGENTS.md §9).
    @OptIn(ExperimentalComposeUiApi::class)
    private fun render(
        accent: Color,
        emoji: String?,
    ): IntArray {
        val scene = ImageComposeScene(SIZE, SIZE, Density(2f)) { StyledQrCode(uri, accent, emoji, "QR") }
        try {
            val bitmap = Bitmap.makeFromImage(scene.render())
            return IntArray(SIZE * SIZE) { i -> bitmap.getColor(i % SIZE, i / SIZE) }
        } finally {
            scene.close()
        }
    }

    private fun decode(pixels: IntArray): String {
        val source = RGBLuminanceSource(SIZE, SIZE, pixels)
        return QRCodeReader()
            .decode(
                BinaryBitmap(HybridBinarizer(source)),
                mapOf(DecodeHintType.TRY_HARDER to true),
            ).text
    }

    private companion object {
        const val SIZE = 600
    }
}
