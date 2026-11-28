package io.github.tfar.tohoop.core.sync

/**
 * Compresses segment files (ADR-0002: `.jsonl.zst`). The app uses zstd. Tests may use
 * [Compressor.None].
 */
public interface Compressor {
    public fun compress(data: ByteArray): ByteArray

    /**
     * Decompresses [data]. Returns null if the data is damaged or would grow larger than
     * [maxSize] bytes. Remote data is untrusted, so the limit stops decompression bombs.
     */
    public fun decompress(
        data: ByteArray,
        maxSize: Int,
    ): ByteArray?

    /** Stores data as it is. */
    public object None : Compressor {
        override fun compress(data: ByteArray): ByteArray = data.copyOf()

        override fun decompress(
            data: ByteArray,
            maxSize: Int,
        ): ByteArray? = data.takeIf { it.size <= maxSize }?.copyOf()
    }
}
