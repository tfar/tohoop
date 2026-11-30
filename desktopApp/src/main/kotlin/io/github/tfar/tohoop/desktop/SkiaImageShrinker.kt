package io.github.tfar.tohoop.desktop

import io.github.tfar.tohoop.core.data.ImageShrinker
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Scales pictures for attachments on desktop (ADR-0029) with Skia, which Compose already
 * ships: upright by the encoded orientation, scaled, written as JPEG without metadata.
 */
internal class SkiaImageShrinker : ImageShrinker {
    override fun shrink(
        bytes: ByteArray,
        maxSide: Int,
        quality: Int,
    ): ByteArray? =
        runCatching {
            val origin = Codec.makeFromData(Data.makeFromBytes(bytes)).encodedOrigin
            val image = Image.makeFromEncoded(bytes)
            val turned = origin.swapsWidthHeight()
            val width = if (turned) image.height else image.width
            val height = if (turned) image.width else image.height
            val scale = minOf(1f, maxSide.toFloat() / max(width, height))
            val surface =
                Surface.makeRasterN32Premul(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )
            surface.canvas.scale(scale, scale)
            surface.canvas.concat(origin.toMatrix(image.width, image.height))
            surface.canvas.drawImage(image, 0f, 0f)
            surface.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, quality)?.bytes
        }.getOrNull()
}
