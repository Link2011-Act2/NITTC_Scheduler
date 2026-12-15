package jp.linkserver.nittcsc.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import jp.linkserver.nittcsc.sktjf.SktjfVacation
import jp.linkserver.nittcsc.sktjf.SktjfVacationSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class SchoolCalendarTest {
    private val start = LocalDate.of(2026, 4, 6)
    private val end = start.plusDays(4)
    private lateinit var db: AppDatabase
    private lateinit var dao: SchedulerDao
    private lateinit var repo: SchedulerRepository

    @Before fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        dao = db.schedulerDao()
        repo = SchedulerRepository(db, UiDesignPreferences(context))
        dao.upsertSettings(SettingsEntity(termStart = start, termEnd = end))
    }

    @After fun tearDown() = db.close()

    private val spring = SktjfVacation("2026-spring", "spring", "春休み", start, end, end, null,
        listOf(SktjfVacationSource("calendar.pdf", null, "a".repeat(64), 1)))

    @Test fun officialDatesReplaceAllDuplicatesAndTouchOnlyLongBreaks() = runBlocking {
        dao.upsertUsageMode(UsageModeEntity(mode = "NITTC"))
        val saturday = start.minusDays(2)
        val days = listOf(DayTypeEntity(saturday, DayType.B), DayTypeEntity(start, DayType.A))
        dao.upsertDayTypes(days)
        repo.upsertLongBreak(null, "春季休業", saturday, end)
        repo.upsertLongBreak(null, "春期休業", start, end.plusDays(2))
        repo.upsertLongBreak(null, "旅行", start, end)
        val before = dao.getAllSyncDatasetMeta().single()
        assertEquals(DayType.HOLIDAY, dao.getEffectiveDayType(saturday)?.dayType)
        assertTrue(repo.applySchoolVacations("2026.S.1", listOf(spring)))
        val official = repo.schoolVacationsFlow.first().single()
        assertEquals(spring.id, official.id)
        assertEquals(start, official.local?.start)
        assertEquals(end, official.local?.end)
        assertEquals("旅行", repo.longBreaksFlow.first().single().name)
        assertEquals(days, dao.getDayTypesOnce())
        assertEquals(DayType.B, dao.getEffectiveDayType(saturday)?.dayType)
        assertEquals(DayType.HOLIDAY, dao.getEffectiveDayType(start)?.dayType)
        assertNull(dao.getEffectiveDayType(end.plusDays(1)))
        val after = dao.getAllSyncDatasetMeta().single()
        assertEquals(SchedulerRepository.DATASET_LONG_BREAKS, after.datasetKey)
        assertTrue(after.lastUpdatedAt > before.lastUpdatedAt)
        assertFalse(repo.applySchoolVacations("2026.S.1", listOf(spring)))
        assertEquals(after, dao.getAllSyncDatasetMeta().single())
    }

    @Test fun sameRevisionCleansUpAfterBackupSyncAndQrWithoutRewritingOfficialRows() = runBlocking {
        dao.upsertUsageMode(UsageModeEntity(mode = "NITTC"))
        val periods = listOf(spring)
        assertTrue(repo.applySchoolVacations("2026.S.1", periods))
        val saved = dao.getSchoolVacations().single()
        repo.upsertLongBreak(null, "学年末休業", start, end)
        val backup = repo.exportAllData()
        val key = SchedulerRepository.DATASET_LONG_BREAKS
        val sync = JSONObject().putCurrentSyncProtocolVersion().put(SECOND_TERM_START_SYNC_KEY, "10-1")
            .put(key, repo.exportSyncPayload().getJSONArray(key))
        val qr = repo.exportQrShare(QrShareSelection(2026, setOf(QrShareSection.DAY_TYPES)))
        suspend fun checkCleanup() {
            assertEquals(1, dao.getLongBreaksOnce().size)
            val before = dao.getAllSyncDatasetMeta().associateBy { it.datasetKey }
            assertTrue(repo.applySchoolVacations("2026.S.1", periods))
            assertTrue(dao.getLongBreaksOnce().isEmpty())
            assertEquals(saved, dao.getSchoolVacations().single())
            val after = dao.getAllSyncDatasetMeta().associateBy { it.datasetKey }
            assertTrue(after.getValue(key).lastUpdatedAt > before.getValue(key).lastUpdatedAt)
            assertEquals(before - key, after - key)
            assertFalse(repo.applySchoolVacations("2026.S.1", periods))
        }
        dao.deleteAllLongBreaks()
        repo.importAllData(backup, requireSettings = true)
        checkCleanup()
        repo.applySyncPayload(sync)
        checkCleanup()
        repo.importQrShare(qr)
        checkCleanup()
    }

    @Test fun skipsOtherModesStaleRevisionsEditsAndDeletions() = runBlocking {
        val periods = listOf(spring)
        dao.upsertUsageMode(UsageModeEntity(mode = "NITTC"))
        assertTrue(repo.applySchoolVacations("2026.S.2", periods))
        val original = dao.getSchoolVacations().single()
        repo.upsertLongBreak(null, "春休み", start, end)
        val manual = dao.getLongBreaksOnce()
        val meta = dao.getAllSyncDatasetMeta()
        dao.upsertUsageMode(UsageModeEntity(mode = "GENERIC"))
        assertFalse(repo.applySchoolVacations("2026.S.2", periods))
        dao.upsertUsageMode(UsageModeEntity(mode = "NITTC"))
        assertFalse(repo.applySchoolVacations("2026.S.1", periods))
        assertFalse(repo.applySchoolVacations("2026.S.2", listOf(spring.copy(start = start.plusDays(1)))))
        assertTrue(repo.editSchoolVacation(original, original.base.copy(start = start.minusDays(2))))
        val edited = dao.getSchoolVacations().single()
        assertFalse(repo.applySchoolVacations("2026.S.2", periods))
        assertTrue(repo.editSchoolVacation(edited, null))
        assertFalse(repo.applySchoolVacations("2026.S.2", periods))
        assertNull(dao.getSchoolVacations().single().local)
        assertEquals(manual, dao.getLongBreaksOnce())
        assertEquals(meta, dao.getAllSyncDatasetMeta())
    }

    @Test fun failedCleanupRollsBackTheOfficialUpdateAndManualDeletion() = runBlocking {
        dao.upsertUsageMode(UsageModeEntity(mode = "NITTC"))
        repo.upsertLongBreak(null, "春休み", start, end)
        val before = dao.getAllSyncDatasetMeta()
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_meta BEFORE INSERT ON sync_dataset_meta BEGIN SELECT RAISE(ABORT, 'fail'); END"
        )
        assertTrue(runCatching { repo.applySchoolVacations("2026.S.1", listOf(spring)) }.isFailure)
        assertTrue(dao.getSchoolVacations().isEmpty())
        assertEquals("春休み", dao.getLongBreaksOnce().single().name)
        assertEquals(before, dao.getAllSyncDatasetMeta())
    }

    @Test fun staleEditsCannotResurrectOrDeleteReplacedBreaks() = runBlocking {
        repo.upsertLongBreak(null, "旧", start, end)
        val first = dao.getLongBreaksOnce().single()
        assertTrue(repo.upsertLongBreak(first.id, "変更後", start, start, first))
        assertFalse(repo.upsertLongBreak(first.id, "古い編集", start, end, first))
        assertFalse(repo.deleteLongBreak(first))
        assertTrue(repo.deleteLongBreak(dao.getLongBreaksOnce().single()))
        assertFalse(repo.upsertLongBreak(first.id, "削除済み", start, end, first))
        assertTrue(dao.getLongBreaksOnce().isEmpty())
    }

    @Test fun overlappingBreaksNeverReplaceOriginalRowsInEitherMode() = runBlocking {
        val base = listOf(
            DayTypeEntity(start, DayType.B, schoolEventName = "清掃", schoolEventKind = "OTHER"),
            DayTypeEntity(start.plusDays(1), DayType.A),
            DayTypeEntity(start.plusDays(2), DayType.HOLIDAY),
            DayTypeEntity(start.plusDays(3), DayType.HOLIDAY, holidaySpecialLabel = HolidaySpecialLabel.FINAL),
            DayTypeEntity(end, DayType.B, 1, DayType.A)
        )
        dao.upsertDayTypes(base)
        for (mode in SchedulerUsageMode.entries) {
            dao.upsertUsageMode(UsageModeEntity(mode = mode.name))
            repo.upsertLongBreak(null, "長期", start, end)
            val first = dao.getLongBreaksOnce().single()
            repo.upsertLongBreak(null, "重複", start, start)
            repo.syncDayTypes()
            val effective = base.mapIndexed { i, day -> if (i < 2) day.copy(dayType = DayType.HOLIDAY) else day }
            assertEquals(effective, repo.dayTypesFlow.first())
            assertEquals(effective, dao.getEffectiveDayTypesInRange(mode == SchedulerUsageMode.NITTC, start, end))
            assertEquals(base, dao.getDayTypesOnce())
            repo.upsertLongBreak(first.id, first.name, end, end)
            assertEquals(DayType.HOLIDAY, dao.getEffectiveDayType(start)?.dayType)
            assertEquals(DayType.A, dao.getEffectiveDayType(start.plusDays(1))?.dayType)
            dao.getLongBreaksOnce().forEach { repo.deleteLongBreak(it) }
            assertEquals(base, dao.getEffectiveDayTypes())
        }
    }

    @Test fun manualAndOfficialBreaksCoverMissingRowsAndRevealLaterCorrections() = runBlocking {
        dao.upsertUsageMode(UsageModeEntity(mode = "NITTC"))
        val period = SchoolVacationPeriod("春季休業", start, end, end, null)
        val official = SchoolVacationEntity("2026-spring", "2026.S.1", "[]", period, period)
        dao.upsertSchoolVacations(listOf(official))
        val next = end.plusDays(3)
        repo.upsertLongBreak(null, "追加", end, next)
        assertEquals(DayType.HOLIDAY, dao.getEffectiveDayType(next)?.dayType)
        assertEquals(DayType.HOLIDAY, repo.dayTypesFlow.first().single { it.date == next }.dayType)
        dao.upsertDayType(DayTypeEntity(end, DayType.B))
        assertTrue(repo.editSchoolVacation(official, null))
        assertEquals(DayType.HOLIDAY, dao.getEffectiveDayType(end)?.dayType)
        repo.deleteLongBreak(dao.getLongBreaksOnce().single())
        assertEquals(DayType.B, dao.getEffectiveDayType(end)?.dayType)
        assertNull(dao.getEffectiveDayType(next))
    }

    @Test fun restoredSplitSpringIsReplacedOnlyByNewerOfficialData() = runBlocking {
        dao.upsertUsageMode(UsageModeEntity(mode = "NITTC"))
        val march = LocalDate.of(2026, 3, 31)
        val april = march.plusDays(1)
        val old = SchoolVacationPeriod("学年末休業", march.minusWeeks(4), null, march, null)
        val spring = SchoolVacationPeriod("春期休業", april, start, start, null)
        val source = SktjfVacationSource("calendar.pdf", null, "a".repeat(64), 1)
        val incoming = SktjfVacation("2025-year_end", "year_end", "春休み", old.start,
            start.minusDays(1), start.minusDays(1), null, listOf(source, source.copy(page = 2)))
        val split = listOf(
            SchoolVacationEntity(incoming.id, "2025.F.0", "[{}]", old, null),
            SchoolVacationEntity("2026-spring", "2026.S.0", "[{}]", spring, spring.copy(name = "編集済み"))
        )
        dao.upsertSchoolVacations(split)
        repo.upsertLongBreak(null, "春休み", april.plusDays(1), april.plusDays(1))
        dao.upsertDayType(DayTypeEntity(april, DayType.HOLIDAY, schoolEventName = "春期休業"))
        val saved = repo.exportAllData()
        dao.deleteAllSchoolVacations()
        repo.importAllData(saved, requireSettings = true)
        assertEquals(split.toSet(), dao.getSchoolVacations().toSet())
        assertTrue(repo.applySchoolVacations("2026.S.1", listOf(incoming)))
        val merged = dao.getSchoolVacations().single()
        assertEquals(incoming.id, merged.id)
        assertEquals(incoming.end, merged.local?.end)
        assertEquals(2, JSONArray(merged.sources).length())
        assertFalse(repo.editSchoolVacation(split.last(), null))
        assertTrue(repo.editSchoolVacation(merged, merged.base.copy(end = march, confirmedThrough = march)))
        assertFalse(repo.applySchoolVacations("2026.S.1", listOf(incoming)))
        assertEquals(DayType.A, dao.getEffectiveDayType(april)?.dayType)
        assertTrue(repo.editSchoolVacation(dao.getSchoolVacations().single(), null))
        val deleted = repo.exportAllData()
        repo.importAllData(deleted, requireSettings = true)
        assertFalse(repo.applySchoolVacations("2026.S.1", listOf(incoming)))
        assertNull(dao.getSchoolVacations().single().local)
        assertEquals(DayType.HOLIDAY, dao.getEffectiveDayType(april.plusDays(1))?.dayType)
        assertEquals("春休み", dao.getLongBreaksOnce().single().name)
        assertTrue(repo.applySchoolVacations("2026.S.2", listOf(incoming)))
        assertEquals(merged.base, dao.getSchoolVacations().single().local)
    }

    @Test fun syncInvalidatesOnlyChangedTermsAndBackupPreservesUnderlyingDays() = runBlocking {
        val spring = SchoolCalendarRevision(2026, "S", "1-1", "2026.S.3", equivalentTo = "2026.S.1")
        val fall = SchoolCalendarRevision(2026, "F", "1-1", "2026.F.1")
        dao.upsertSchoolCalendarRevision(spring)
        dao.upsertSchoolCalendarRevision(fall)
        dao.upsertDayType(DayTypeEntity(start, DayType.B))
        repo.upsertLongBreak(null, "休み", start, end)
        val saved = repo.exportAllData()
        fun payload() = JSONObject().putCurrentSyncProtocolVersion().put(SECOND_TERM_START_SYNC_KEY, "10-1")
        val days = repo.exportSyncPayload().getJSONArray(SchedulerRepository.DATASET_DAY_TYPES)
        assertEquals("B", days.getJSONObject(0).getString("dayType"))
        val invalid = JSONArray().put(JSONObject().put("date", "2026-04-31").put("dayType", "B"))
        assertTrue(runCatching {
            repo.applySyncPayload(payload().put(SchedulerRepository.DATASET_LONG_BREAKS, JSONArray())
                .put(SchedulerRepository.DATASET_DAY_TYPES, invalid))
        }.isFailure)
        assertEquals(1, dao.getLongBreaksOnce().size)
        assertEquals(DayType.B, dao.getDayType(start)?.dayType)
        assertEquals(spring, dao.getSchoolCalendarRevision(2026, "S"))
        repo.applySyncPayload(payload().put(SchedulerRepository.DATASET_LONG_BREAKS, JSONArray()))
        assertEquals(DayType.B, dao.getEffectiveDayType(start)?.dayType)
        repo.applySyncPayload(payload().put(SchedulerRepository.DATASET_DAY_TYPES, days))
        assertEquals(spring, dao.getSchoolCalendarRevision(2026, "S"))
        repo.applySyncPayload(payload().put(SchedulerRepository.DATASET_DAY_TYPES, JSONArray()))
        assertNull(dao.getDayType(start))
        assertEquals(spring.copy(needsRefresh = true, equivalentTo = null), dao.getSchoolCalendarRevision(2026, "S"))
        assertEquals(fall, dao.getSchoolCalendarRevision(2026, "F"))
        repo.importAllData(saved, requireSettings = true)
        assertTrue(dao.getSchoolCalendarRevision(2026, "F")!!.needsRefresh)
        assertEquals(DayType.B, dao.getDayType(start)?.dayType)
        assertEquals(DayType.HOLIDAY, dao.getEffectiveDayType(start)?.dayType)
        repo.deleteLongBreak(dao.getLongBreaksOnce().single())
        assertEquals(DayType.B, dao.getEffectiveDayType(start)?.dayType)
    }
}
