package io.github.tfar.tohoop.core.data

import com.github.luben.zstd.Zstd
import com.github.luben.zstd.ZstdInputStream
import io.github.tfar.tohoop.core.sync.Compressor
import java.io.ByteArrayInputStream

/** zstd for segment files (ADR-0002). Same code as the desktop version; the artifacts differ. */
internal class ZstdCompressor : Compressor {
    override fun compress(data: ByteArray): ByteArray = Zstd.compress(data, LEVEL)

    override fun decompress(
        data: ByteArray,
        maxSize: Int,
    ): ByteArray? =
        runCatching {
            ZstdInputStream(ByteArrayInputStream(data)).use { it.readNBytes(maxSize + 1) }
        }.getOrNull()?.takeIf { it.size <= maxSize }

    private companion object {
        const val LEVEL = 3
    }
}
