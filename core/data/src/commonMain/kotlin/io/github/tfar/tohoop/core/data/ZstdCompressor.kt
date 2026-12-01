package io.github.tfar.tohoop.core.data

import com.squareup.zstd.ZSTD_e_end
import com.squareup.zstd.getErrorName
import com.squareup.zstd.zstdCompressor
import com.squareup.zstd.zstdDecompressor
import io.github.tfar.tohoop.core.sync.Compressor
import com.squareup.zstd.ZstdCompressor as ZstdCctx
import com.squareup.zstd.ZstdDecompressor as ZstdDctx

/**
 * zstd for segment files (ADR-0002), on every target (ADR-0033). The output is a standard
 * zstd frame. Segments that zstd-jni wrote before stay readable.
 */
internal class ZstdCompressor : Compressor {
    override fun compress(data: ByteArray): ByteArray = zstdCompressor().use { compress(it, data) }

    override fun decompress(
        data: ByteArray,
        maxSize: Int,
    ): ByteArray? = zstdDecompressor().use { decompress(it, data, maxSize) }

    private fun compress(
        zstd: ZstdCctx,
        data: ByteArray,
    ): ByteArray {
        // Compression of a byte array in memory fails only on a programmer error.
        check(getErrorName(zstd.setParameter(COMPRESSION_LEVEL_PARAM, LEVEL)) == null) {
            "zstd rejected compression level $LEVEL"
        }
        var output = ByteArray(compressBound(data.size))
        var inPos = 0
        var outPos = 0
        while (true) {
            if (outPos == output.size) output = output.copyOf(output.size * 2)
            val remaining = zstd.compressStream2(output, output.size, outPos, data, data.size, inPos, ZSTD_e_end)
            check(getErrorName(remaining) == null) { "zstd compression failed: ${getErrorName(remaining)}" }
            inPos += zstd.inputBytesProcessed
            outPos += zstd.outputBytesProcessed
            if (remaining == 0L) return output.copyOf(outPos)
        }
    }

    private fun decompress(
        zstd: ZstdDctx,
        data: ByteArray,
        maxSize: Int,
    ): ByteArray? {
        // One byte over the limit tells "exactly maxSize" apart from "too large".
        val limit = maxSize + 1
        var output = ByteArray(minOf(limit, maxOf(data.size * 4, INITIAL_OUTPUT)))
        var inPos = 0
        var outPos = 0
        var result: ByteArray? = null
        var finished = false
        while (!finished) {
            if (outPos == output.size) output = output.copyOf(minOf(limit, output.size * 2))
            val hint = zstd.decompressStream(output, output.size, outPos, data, data.size, inPos)
            inPos += zstd.inputBytesProcessed
            outPos += zstd.outputBytesProcessed
            val refused = getErrorName(hint) != null || outPos > maxSize
            val inputUsed = !refused && inPos == data.size
            // A hint of 0 means the last frame is complete.
            val complete = inputUsed && hint == 0L
            // All input is used, but the frame needs more: the input is cut off.
            val cutOff = inputUsed && !complete && zstd.outputBytesProcessed == 0 && outPos < output.size
            if (complete) result = output.copyOf(outPos)
            finished = refused || complete || cutOff
        }
        return result
    }

    private companion object {
        const val LEVEL = 3

        /** `ZSTD_c_compressionLevel` in zstd.h. zstd-kmp has no constant for it. */
        const val COMPRESSION_LEVEL_PARAM = 100

        const val INITIAL_OUTPUT = 64 * 1024

        /** `ZSTD_COMPRESSBOUND` in zstd.h: the largest output for [size] input bytes. */
        fun compressBound(size: Int): Int =
            size + (size shr BLOCK_SHIFT) + if (size < SMALL_INPUT) (SMALL_INPUT - size) shr SMALL_SHIFT else 0

        const val SMALL_INPUT = 128 * 1024
        const val BLOCK_SHIFT = 8
        const val SMALL_SHIFT = 11
    }
}
