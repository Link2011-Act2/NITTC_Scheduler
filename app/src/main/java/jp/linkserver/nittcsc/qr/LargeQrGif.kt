package jp.linkserver.nittcsc.qr

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.zxing.RGBLuminanceSource
import jp.linkserver.nittcsc.logic.LargeQrFrames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.*
import java.util.UUID

internal fun qrWorkDirectory(context: Context): File =
    File(context.cacheDir, "qr-large").apply { check(isDirectory || mkdirs()) }

/** A private GIF comment identifies full, independent black/white frames. Legacy GIFs use their existing decoder. */
internal object LargeQrGif {
    private const val SIDE = 256
    private const val MAX_MEDIA = 512L * 1024 * 1024
    private const val MAX_FRAME = 96 * 1024
    val marker = byteArrayOf(0x21, 0xfe.toByte(), 4, 81, 82, 70, 54, 0)
    private val header = "GIF89a".toByteArray(Charsets.US_ASCII) +
        byteArrayOf(0, 1, 0, 1, 0x80.toByte(), 1, 0, 0, 0, 0, -1, -1, -1)
    private val loop = byteArrayOf(0x21, -1, 11) + "NETSCAPE2.0".toByteArray(Charsets.US_ASCII) + byteArrayOf(3, 1, 0, 0, 0)
    private val frameHeader = byteArrayOf(0x21, 0xf9.toByte(), 4, 4, 40, 0, 0, 0, 0x2c, 0, 0, 0, 0, 0, 1, 0, 1, 0, 2)

    fun recognizes(stream: BufferedInputStream): Boolean {
        stream.mark(64)
        return try {
            val expected = header + marker
            val prefix = ByteArray(expected.size)
            DataInputStream(stream).readFully(prefix)
            prefix.contentEquals(expected)
        } catch (_: EOFException) { false } finally { stream.reset() }
    }

    suspend fun write(context: Context, sender: LargeQrFrames.Sender, progress: suspend (Int) -> Unit): Uri = withContext(Dispatchers.IO) {
        val dir = qrWorkDirectory(context)
        val file = File(dir, "share-${UUID.randomUUID()}.gif")
        try {
            file.outputStream().use { raw ->
                raw.buffered().use { output ->
                    val encoder = QrMonochromeGif(output, SIDE, SIDE, QrImageEncoding.GIF_FRAME_INTERVAL_MS, marker)
                    val pixels = IntArray(SIDE * SIDE)
                    for (index in 0 until sender.total) {
                        currentCoroutineContext().ensureActive()
                        require(raw.channel.position() + MAX_FRAME <= MAX_MEDIA)
                        if (index % 16 == 0) require(dir.usableSpace > 16L * 1024 * 1024)
                        encoder.add(QrImageEncoding.pixels(sender.frame(index), SIDE, pixels))
                        progress(index + 1)
                    }
                    encoder.finish()
                }
            }
            FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        } catch (e: Throwable) { file.delete(); throw e }
    }

    suspend fun read(stream: BufferedInputStream, onFrame: suspend (String) -> Boolean) {
        val input = DataInputStream(stream)
        val prefix = header + marker + loop
        require(ByteArray(prefix.size).also(input::readFully).contentEquals(prefix))
        var consumed = prefix.size.toLong()
        val pixels = IntArray(SIDE * SIDE)
        var count = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val first = input.readUnsignedByte()
            if (first == 0x3b) { require(count > 0); return }
            require(++count <= LargeQrFrames.count(LargeQrFrames.MAX_BYTES))
            require(first == 0x21 && ByteArray(frameHeader.size - 1).also(input::readFully)
                .contentEquals(frameHeader.copyOfRange(1, frameHeader.size)))
            val single = ByteArrayOutputStream()
            single.write(header)
            single.write(frameHeader)
            while (true) {
                val n = input.readUnsignedByte()
                require(single.size() + n < MAX_FRAME)
                single.write(n)
                if (n == 0) break
                single.write(ByteArray(n).also(input::readFully))
            }
            single.write(0x3b)
            consumed += single.size() - header.size - 1
            require(consumed <= MAX_MEDIA)
            val gif = single.toByteArray()
            val bitmap = checkNotNull(BitmapFactory.decodeByteArray(gif, 0, gif.size))
            try { bitmap.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE) } finally { bitmap.recycle() }
            val frame = QrImageDecoding.read(RGBLuminanceSource(SIDE, SIDE, pixels), pure = true).single()
            require(frame.startsWith(LargeQrFrames.PREFIX))
            if (onFrame(frame)) return
        }
    }
}
