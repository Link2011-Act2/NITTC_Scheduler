package jp.linkserver.nittcsc.data

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.nearby.connection.*
import com.google.android.gms.tasks.Tasks
import jp.linkserver.nittcsc.sync.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.time.LocalDate
import java.util.UUID

/** Real Nearby Payload objects with a local delivery callback in place of the radio. */
class NearbyAttachmentWireTest {
    private class Link(val cache: File) {
        lateinit var source: NearbyAttachmentWire
        lateinit var destination: NearbyAttachmentWire
        var files = 0
        var controls = 0
        var corrupt = false
        private var pending: JSONObject? = null

        fun success(id: Long) = PayloadTransferUpdate.Builder().setPayloadId(id)
            .setStatus(PayloadTransferUpdate.Status.SUCCESS).setTotalBytes(1).setBytesTransferred(1).build()

        private fun deliverBytes(json: JSONObject) {
            val payload = Payload.fromBytes(json.toString().toByteArray())
            destination.received(payload)
            destination.update(success(payload.id))
        }

        val client: ConnectionsClient = Proxy.newProxyInstance(ConnectionsClient::class.java.classLoader,
            arrayOf(ConnectionsClient::class.java)) { _, method, args ->
            if (method.name == "sendPayload") {
                val payload = args!![1] as Payload
                if (payload.type == Payload.Type.BYTES) {
                    val bytes = checkNotNull(payload.asBytes())
                    check(bytes.size <= ConnectionsClient.MAX_BYTES_DATA_SIZE)
                    val json = JSONObject(bytes.toString(Charsets.UTF_8))
                    if (json.has("packet")) pending = json else deliverBytes(json)
                } else {
                    val header = checkNotNull(pending)
                    pending = null
                    check(header.getLong("id") == payload.id)
                    val copy = File.createTempFile("nearby-", ".bin", cache)
                    checkNotNull(payload.asFile()?.asJavaFile()).copyTo(copy, overwrite = true)
                    if (header.getString("packet") == "blob") {
                        files++
                        if (corrupt) java.io.RandomAccessFile(copy, "rw").use { it.write(42) }
                    } else controls++
                    val received = Payload.fromFile(copy)
                    header.put("id", received.id)
                    if ((files + controls) % 2 == 0) {
                        deliverBytes(header)
                        destination.update(success(received.id))
                        destination.received(received)
                    } else {
                        destination.received(received)
                        destination.update(success(received.id))
                        deliverBytes(header)
                    }
                }
                source.update(success(payload.id))
            }
            Tasks.forResult<Void>(null)
        } as ConnectionsClient
    }

    @Test fun negotiatesOnlyMissingFilesAndAwaitsSuccessWithReorderedCallbacks(): Unit = runBlocking(Dispatchers.Main) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val root = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        fun context(side: String) = object : ContextWrapper(app) {
            override fun getFilesDir() = File(root, side).apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        val leftDb = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val rightDb = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val left = SchedulerRepository(leftDb, UiDesignPreferences(app), context("left"))
        val right = SchedulerRepository(rightDb, UiDesignPreferences(app), context("right"))
        val leftLink = Link(root)
        val rightLink = Link(root)
        val a = NearbyAttachmentWire(app, leftLink.client, "right")
        val b = NearbyAttachmentWire(app, rightLink.client, "left")
        leftLink.source = a; leftLink.destination = b
        rightLink.source = b; rightLink.destination = a
        val session = UUID.randomUUID().toString()
        try {
            val hello = JSONObject().putCurrentSyncProtocolVersion().put("type", "sync_handshake")
            a.sendControl(hello); b.sendControl(hello); a.readControl(); b.readControl()
            val text = "提出".repeat(17000)
            a.sendControl(JSONObject().put("type", "metadata").put("data", text))
            assertEquals(text, b.readControl().getString("data"))
            assertEquals(1, leftLink.controls)
            val bytes = ByteArray(100_003).also { java.util.Random(987).nextBytes(it) }
            val store = requireNotNull(left.attachmentStore)
            val ref = store.ingest(bytes.inputStream(), session, "資料.txt", "text/plain", bytes.size.toLong())
            val date = LocalDate.now()
            val url = "https://example.org/a?b=%2B#c"
            left.upsertTask(TaskEntity(title = "課題", subject = "", dueDate = date, createdDate = date,
                submissionUrl = url, attachments = listOf(ref)))
            leftDb.schedulerDao().resetRecordBasis("tasks", UNBASED)
            suspend fun exchange() = coroutineScope {
                val from = left.exportSyncPayload()
                val to = right.exportSyncPayload()
                val merged = SyncPayloadCoordinator().buildMergedPayload(from, to, "right", emptyMap())
                val server = async { exchangeAndVerify(right, to, merged, false, b, null) { _, _ -> } }
                try {
                    exchangeAndVerify(left, from, merged, true, a, null) { _, _ -> }
                    server.await()
                } finally { server.cancel() }
            }
            exchange()
            val leftBase = left.exportSyncPayload().recordState("tasks")
            val rightBase = right.exportSyncPayload().recordState("tasks")
            assertFalse(leftBase.has("pending") || rightBase.has("pending"))
            assertEquals(UUID.fromString(leftBase.getString("mode")).toString(), rightBase.getString("mode"))
            exchange()
            assertEquals(1, leftLink.files)
            assertEquals(0, rightLink.files)
            assertEquals(url, rightDb.schedulerDao().getTasksOnce().single().submissionUrl)
            assertArrayEquals(bytes, requireNotNull(right.attachmentStore).file(ref).readBytes())
            val other = store.ingest(byteArrayOf(1,2,3).inputStream(), session, ref.name, ref.mime, 3)
            val old = leftDb.schedulerDao().getTasksOnce().single()
            left.upsertTask(old.copy(title = "転送中", attachments = listOf(other)))
            leftLink.corrupt = true
            assertTrue(runCatching { exchange() }.isFailure)
            assertEquals("課題", rightDb.schedulerDao().getTasksOnce().single().title)
            assertEquals(listOf(ref), rightDb.schedulerDao().getTasksOnce().single().attachments)
        } finally {
            a.close(); b.close()
            left.attachmentStore?.discard(session)
            leftDb.close(); rightDb.close()
            root.deleteRecursively()
        }
    }
}
