package jp.linkserver.nittcsc.logic

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Base64
import java.util.BitSet
import java.util.UUID

/** Screen QR/F6 transfers use a fixed chunk size; offsets are derived locally. */
internal object LargeQrFrames {
    const val PREFIX = "SKTTP/QRF:6:"
    const val CHUNK = 480
    const val MAX_BYTES = 16L * 1024 * 1024
    const val MAX_BLOBS = 256
    private val HEX_ID = Regex("[0-9a-f]{32}")
    private val HEX_HASH = Regex("[0-9a-f]{64}")

    fun count(size: Long): Int {
        require(size in 1..MAX_BYTES)
        return ((size + CHUNK - 1) / CHUNK).toInt()
    }

    fun fastLoopSeconds(size: Long): Long = ((count(size) * QrDisplaySpeed.FAST.frameIntervalMs + 500) / 1000).coerceAtLeast(1)

    data class Header(val id: String, val hash: String, val size: Long, val total: Int)
    data class Part(val header: Header, val index: Int, val bytes: ByteArray)

    fun parse(frame: String): Part {
        require(frame.length <= 850 && frame.startsWith(PREFIX))
        val fields = frame.removePrefix(PREFIX).split(':', limit = 6)
        require(fields.size == 6 && HEX_ID.matches(fields[0]) && HEX_HASH.matches(fields[1]))
        val size = fields[2].toLong()
        val total = count(size)
        require(fields[3].toInt() == total)
        val index = fields[4].toInt()
        require(index in 0 until total)
        val bytes = Base64.getDecoder().decode(fields[5])
        require(bytes.size.toLong() == minOf(CHUNK.toLong(), size - index.toLong() * CHUNK))
        return Part(Header(fields[0], fields[1], size, total), index, bytes)
    }

    fun sha256(file: File, checkActive: () -> Unit = {}): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                checkActive()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    class Sender(val file: File, checkActive: () -> Unit = {}) : Closeable {
        val total = count(file.length())
        val size = file.length()
        private val id = UUID.randomUUID().toString().replace("-", "")
        private val hash = sha256(file, checkActive)

        fun frame(index: Int): String {
            require(index in 0 until total)
            val start = index.toLong() * CHUNK
            val bytes = ByteArray(minOf(CHUNK.toLong(), size - start).toInt())
            RandomAccessFile(file, "r").use { input -> input.seek(start); input.readFully(bytes) }
            return "$PREFIX$id:$hash:$size:$total:$index:${Base64.getEncoder().encodeToString(bytes)}"
        }
        override fun close() { file.delete() }
    }

    class Receiver(private val directory: File) : Closeable {
        var header: Header? = null
            private set
        private val seen = BitSet()
        private var file: File? = null
        private var output: RandomAccessFile? = null
        var received = 0
            private set
        var lastIndex = -1
            private set
        var firstMissing: Int = 0
            private set
        private var closed = false

        @Synchronized
        fun add(part: Part, checkActive: () -> Unit = {}): File? {
            check(!closed)
            if (header != null && part.header != header) throw QrShareException(QrShareFailure.DIFFERENT_TRANSFER)
            if (header == null) {
                check(directory.isDirectory || directory.mkdirs())
                require(directory.usableSpace >= part.header.size + 16L * 1024 * 1024)
                file = File.createTempFile("receive-", ".part", directory)
                output = RandomAccessFile(file, "rw").also { it.setLength(part.header.size) }
                header = part.header
            }
            val disk = checkNotNull(output)
            disk.seek(part.index.toLong() * CHUNK)
            lastIndex = part.index
            if (seen[part.index]) {
                val original = ByteArray(part.bytes.size)
                disk.readFully(original)
                if (!original.contentEquals(part.bytes)) throw QrShareException(QrShareFailure.DAMAGED)
                return null
            }
            disk.write(part.bytes)
            seen.set(part.index)
            if (part.index == firstMissing) firstMissing = seen.nextClearBit(firstMissing + 1)
            received++
            if (received != part.header.total) return null
            disk.close()
            output = null
            val complete = checkNotNull(file)
            if (sha256(complete, checkActive) != part.header.hash) throw QrShareException(QrShareFailure.DAMAGED)
            return complete
        }

        @Synchronized
        override fun close() {
            closed = true
            output?.close()
            file?.delete()
        }
    }
}
