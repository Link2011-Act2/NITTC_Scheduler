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
