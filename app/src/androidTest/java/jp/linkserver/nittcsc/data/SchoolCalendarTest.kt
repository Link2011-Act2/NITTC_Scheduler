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
