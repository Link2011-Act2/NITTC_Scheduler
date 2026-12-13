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
import java.util.zip.*

class SchedulerBackupAttachmentTest {
    @Test fun backupRestoresBothOwnersAndRejectsDamagedArchivesBeforeReplacement(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val root = File(app.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        fun context(name: String) = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = File(root, name).apply { mkdirs() }
        }
        val sourceDb = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val targetDb = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val source = SchedulerRepository(sourceDb, UiDesignPreferences(app), context("source"))
        val target = SchedulerRepository(targetDb, UiDesignPreferences(app), context("target"))
        val date = LocalDate.of(2026, 12, 10)
        val session = UUID.randomUUID().toString()
        val store = requireNotNull(source.attachmentStore)
        try {
            sourceDb.schedulerDao().upsertSettings(SettingsEntity(termStart = date, termEnd = date.plusMonths(3), initialSetupCompleted = true))
            val bytes = ByteArray(70000).also { java.util.Random(112).nextBytes(it) }
            val ref = store.ingest(bytes.inputStream(), session, "課題.txt", "text/plain", bytes.size.toLong())
            val row = TaskEntity(subject = "", title = "課題", dueDate = date, createdDate = date,
                submissionUrl = "https://example.org/?a=%2B#b", attachments = listOf(ref))
            val original = source.upsertTask(row)
            source.upsertPlan(PlanEntity(subject = "", title = "予定", dueDate = date, createdDate = date,
                attachments = listOf(ref.copy(name = "別名.txt"))))
            val before = target.upsertTask(row.copy(title = "維持", attachments = emptyList()))
            val plain = target.backup().export(File(root, "out1"))
            assertEquals("json", plain.extension)
            assertEquals(target.exportAllData(), plain.readText())
            plain.inputStream().use { target.backup().restore(it, File(root, "in"), false) }
            val archive = source.backup().export(File(root, "out2"))
            assertEquals("zip", archive.extension)
            for (fault in listOf("hash", "missing", "extra", "path", "truncated")) {
                val bad = File(root, "bad.zip")
                ZipFile(archive).use { sourceZip ->
                    assertEquals(3, sourceZip.size())
                    ZipOutputStream(bad.outputStream()).use { out ->
                        sourceZip.entries().asSequence().forEach { entry ->
                            if (fault == "missing" && entry.name.startsWith("attachments/")) return@forEach
                            out.putNextEntry(ZipEntry(entry.name))
                            if (fault == "hash" && entry.name.startsWith("attachments/")) out.write(bytes.reversedArray())
                            else sourceZip.getInputStream(entry).use { it.copyTo(out) }
                            out.closeEntry()
                        }
                        if (fault == "extra" || fault == "path") {
                            out.putNextEntry(ZipEntry(if (fault == "extra") "extra" else "../outside"))
                            out.closeEntry()
                        }
                    }
                }
                if (fault == "truncated") java.io.RandomAccessFile(bad, "rw").use { it.setLength(bad.length() - 8) }
                assertTrue(fault, runCatching { bad.inputStream().use { target.backup().restore(it, File(root,"in"), false) } }.isFailure)
                assertEquals(before.title, targetDb.schedulerDao().getTasksOnce().single().title)
            }
            archive.inputStream().use { target.backup().restore(it, File(root,"in"), true) }
            assertTrue(targetDb.schedulerDao().getSettings()!!.initialSetupCompleted)
            val task = targetDb.schedulerDao().getTasksOnce().single()
            assertNotEquals(original.id, task.id)
            assertEquals(row.submissionUrl, task.submissionUrl)
            assertEquals(listOf(ref), task.attachments)
            assertEquals("別名.txt", targetDb.schedulerDao().getPlansOnce().single().attachments.single().name)
            assertArrayEquals(bytes, requireNotNull(target.attachmentStore).file(ref).readBytes())
        } finally {
            store.discard(session)
            sourceDb.close()
            targetDb.close()
            root.deleteRecursively()
        }
    }
}
