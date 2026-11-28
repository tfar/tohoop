package io.github.tfar.tohoop.core.ui

/** A QR code as a grid of dark and light modules. */
public class QrMatrix(
    public val size: Int,
    private val dark: BooleanArray,
) {
    public fun isDark(
        x: Int,
        y: Int,
    ): Boolean = dark[y * size + x]
}

/** Encodes [text] with error correction level H, so a center logo still scans (ADR-0004). */
public expect fun encodeQr(text: String): QrMatrix
