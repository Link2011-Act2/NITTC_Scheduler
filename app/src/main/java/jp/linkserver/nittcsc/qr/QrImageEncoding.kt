package jp.linkserver.nittcsc.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.OutputStream

/** Androidに依存しない描画・GIFエンコード部分。画素を整数倍で拡大し余白を保つ。 */
internal object QrImageEncoding {
    const val GIF_FRAME_INTERVAL_MS = 400L

    /** size=0は余白を含むマス数のまま返す。画面用画像を小さく保持できる。 */
    fun matrix(frame: String, size: Int = 0): BitMatrix =
        QRCodeWriter().encode(frame, BarcodeFormat.QR_CODE, size, size, mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 4
        ))

    fun pixels(frame: String, size: Int, target: IntArray = IntArray(size * size)): IntArray {
        require(target.size == size * size)
        val matrix = matrix(frame, size)
        var index = 0
        for (y in 0 until size) for (x in 0 until size) {
            target[index++] = if (matrix[x, y]) 0xff000000.toInt() else 0xffffffff.toInt()
        }
        return target
    }

    fun animation(output: OutputStream, width: Int, height: Int) = Animation(output, width, height)

    class Animation(output: OutputStream, private val width: Int, private val height: Int) {
        private val encoder = QrMonochromeGif(output, width, height, GIF_FRAME_INTERVAL_MS)
        fun add(pixels: IntArray) {
            require(pixels.size == width * height)
            encoder.add(pixels)
        }
        fun finish() { encoder.finish() }
    }
}
