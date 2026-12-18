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
            // 添付なしの通常経路でも、準備後の変更を両端末で保護する。
            val unregistered = requireNotNull(client.preparePasswordSync(peer, pass).session)
            assertFalse(client.applyPreparedSync(unregistered.copy(snapshotFingerprint = "0".repeat(64)), emptyMap()).ok)
            val registered = client.registerTrustedDevice(peer, pass)
            assertTrue(registered.message, registered.ok)
            val beforeRemoteChange = requireNotNull(client.prepareTrustedSync(peer.deviceId).session)
            rightDb.schedulerDao().upsertExamDaySchedule(ExamDayScheduleEntity(date))
            assertFalse(client.applyPreparedSync(beforeRemoteChange, emptyMap()).ok)
            assertNotNull(rightDb.schedulerDao().getExamDaySchedule(date))
            val beforeLocalChange = requireNotNull(client.preparePasswordSync(peer, pass).session)
            val lesson = LessonEntity(academicYear = 2026, timetableTerm = jp.linkserver.nittcsc.logic.TimetableTerm.SECOND,
                dayOfWeek = 1, slotIndex = 0, mode = LessonMode.WEEKLY, weeklySubject = "数学", weeklyTeacher = "",
                aSubject = "", aTeacher = "", bSubject = "", bTeacher = "")
            leftDb.schedulerDao().upsertLesson(lesson)
            assertFalse(client.applyPreparedSync(beforeLocalChange, emptyMap()).ok)
            assertTrue(rightDb.schedulerDao().getLessonsOnce().isEmpty())
            for (database in listOf(leftDb, rightDb)) database.schedulerDao().resetRecordBasis("tasks", UNBASED)
            val fresh = requireNotNull(client.prepareTrustedSync(peer.deviceId).session)
            assertFalse(client.applyPreparedSync(fresh.copy(snapshotFingerprint = "0".repeat(64)), emptyMap()).ok)
            assertTrue(client.applyPreparedSync(fresh, mapOf("examTimetables" to SyncChoice.REMOTE)).ok)
            assertTrue(leftDb.schedulerDao().getSyncRegisteredDevice(peer.deviceId)!!.lastExamTimetablesSyncAt > 0)
            assertTrue(rightDb.schedulerDao().getSyncRegisteredDevice(client.getProfile().deviceId)!!.lastExamTimetablesSyncAt > 0)
            val leftBase = left.exportSyncPayload().recordState("tasks")
            val rightBase = right.exportSyncPayload().recordState("tasks")
            assertFalse(leftBase.has("pending") || rightBase.has("pending"))
            assertEquals(UUID.fromString(leftBase.getString("mode")).toString(), rightBase.getString("mode"))
            assertEquals("数学", rightDb.schedulerDao().getLessonsOnce().single().weeklySubject)
            assertNotNull(leftDb.schedulerDao().getExamDaySchedule(date))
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
            assertEquals(setOf("課題", "以前の課題"), rightDb.schedulerDao().getTasksOnce().map { it.title }.toSet())
            assertEquals(2, leftDb.schedulerDao().getTasksOnce().size)
            assertEquals(url, rightDb.schedulerDao().getTasksOnce().single { it.title != "以前の課題" }.submissionUrl)
            assertEquals(listOf(ref, ref.copy(name = "別名")), rightDb.schedulerDao().getTasksOnce().single { it.title != "以前の課題" }.attachments)
            assertArrayEquals(bytes, remoteStore.file(ref).readBytes())
            assertEquals(listOf(small), leftDb.schedulerDao().getPlansOnce().single().attachments)
            assertArrayEquals(byteArrayOf(1,2,3), store.file(small).readBytes())
            remoteStore.file(ref).writeBytes(ByteArray(bytes.size))
            val repaired = sync()
            assertTrue(repaired.message, repaired.ok)
            assertArrayEquals(bytes, remoteStore.file(ref).readBytes())
            // The receiver changed after the user saw the conflict. A stale selection must not overwrite it.
            val stale = requireNotNull(client.preparePasswordSync(peer, pass).session)
            val remoteTask = rightDb.schedulerDao().getTasksOnce().single { it.title != "以前の課題" }
            right.upsertTask(remoteTask.copy(title = "競合を維持"))
            assertFalse(client.applyPreparedSync(stale, choices).ok)
            assertEquals("競合を維持", rightDb.schedulerDao().getTasksOnce().single { it.title != "以前の課題" }.title)
            right.upsertTask(remoteTask)
            // The sender has no valid copy. A failed exchange cannot publish its changed title.
            val task = leftDb.schedulerDao().getTasksOnce().single { it.title != "以前の課題" }
            left.upsertTask(task.copy(title = "送信を中断"))
            store.file(ref).writeBytes(ByteArray(bytes.size))
            remoteStore.file(ref).writeBytes(ByteArray(bytes.size))
            assertFalse(sync().ok)
            assertEquals("課題", rightDb.schedulerDao().getTasksOnce().single { it.title != "以前の課題" }.title)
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
