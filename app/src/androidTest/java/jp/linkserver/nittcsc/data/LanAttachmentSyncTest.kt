package jp.linkserver.nittcsc.data

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import jp.linkserver.nittcsc.sync.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.UUID

class LanAttachmentSyncTest {
    @Test fun tlsLoopbackNegotiatesBothDirectionsAndRepairsBrokenBlob(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val root = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        fun context(name: String) = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = File(root, name).apply { mkdirs() }
            override fun getSystemService(name: String): Any? = if (name == Context.NSD_SERVICE) null else super.getSystemService(name)
        }
        val leftDb = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val rightDb = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val lctx = context("left")
        val rctx = context("right")
        val left = SchedulerRepository(leftDb, UiDesignPreferences(app), lctx)
        val right = SchedulerRepository(rightDb, UiDesignPreferences(app), rctx)
        val client = LocalSyncManager(lctx, left, leftDb)
        val server = LocalSyncManager(rctx, right, rightDb)
        val date = LocalDate.of(2026, 12, 11)
        val session = UUID.randomUUID().toString()
        val pass = UUID.randomUUID().toString()
        try {
            for (db in listOf(leftDb, rightDb)) db.schedulerDao().upsertSettings(
                SettingsEntity(termStart = date, termEnd = date.plusDays(1), enableTlsSync = true))
            server.updateProfile("test", "receiver", pass, false)
            val peer = DiscoveredSyncDevice(server.getProfile().deviceId, "test", "receiver", "127.0.0.1",
                server.getListeningPort(), false)
            val bytes = ByteArray(1024 * 1024 + 11).also { java.util.Random(88).nextBytes(it) }
            val store = requireNotNull(left.attachmentStore)
            val remoteStore = requireNotNull(right.attachmentStore)
            val ref = store.ingest(bytes.inputStream(), session, "資料", "application/octet-stream", bytes.size.toLong())
            val small = remoteStore.ingest(byteArrayOf(1,2,3).inputStream(), session, "資料", "application/octet-stream", 3)
            val url = "https://example.org/tasks?t=%2B#x"
            left.upsertTask(TaskEntity(subject = "", title = "課題", dueDate = date, createdDate = date,
                submissionUrl = url, attachments = listOf(ref, ref.copy(name = "別名"))))
            right.upsertTask(TaskEntity(subject = "", title = "以前の課題", dueDate = date, createdDate = date))
            right.upsertPlan(PlanEntity(subject = "", title = "予定", dueDate = date, createdDate = date, attachments = listOf(small)))
            val choices = mapOf("tasks" to SyncChoice.LOCAL, "plans" to SyncChoice.REMOTE)
            suspend fun sync(): SyncResult {
                val prepared = client.preparePasswordSync(peer, pass)
                assertTrue(prepared.message, prepared.ok)
                return client.applyPreparedSync(requireNotNull(prepared.session), choices)
            }
            val synced = sync()
            assertTrue(synced.message, synced.ok)
            assertEquals(url, rightDb.schedulerDao().getTasksOnce().single().submissionUrl)
            assertEquals(listOf(ref, ref.copy(name = "別名")), rightDb.schedulerDao().getTasksOnce().single().attachments)
            assertArrayEquals(bytes, remoteStore.file(ref).readBytes())
            assertEquals(listOf(small), leftDb.schedulerDao().getPlansOnce().single().attachments)
            assertArrayEquals(byteArrayOf(1,2,3), store.file(small).readBytes())
            remoteStore.file(ref).writeBytes(ByteArray(bytes.size))
            val repaired = sync()
            assertTrue(repaired.message, repaired.ok)
            assertArrayEquals(bytes, remoteStore.file(ref).readBytes())
            // The receiver changed after the user saw the conflict. A stale selection must not overwrite it.
            val stale = requireNotNull(client.preparePasswordSync(peer, pass).session)
            val remoteTask = rightDb.schedulerDao().getTasksOnce().single()
            right.upsertTask(remoteTask.copy(title = "競合を維持"))
            assertFalse(client.applyPreparedSync(stale, choices).ok)
            assertEquals("競合を維持", rightDb.schedulerDao().getTasksOnce().single().title)
            right.upsertTask(remoteTask)
            // The sender has no valid copy. A failed exchange cannot publish its changed title.
            val task = leftDb.schedulerDao().getTasksOnce().single()
            left.upsertTask(task.copy(title = "送信を中断"))
            store.file(ref).writeBytes(ByteArray(bytes.size))
            remoteStore.file(ref).writeBytes(ByteArray(bytes.size))
            assertFalse(sync().ok)
            assertEquals("課題", rightDb.schedulerDao().getTasksOnce().single().title)
        } finally {
            client.shutdown()
            server.shutdown()
            left.attachmentStore?.discard(session)
            right.attachmentStore?.discard(session)
            leftDb.close(); rightDb.close()
            root.deleteRecursively()
        }
    }
}
