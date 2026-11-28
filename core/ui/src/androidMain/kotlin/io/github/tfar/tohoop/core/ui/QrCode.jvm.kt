package io.github.tfar.tohoop.core.ui

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

public actual fun encodeQr(text: String): QrMatrix {
    // Margin 0: the composable draws its own quiet zone.
    val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H, EncodeHintType.MARGIN to 0)
    val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
    val size = bits.width
    return QrMatrix(size, BooleanArray(size * size) { bits.get(it % size, it / size) })
}
