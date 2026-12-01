package io.github.tfar.tohoop.core.data

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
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

    @Test
    fun readsFramesThatZstdJniWrote() {
        // Written by zstd-jni 1.6.0-1 at level 3, the compressor before ADR-0033. Servers hold
        // segments like this one, so the new compressor must read them.
        val frame =
            Base64.decode(
                "KLUv/WCWCe0FABLGFR+gKR3/s0nVnFHFetL2nRJaXfVb3N92t50SCsbk6tTw////v23btt22bduBYKlA" +
                    "urtAGJFUAG3SUBoGgYwMDx2tQcaFgocFxLQDQqeWn9Tq3ZHRkEDwESogcJOS0gNKAegByiAqgB5EGaAC" +
                    "0QOUQVQAPYgyQAWiByiDqAB6EGWACowerAploCpUIFXoAapQBqdCBUyFHpQKZUAqVGBUKISo6F1iJ8ml" +
                    "e4ldkpfuEntJHqRrI/JHXIFiAg==",
            )
        val text = checkNotNull(zstd.decompress(frame, 1024 * 1024)).decodeToString()
        val lines = text.lines().filter { it.isNotEmpty() }
        assertEquals(40, lines.size)
        assertEquals("""{"hlc":"0001764327600000-0000-dev-a","op":"set","v":"Grüße ✓"}""", lines.first())
    }

    @Test
    fun outputOfExactlyMaxSizeIsAccepted() {
        val data = ByteArray(1000) { (it % 7).toByte() }
        assertContentEquals(data, zstd.decompress(zstd.compress(data), 1000))
        assertNull(zstd.decompress(zstd.compress(data), 999))
    }

    @Test
    fun truncatedFrameIsRefused() {
        val compressed = zstd.compress(ByteArray(10_000) { (it % 251).toByte() })
        assertNull(zstd.decompress(compressed.copyOf(compressed.size - 4), 1024 * 1024))
    }

    @Test
    fun concatenatedFramesAreReadAsOne() {
        val joined = zstd.compress("first\n".encodeToByteArray()) + zstd.compress("second\n".encodeToByteArray())
        assertEquals("first\nsecond\n", zstd.decompress(joined, 1024)?.decodeToString())
    }

    @Test
    fun largeRandomInputRoundTrips() {
        // Random bytes do not compress, so the output buffers must grow past their first size.
        val data = kotlin.random.Random(42).nextBytes(3 * 1024 * 1024)
        assertContentEquals(data, zstd.decompress(zstd.compress(data), data.size))
    }

    @Test
    fun emptyInputRoundTrips() {
        assertContentEquals(ByteArray(0), zstd.decompress(zstd.compress(ByteArray(0)), 0))
    }
}
