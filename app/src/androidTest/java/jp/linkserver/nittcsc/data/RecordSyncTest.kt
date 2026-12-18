package jp.linkserver.nittcsc.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import jp.linkserver.nittcsc.sync.SyncChoice
import jp.linkserver.nittcsc.sync.recordSyncResult
import jp.linkserver.nittcsc.sync.SyncPayloadCoordinator
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

internal inline fun <T> AppDatabase.useDatabase(block: (AppDatabase) -> T): T =
    try { block(this) } finally { close() }

class RecordSyncTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val date = LocalDate.of(2026, 12, 18)
    private val engine = SyncPayloadCoordinator()
    private fun db() = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private fun repo(db: AppDatabase) = SchedulerRepository(db, UiDesignPreferences(context))
    private fun task(title: String) = TaskEntity(title = title, subject = "数学", createdDate = date, dueDate = date)
    private fun plan(title: String) = PlanEntity(title = title, subject = "", createdDate = date, dueDate = date)

    @Test fun independentOfflineChangesKeepIdsAndDoNotResurrect() = runBlocking {
        val databases = List(3) { db() }
        try {
            val (a,b,c) = databases.map { repo(it) }
            suspend fun sync(left: SchedulerRepository, right: SchedulerRepository, choice: SyncChoice? = null) {
                val x = left.exportSyncPayload()
                val y = right.exportSyncPayload()
                val conflicts = engine.detectConflicts(x,y,null,true)
                assertEquals(if (choice == null) 0 else 1, conflicts.size)
                val merged = engine.buildMergedPayload(x,y,"peer",conflicts.associate { it.datasetKey to choice!! })
                left.applySyncPayload(merged,x.ownerDigests())
                right.applySyncPayload(merged,y.ownerDigests())
            }
            val original = a.upsertTask(task("X").copy(calendarEventId = 71, reminderCalendarEventId = 72))
            val p = b.upsertPlan(plan("P"))
            b.upsertTask(task("Y"))
            a.upsertPlan(plan("Q"))
            sync(a,b)
            sync(b,c)
            assertEquals(original, a.getTaskById(original.id))
            assertEquals(p, b.getPlanById(p.id))
            val remote = databases[1].schedulerDao().getTasksOnce().single { it.title == "X" }
            assertNull(remote.calendarEventId)
            b.upsertTask(remote.copy(title = "X2"))
            sync(a,b)
            val edited = a.getTaskById(original.id)!!
            assertEquals("X2", edited.title)
            assertEquals(71L, edited.calendarEventId)
            assertEquals(72L, edited.reminderCalendarEventId)
            a.deleteTask(original.id)
            b.upsertTask(remote.copy(title = "競合"))
            sync(a,b,SyncChoice.LOCAL)
            sync(b,c)
            sync(c,a)
            for (database in databases) {
                assertEquals("Y",database.schedulerDao().getTasksOnce().single().title)
                assertEquals(2,database.schedulerDao().getPlansOnce().size)
            }
            val backup = a.exportAllData()
            c.importAllData(backup)
            assertEquals(a.exportSyncPayload().getJSONArray("tasks").toString(),
                c.exportSyncPayload().getJSONArray("tasks").toString())
        } finally { databases.forEach { it.close() } }
    }

    @Test fun staleSnapshotAndMalformedSecondDatasetRollBackEverything(): Unit = runBlocking {
        val db = db()
        try {
            val repo = repo(db)
            val task = repo.upsertTask(task("before"))
            repo.upsertPlan(plan("before"))
            val snapshot = repo.exportSyncPayload()
            val base = snapshot.ownerDigests()
            val row = snapshot.getJSONArray("tasks").getJSONObject(0)
            row.put("title","after")
            row.getJSONArray("revisions").put(java.util.UUID.randomUUID().toString())
            snapshot.getJSONArray("plans").getJSONObject(0).put("dueDate","bad")
            assertTrue(runCatching { repo.applySyncPayload(snapshot,base) }.isFailure)
            assertEquals(task,repo.getTaskById(task.id))
            assertTrue(repo.exportSyncPayload().ownerDigests().matchesOwnerDigests(base))
            db.schedulerDao().upsertExamDaySchedule(ExamDayScheduleEntity(date))
            assertTrue(runCatching { repo.applySyncPayload(repo.exportSyncPayload(),base) }.isFailure)
            assertNotNull(db.schedulerDao().getExamDaySchedule(date))
        } finally { db.close() }
    }

    @Test fun legacyBackupsUseFullContentAndRepeatedRowsStaySeparate() = runBlocking {
        val db = db()
        try {
            val repo = repo(db)
            repo.upsertTask(task("同名"))
            repo.upsertTask(task("同名").copy(description = "別の課題"))
            val backup = JSONObject(repo.exportAllData()).put("version",32)
            val tasks = backup.getJSONArray("tasks")
            for (i in 0 until tasks.length()) {
                for (key in listOf("syncId","updatedAt","revisions")) tasks.getJSONObject(i).remove(key)
            }
            repo.importAllData(backup.toString())
            val before = repo.exportSyncPayload()
            repo.importAllData(backup.toString())
            val after = repo.exportSyncPayload()
            assertEquals(before.getJSONArray("tasks").toString(),after.getJSONArray("tasks").toString())
            assertEquals(2,db.schedulerDao().syncRecords("tasks").map { it.uuid }.distinct().size)
            tasks.put(tasks.getJSONObject(0))
            repo.importAllData(backup.toString())
            assertEquals(3,db.schedulerDao().syncRecords("tasks").map { it.uuid }.distinct().size)
        } finally { db.close() }
    }

    @Test fun incompleteOrStaleExamEditCannotEraseSubject(): Unit = runBlocking {
        db().useDatabase { database ->
            val repo = repo(database)
            val schedule = ExamDayScheduleEntity(date)
            val original = ExamLessonEntity(date, 0, 9, 0, 10, 0, "数学")
            val blank = original.copy(subject = "")
            assertTrue(repo.saveExamPeriodSchedules(listOf(schedule), listOf(original)))
            assertFalse(repo.saveExamPeriodSchedules(listOf(schedule), emptyList()))
            assertFalse(repo.saveExamPeriodSchedules(listOf(schedule), listOf(blank), emptyMap(), emptyMap()))
            assertEquals(original, database.schedulerDao().getExamLessonsOnce().single())
            assertTrue(repo.saveExamPeriodSchedules(listOf(schedule), listOf(blank),
                mapOf(date to schedule), mapOf((date to 0) to original)))
            assertEquals(blank, database.schedulerDao().getExamLessonsOnce().single())
        }
    }

    @Test fun malformedBackupCannotEraseRecordsOrHistory(): Unit = runBlocking {
        db().useDatabase { database ->
            val repo = repo(database)
            val x = repo.upsertTask(task("X"))
            repo.upsertPlan(plan("Y"))
            val before = repo.exportAllData()
            for (key in listOf("tasksDeleted", "plansDeleted", "lessons", "dayTypes", "examLessons", "examDaySchedules",
                "changedLessons", "lessonNotes", "cancelledLessons", "lessonNotificationExclusions", "longBreaks")) {
                val corrupt = JSONObject(before).also { it.remove(key) }
                assertTrue(key, runCatching { repo.importAllData(corrupt.toString()) }.isFailure)
                assertEquals(x, repo.getTaskById(x.id))
            }
            for (key in listOf("tasks", "plans")) {
                for (bad in listOf<Any?>(null, JSONObject(), "bad")) {
                    val backup = JSONObject(before).put(key, bad)
                    assertTrue(runCatching { repo.importAllData(backup.toString()) }.isFailure)
                    assertEquals(x, repo.getTaskById(x.id))
                }
                val invalid = JSONObject(before)
                invalid.getJSONArray(key).getJSONObject(0).put("dueHour", 24)
                assertTrue(runCatching { repo.importAllData(invalid.toString()) }.isFailure)
                assertEquals(x, repo.getTaskById(x.id))
            }
        }
    }

    @Test fun equalLegacyRowsOnIndependentDevicesCannotDeleteEachOther(): Unit = runBlocking {
        db().useDatabase { left -> db().useDatabase { right ->
            val a = repo(left)
            val b = repo(right)
            for ((database, repository) in listOf(left to a, right to b)) {
                repository.upsertTask(task("X"))
                val old = JSONObject(repository.exportAllData()).put("version", 32)
                repository.importAllData(old.toString())
                assertTrue(database.schedulerDao().syncRecords("tasks").single().legacy)
            }
            a.deleteTask(left.schedulerDao().getTasksOnce().single().id)
            val local = a.exportSyncPayload()
            val remote = b.exportSyncPayload()
            val conflicts = engine.detectConflicts(local, remote, null, true).filter { it.datasetKey == "tasks" }
            assertEquals(1, conflicts.size)
            assertFalse(conflicts.single().isRecord)
            val kept = engine.buildMergedPayload(local, remote, "b", mapOf(conflicts.single().datasetKey to SyncChoice.REMOTE))
            a.applySyncPayload(kept)
            b.applySyncPayload(kept)
            assertEquals("X", left.schedulerDao().getTasksOnce().single().title)
            assertEquals("X", right.schedulerDao().getTasksOnce().single().title)
        } }
    }

    @Test fun restoringBackupFromBeforeCreationPreservesKnownDeletion(): Unit = runBlocking {
        db().useDatabase { database ->
            val repo = repo(database)
            val backup = repo.exportAllData()
            val task = repo.upsertTask(task("X"))
            val offline = repo.exportSyncPayload()
            repo.deleteTask(task.id)
            repo.importAllData(backup)
            val restored = repo.exportSyncPayload()
            assertTrue(engine.detectConflicts(restored, offline, null, false).any { it.datasetKey == "tasks" })
            val merged = engine.buildMergedPayload(restored, offline, "b", mapOf("tasks" to SyncChoice.LOCAL))
            assertTrue(merged.getJSONArray("tasks").getJSONObject(0).getBoolean("deleted"))
        }
    }

    @Test fun delayedCalendarWriteCannotUndoEditsOrRestoreDeletedRows(): Unit = runBlocking {
        db().useDatabase { database ->
            val repo = repo(database)
            val first = repo.upsertTask(task("A"))
            val delayed = first.copy(calendarEventId = 42L, reminderCalendarEventId = 43L)
            val edited = repo.upsertTask(first.copy(title = "B"))
            assertEquals(edited.copy(calendarEventId = 42L, reminderCalendarEventId = 43L), repo.saveTaskCalendarIds(delayed))
            val deletion = SyncCalendarChanges()
            deletion.deleted(42L, 43L)
            assertEquals(setOf(42L, 43L), deletion.removed)
            repo.deleteTask(first.id)
            assertNull(repo.saveTaskCalendarIds(delayed))
            assertTrue(database.schedulerDao().getTasksOnce().isEmpty())
            val plan = repo.upsertPlan(plan("A"))
            repo.deletePlan(plan.id)
            assertNull(repo.savePlanCalendarIds(plan.copy(calendarEventId = 42L)))
        }
    }

    @Test fun interruptedAdoptionResumesWithSameIdsAndProtectsGroupFromThirdPeer(): Unit = runBlocking {
        val databases = List(4) { db() }
        try {
            val (a,b,c,d) = databases.map(::repo)
            for (peer in listOf(a,b,c)) {
                peer.upsertTask(task(if (peer === c) "第三端末" else "X"))
                peer.upsertTask(task("X"))
                peer.importAllData(JSONObject(peer.exportAllData()).put("version",32).toString())
            }
            val x = a.exportSyncPayload()
            val y = b.exportSyncPayload()
            assertTrue(engine.detectConflicts(x,y,null,true).isEmpty())
            val first = engine.buildMergedPayload(x,y,"peer",emptyMap())
            assertEquals(context.getString(jp.linkserver.nittcsc.R.string.sync_record_result, 0, 0, 0, 2),
                context.recordSyncResult(x, first))
            val goal = first.getJSONArray("tasks").recordHash()
            b.applySyncPayload(first, y.ownerDigests())
            val restarted = repo(databases[1])
            val pending = restarted.exportSyncPayload()
            assertTrue(pending.recordState("tasks").has("pending"))
            val stale = JSONObject(x.toString())
            stale.getJSONObject("metadata").getJSONObject("examTimetables").put("updatedAt", 9876543L)
            assertNotEquals(x.baselineDigest("tasks"), stale.baselineDigest("tasks"))
            stale.getJSONArray("tasks").getJSONObject(0).put("title", "変更後")
            assertTrue(engine.detectConflicts(pending,stale,null,true).any { it.datasetKey == "tasks" })
            assertTrue(runCatching { engine.buildMergedPayload(pending,stale,"peer",emptyMap()) }.isFailure)
            assertTrue(runCatching { engine.detectConflicts(pending,c.exportSyncPayload(),null,true) }.isFailure)
            suspend fun sync(left: SchedulerRepository, right: SchedulerRepository, choices: Map<String,SyncChoice> = emptyMap()): JSONObject {
                val l = left.exportSyncPayload()
                val r = right.exportSyncPayload()
                val merged = engine.buildMergedPayload(l,r,"peer",choices)
                left.applySyncPayload(merged,l.ownerDigests())
                right.applySyncPayload(merged,r.ownerDigests())
                val proof = left.exportSyncPayload().syncProof()
                assertTrue(proof.matchesOwnerDigests(right.exportSyncPayload().syncProof()))
                left.confirmSync(merged,proof)
                right.confirmSync(merged,proof)
                return merged
            }
            assertEquals(goal, sync(restarted,a).getJSONArray("tasks").recordHash())
            assertFalse(a.exportSyncPayload().recordState("tasks").has("pending"))
            assertEquals(goal, sync(a,b).getJSONArray("tasks").recordHash())
            assertEquals(goal, sync(d,a).getJSONArray("tasks").recordHash())
            assertTrue(runCatching { sync(a,c,mapOf("tasks" to SyncChoice.REMOTE)) }.isFailure)
            assertEquals(goal, sync(a,c,mapOf("tasks" to SyncChoice.LOCAL)).getJSONArray("tasks").recordHash())
            val firstId = databases[0].schedulerDao().getTasksOnce().first().id
            a.deleteTask(firstId)
            b.upsertTask(task("追加"))
            sync(a,b)
            sync(c,a)
            sync(d,b)
            for (database in databases) assertEquals(listOf("X", "追加"), database.schedulerDao().getTasksOnce().map { it.title }.sorted())
        } finally { databases.forEach { it.close() } }
    }
}
