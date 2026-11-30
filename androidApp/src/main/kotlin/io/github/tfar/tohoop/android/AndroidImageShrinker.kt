package io.github.tfar.tohoop.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import io.github.tfar.tohoop.core.data.ImageShrinker
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Scales photos for attachments (ADR-0029): decodes at a reduced sample size, turns the image
 * upright by its EXIF orientation, scales it and writes a JPEG. The new JPEG has no metadata,
 * so location and camera data are gone.
 */
internal class AndroidImageShrinker : ImageShrinker {
    override fun shrink(
        bytes: ByteArray,
        maxSide: Int,
        quality: Int,
    ): ByteArray? =
        decode(bytes, maxSide)?.let { decoded ->
            val scale = minOf(1f, maxSide.toFloat() / max(decoded.width, decoded.height))
            val matrix = orientation(bytes).apply { postScale(scale, scale) }
            val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            val out = ByteArrayOutputStream()
            upright.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (upright !== decoded) upright.recycle()
            decoded.recycle()
            out.toByteArray()
        }

    /** Decodes at the largest power-of-two reduction that stays above [maxSide]. Null if no image. */
    private fun decode(
        bytes: ByteArray,
        maxSide: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        return if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    /** The turn and mirror that the EXIF orientation tag asks for. */
    private fun orientation(bytes: ByteArray): Matrix {
        val tag =
            runCatching {
                ExifInterface(
                    ByteArrayInputStream(bytes),
                ).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        return Matrix().apply {
            when (tag) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
                    postScale(-1f, 1f)
                }

                ExifInterface.ORIENTATION_ROTATE_180 -> {
                    postRotate(HALF)
                }

                ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                    postScale(1f, -1f)
                }

                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    postRotate(QUARTER)
                    postScale(-1f, 1f)
                }

                ExifInterface.ORIENTATION_ROTATE_90 -> {
                    postRotate(QUARTER)
                }

                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    postRotate(-QUARTER)
                    postScale(-1f, 1f)
                }

                ExifInterface.ORIENTATION_ROTATE_270 -> {
                    postRotate(-QUARTER)
                }

                else -> {}
            }
        }
    }

    private companion object {
        const val QUARTER = 90f
        const val HALF = 180f
    }
}
