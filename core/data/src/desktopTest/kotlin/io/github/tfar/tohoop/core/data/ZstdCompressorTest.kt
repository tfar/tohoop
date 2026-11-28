package io.github.tfar.tohoop.core.data

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ZstdCompressorTest {
    private val zstd = ZstdCompressor()

    @Test
    fun roundTripAndSmallerOutput() {
        val data =
            buildString {
                repeat(1000) { append("""{"hlc":"0001764327600000-0000-dev-a","op":"set"}""").append('\n') }
            }.encodeToByteArray()
        val compressed = zstd.compress(data)
        assertTrue(compressed.size < data.size / 10)
        assertContentEquals(data, zstd.decompress(compressed, data.size))
    }

    @Test
    fun outputAboveLimitIsRefused() {
        // 64 MiB of zeros compress to a few KiB: a decompression bomb.
        val bomb = zstd.compress(ByteArray(64 * 1024 * 1024))
        assertNull(zstd.decompress(bomb, 8 * 1024 * 1024))
    }

    @Test
    fun damagedDataIsRefused() {
        assertNull(zstd.decompress(byteArrayOf(1, 2, 3, 4, 5), 1024))
    }
}
