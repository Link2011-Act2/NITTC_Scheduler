package jp.linkserver.nittcsc.data

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.UUID

class AttachmentStoreTest {
    @Test fun blobsSurviveDuplicatesUntilLastOwnerAndDraftAreRemoved() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = dir
        }
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val store = AttachmentStore(context)
        val session = UUID.randomUUID().toString()
        try {
            val data = ByteArray(32768) { it.toByte() }
            val ref = store.ingest(data.inputStream(), session, "提出.pdf", "application/pdf", data.size.toLong())
            val renamed = store.ingest(data.inputStream(), session, "別名", "text/plain", data.size.toLong())
            assertEquals(store.file(ref), store.file(renamed))
            val different = store.ingest(byteArrayOf(1).inputStream(), session, ref.name, ref.mime, 1)
            assertNotEquals(ref.sha256, different.sha256)
            store.collectGarbage(db)
            assertTrue(store.file(different).exists())
            val repo = SchedulerRepository(db, UiDesignPreferences(app), context)
            val date = LocalDate.now()
            val task = repo.upsertTask(TaskEntity(subject = "数学", title = "課題", dueDate = date, createdDate = date,
                attachments = listOf(ref, different)))
            val plan = repo.upsertPlan(PlanEntity(subject = "", title = "予定", dueDate = date, createdDate = date,
                attachments = listOf(renamed)))
            val copy = repo.upsertTask(task.copy(id = 0))
            val latest = repo.upsertTask(task.copy(title = "変更後", isCompleted = true, completedDate = date))
            repo.saveAttachments(task.id, false, emptyList())
            assertEquals(latest.copy(attachments = emptyList()),
                repo.getTaskById(task.id)?.copy(updatedAt = latest.updatedAt))
            repo.saveAttachments(plan.id, true, listOf(ref, renamed))
            assertEquals(plan.copy(attachments = listOf(ref, renamed)),
                repo.getPlanById(plan.id)?.copy(updatedAt = plan.updatedAt))
            store.discard(session)
            repo.deleteTask(task.id)
            assertTrue(runCatching { repo.saveAttachments(task.id, false, listOf(ref)) }.isFailure)
            assertNull(repo.getTaskById(task.id))
            store.collectGarbage(db)
            assertEquals(listOf(ref, different), repo.getTaskById(copy.id)?.attachments)
            assertArrayEquals(data, store.file(ref).readBytes())
            repo.deleteTask(copy.id)
            store.collectGarbage(db)
            assertFalse(store.file(different).exists())
            assertTrue(store.file(renamed).exists())
            repo.deletePlan(plan.id)
            store.collectGarbage(db)
            assertFalse(store.file(renamed).exists())
            try {
                store.ingest(data.inputStream(), session, "broken", "text/plain", 2)
                fail("Expected size rejection")
            } catch (_: IllegalArgumentException) { }
            assertFalse(dir.walkTopDown().any { it.extension == "part" })
        } finally {
            store.discard(session)
            db.close()
            dir.deleteRecursively()
        }
    }
}
