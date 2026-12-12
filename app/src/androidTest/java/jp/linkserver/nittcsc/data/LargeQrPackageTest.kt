package jp.linkserver.nittcsc.data

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import jp.linkserver.nittcsc.logic.LargeQrFrames
import jp.linkserver.nittcsc.qr.LargeQrGif
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID
import java.time.LocalDate
import kotlin.random.Random

class LargeQrPackageTest {
    @Test fun attachmentPackageRestoresBothOwnersFromShuffledFrames(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        fun store(label: String) = AttachmentStore(object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = File(dir, label)
        })
        val senderStore = store("sender")
        val receiverStore = store("receiver")
        val session = UUID.randomUUID().toString()
        try {
            val bytes = Random(29).nextBytes(1024 * 1024)
            val ref = senderStore.ingest(bytes.inputStream(), session, "課題.bin", "application/octet-stream", bytes.size.toLong())
            val date = LocalDate.of(2026, 12, 11)
            val item = QrSharedItem("数学", null, "レポート", null, date, 8, 40, false, null, date, 0, true,
                submissionUrl = "https://example.edu/work", attachments = listOf(ref))
            val payload = QrSharePayload(2026, setOf(QrShareSection.TASKS, QrShareSection.PLANS), 10, 1,
                tasks = listOf(item), plans = listOf(item.copy(attachments = listOf(ref.copy(name = "予定.bin")))), formatVersion = 6)
            val layout = LargeQrPackage.layout(payload)
            assertEquals(1, layout.blobs.size)
            LargeQrPackage.pack(dir, senderStore, layout).use { sender ->
                LargeQrFrames.Receiver(dir).use { receiver ->
                    var complete: File? = null
                    for (i in (0 until sender.total).shuffled(Random(31))) {
                        val part = LargeQrFrames.parse(sender.frame(i))
                        complete = receiver.add(part)
                        if (complete == null && i % 7 == 0) receiver.add(part)
                    }
                    val read = LargeQrPackage.unpack(complete!!, receiverStore, session)
                    assertEquals(payload, read)
                    assertEquals(ref.sha256, LargeQrFrames.sha256(receiverStore.file(ref)))
                    android.util.Log.i("LargeQrTest", "bytes=${sender.size} frames=${sender.total}")
                }
            }
        } finally {
            senderStore.discard(session)
            receiverStore.discard(session)
            dir.deleteRecursively()
        }
    }

    @Test fun labelledImageSharingIncludesOnlyTheSelectedAttachmentAndPreservesTheSource() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val store = AttachmentStore(app)
        val session = UUID.randomUUID().toString()
        val directory = File(app.cacheDir, session).apply { mkdirs() }
        try {
            val bytes = Random(34).nextBytes(1500)
            val ref = store.ingest(bytes.inputStream(), session, "test.bin", "application/octet-stream", bytes.size.toLong())
            val date = LocalDate.of(2026, 12, 11)
            val task = QrSharedItem("数学", null, "課題", null, date, 8, 40, false, null, date, 0, false,
                submissionUrl = "https://example.edu/work#form", attachments = listOf(ref))
            val data = QrSharePayload(2026, setOf(QrShareSection.TASKS), 10, 1, tasks = listOf(task), formatVersion = 6)
            val small = data.withoutAttachments()
            assertEquals(task.submissionUrl, small.tasks.single().submissionUrl)
            assertTrue(small.tasks.single().attachments.isEmpty())
            val label = "1年3組"
            val expected = data.copy(classLabel = label)
            var last = 0 to 0
            val shared = jp.linkserver.nittcsc.qr.QrShareMedia.createImage(app, data, label) { current, total -> last = current to total }
            try {
                assertEquals("image/gif", shared.mimeType)
                val count = LargeQrFrames.count(LargeQrPackage.layout(expected).size)
                assertEquals(count to count, last)
                LargeQrFrames.Receiver(directory).use { receiver ->
                    var complete: File? = null
                    app.contentResolver.openInputStream(shared.uri)!!.buffered().use { input ->
                        assertTrue(LargeQrGif.recognizes(input))
                        LargeQrGif.read(input) {
                            complete = receiver.add(LargeQrFrames.parse(it))
                            complete != null
                        }
                    }
                    assertEquals(expected, LargeQrPackage.unpack(requireNotNull(complete), store, session))
                }
                assertArrayEquals(bytes, store.file(ref).readBytes())
                assertEquals(listOf(ref), data.tasks.single().attachments)
            } finally { app.contentResolver.delete(shared.uri, null, null) }
        } finally { store.discard(session); directory.deleteRecursively() }
    }

    @Test fun scannerFeedbackFollowsVerifiedNewFrames() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = kotlin.io.path.createTempDirectory(context.cacheDir.toPath()).toFile()
        val payload = QrSharePayload(2026, emptySet(), 10, 1)
        try {
            val source = File(directory, "source").apply { writeBytes(Random(41).nextBytes(961)) }
            LargeQrFrames.Sender(source).use { sender ->
                val parts = (0 until sender.total).map { LargeQrFrames.parse(sender.frame(it)) }
                var pulses = 0
                var rejectPackage = false
                suspend fun accept(receiver: LargeQrFrames.Receiver, part: LargeQrFrames.Part) =
                    jp.linkserver.nittcsc.ui.receiveLargeQrFrame(receiver, part,
                        unpack = { assertEquals(sender.total, receiver.received); check(!rejectPackage); payload },
                        onStored = {},
                        onNewFrame = { assertEquals(android.os.Looper.getMainLooper(), android.os.Looper.myLooper()); pulses++ })
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    LargeQrFrames.Receiver(directory).use { r ->
                        assertNull(accept(r, parts[2]))
                        assertEquals(1, pulses)
                        assertNull(accept(r, parts[2]))
                        assertTrue(runCatching { accept(r, parts[2].copy(bytes = byteArrayOf(parts[2].bytes[0].inc()))) }.isFailure)
                        assertTrue(runCatching { accept(r, parts[0].copy(header = parts[0].header.copy(id = "0".repeat(32)))) }.isFailure)
                        assertEquals(1, pulses)
                        assertNull(accept(r, parts[0]))
                        assertEquals(payload, accept(r, parts[1]))
                        assertEquals(3, pulses)
                    }
                    for (badPackage in listOf(false, true)) {
                        rejectPackage = badPackage
                        LargeQrFrames.Receiver(directory).use { r ->
                            accept(r, parts[0]); accept(r, parts[1])
                            val before = pulses
                            val last = if (badPackage) parts[2] else parts[2].copy(bytes = byteArrayOf(parts[2].bytes[0].inc()))
                            assertTrue(runCatching { accept(r, last) }.isFailure)
                            assertEquals(before, pulses)
                        }
                    }
                }
            }
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally { directory.deleteRecursively() }
    }

    @Test fun readsMarkedGifOverLegacyFrameLimit() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        try {
            val bytes = Random(30).nextBytes(65537)
            val file = File(dir, "source").apply { writeBytes(bytes) }
            LargeQrFrames.Sender(file).use { sender ->
                val uri = LargeQrGif.write(app, sender) {}
                try {
                    app.contentResolver.openInputStream(uri)!!.buffered().use { input ->
                        assertTrue(LargeQrGif.recognizes(input))
                        LargeQrFrames.Receiver(dir).use { receiver ->
                            var complete: File? = null
                            LargeQrGif.read(input) {
                                complete = receiver.add(LargeQrFrames.parse(it))
                                complete != null
                            }
                            assertEquals(137, receiver.received)
                            assertArrayEquals(bytes, complete!!.readBytes())
                        }
                    }
                } finally { app.contentResolver.delete(uri, null, null) }
            }
        } finally { dir.deleteRecursively() }
    }
}
