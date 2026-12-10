package jp.linkserver.nittcsc.data

import jp.linkserver.nittcsc.logic.LargeQrFrames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest

internal fun QrSharePayload.withoutAttachments(): QrSharePayload {
    val items = tasks + plans
    return copy(tasks = tasks.map { it.copy(attachments = emptyList()) }, plans = plans.map { it.copy(attachments = emptyList()) },
        formatVersion = when {
            items.any { it.submissionUrl != null } -> 5
            items.any { it.extraLessonReference != null } -> 4
            else -> 3
        })
}

internal val QrSharePayload.attachmentRefs: List<TaskAttachment> get() = (tasks + plans).flatMap { it.attachments }

internal fun uniqueAttachmentRefs(refs: List<TaskAttachment>): List<TaskAttachment> {
    val unique = linkedMapOf<String, TaskAttachment>()
    for (ref in refs) {
        val existing = unique.putIfAbsent(ref.sha256, ref)
        require(existing == null || existing.size == ref.size)
    }
    return unique.values.toList()
}

internal class LimitedAttachmentInput(source: InputStream, var remaining: Long) : FilterInputStream(source) {
    override fun read(): Int {
        if (remaining == 0L) return -1
        return super.read().also { if (it >= 0) remaining-- }
    }
    override fun read(buffer: ByteArray, off: Int, len: Int): Int {
        if (remaining == 0L) return -1
        return super.read(buffer, off, minOf(remaining, len.toLong()).toInt()).also { if (it > 0) remaining -= it }
    }
}

internal suspend fun copyVerifiedAttachment(store: AttachmentStore, ref: TaskAttachment, output: java.io.OutputStream,
    progress: (Long) -> Unit = {}) {
    val digest = MessageDigest.getInstance("SHA-256")
    var count = 0L
    store.file(ref).inputStream().buffered().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            count += n
            require(count <= ref.size)
            digest.update(buffer, 0, n)
            output.write(buffer, 0, n)
            progress(count)
        }
    }
    require(count == ref.size && digest.digest().joinToString("") { "%02x".format(it) } == ref.sha256)
}

internal object LargeQrPackage {
    private const val MAGIC = 0x534b5106
    private const val MAX_METADATA = 512 * 1024

    class Layout(val metadata: ByteArray, val blobs: List<TaskAttachment>) {
        val size = 8L + metadata.size + blobs.sumOf { it.size }
        val supported get() = metadata.size <= MAX_METADATA && blobs.size in 1..LargeQrFrames.MAX_BLOBS &&
            size <= LargeQrFrames.MAX_BYTES
    }

    fun layout(data: QrSharePayload): Layout {
        val meta = QrShareJson.encode(data).toByteArray()
        val blobs = uniqueAttachmentRefs(data.attachmentRefs)
        require(data.formatVersion == 6 && blobs.isNotEmpty())
        return Layout(meta, blobs)
    }

    suspend fun pack(directory: File, store: AttachmentStore, layout: Layout): LargeQrFrames.Sender = withContext(Dispatchers.IO) {
        LargeQrFrames.count(layout.size)
        require(layout.supported)
        check(directory.isDirectory || directory.mkdirs())
        require(directory.usableSpace > layout.size + 16L * 1024 * 1024)
        val file = File.createTempFile("send-", ".qrf", directory)
        val lease = java.util.UUID.randomUUID().toString()
        try {
            store.pin(lease, layout.blobs)
            DataOutputStream(file.outputStream().buffered()).use { output ->
                output.writeInt(MAGIC)
                output.writeInt(layout.metadata.size)
                output.write(layout.metadata)
                layout.blobs.forEach { ref -> copyVerifiedAttachment(store, ref, output) }
            }
            val ctx = currentCoroutineContext()
            LargeQrFrames.Sender(file) { ctx.ensureActive() }
        } catch (e: Throwable) {
            file.delete()
            throw e
        } finally { withContext(kotlinx.coroutines.NonCancellable) { store.discard(lease) } }
    }

    suspend fun unpack(file: File, store: AttachmentStore, session: String): QrSharePayload = withContext(Dispatchers.IO) {
        LargeQrFrames.count(file.length())
        DataInputStream(file.inputStream().buffered()).use { input ->
            require(input.readInt() == MAGIC)
            val size = input.readInt()
            require(size in 1..MAX_METADATA && size + 8L <= file.length())
            val meta = ByteArray(size).also(input::readFully)
            val data = QrShareJson.decode(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(meta)).toString(), packed = true)
            val blobs = uniqueAttachmentRefs(data.attachmentRefs)
            require(blobs.size in 1..LargeQrFrames.MAX_BLOBS && 8L + size + blobs.sumOf { it.size } == file.length())
            for (ref in blobs) {
                val segment = LimitedAttachmentInput(input, ref.size)
                store.ingest(segment, session, ref.name, ref.mime, ref.size, ref.sha256)
                require(segment.remaining == 0L)
            }
            require(input.read() == -1)
            data
        }
    }
}
