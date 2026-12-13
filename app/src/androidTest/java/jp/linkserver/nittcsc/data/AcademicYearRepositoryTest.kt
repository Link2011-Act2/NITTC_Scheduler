package jp.linkserver.nittcsc.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.LocalTime
import jp.linkserver.nittcsc.logic.ExportRange
import jp.linkserver.nittcsc.logic.TimetableTerm
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AcademicYearRepositoryTest {
    private lateinit var database: AppDatabase
    private lateinit var dao: SchedulerDao
    private lateinit var repository: SchedulerRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.schedulerDao()
        repository = SchedulerRepository(database, UiDesignPreferences(context))
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun lessonSearchRespectsVacationsOverridesCancellationAndEditsInBothDirections() = runBlocking {
        val monday = LocalDate.of(2026, 4, 6)
        repository.initialize(monday)
        dao.upsertUsageMode(UsageModeEntity(mode = SchedulerUsageMode.NITTC.name))
        val settings = dao.getSettings()!!.copy(termStart = monday, termEnd = monday.plusDays(4))
        dao.upsertSettings(settings)
        val first = settings.basicClassSlots().first().start
        val vacation = SchoolVacationPeriod("休業", monday, monday.plusDays(1), monday.plusDays(1), null)
        dao.upsertSchoolVacations(listOf(SchoolVacationEntity("spring", "1", "[]", vacation, vacation)))
        dao.upsertLesson(dao.getLesson(2026, TimetableTerm.FIRST, 1, 0)!!.copy(
            mode = LessonMode.ALTERNATING, aSubject = "実験Ⅲ", bSubject = "実験Ⅲ", bTeacher = "田中，山田"))
        val tuesday = monday.plusDays(1)
        dao.upsertDayType(DayTypeEntity(tuesday, DayType.A, 1, DayType.B))
        val wednesday = monday.plusDays(2)
        dao.upsertChangedLesson(ChangedLessonEntity(wednesday, 0, "実験Ⅲ", "山田"))
        dao.upsertCancelledLesson(CancelledLessonEntity(wednesday, 0))
        val thursday = monday.plusDays(3)
        dao.upsertChangedLesson(ChangedLessonEntity(thursday, 0, "実験Ⅲ", "佐藤"))

        assertEquals(tuesday to first, repository.calculateNextLessonDateTime(" 実験III ", null, false, monday, LocalTime.MIN))
        assertEquals(thursday to first, repository.calculateNextLessonDateTimeSkipCurrent("実験Ⅲ", null, false, tuesday, first))
        assertEquals(tuesday to first, repository.calculatePreviousLessonDateTime("実験Ⅲ", "山田", true, thursday, LocalTime.MAX))
        assertEquals(thursday to first, repository.calculatePreviousLessonDateTime("実験Ⅲ", "不明", true, thursday, LocalTime.MAX))
        assertNull(repository.calculateNextLessonDateTime("実験Ⅲ", null, false, thursday, first.plusMinutes(1)))
    }

    @Test
    fun lessonSearchIncludesSecondWeekAndKeepsEarlierFallbackUntilTeacherMatches() = runBlocking {
        val first = LocalDate.of(2026, 4, 6)
        val second = first.plusDays(7)
        repository.initialize(first)
        dao.upsertSettings(dao.getSettings()!!.copy(termStart = first, termEnd = second))
        dao.upsertChangedLesson(ChangedLessonEntity(first, 0, "情報", "山田"))
        dao.upsertChangedLesson(ChangedLessonEntity(second, 0, "情報", "佐藤"))

        assertEquals(second, repository.calculateNextLessonDateTime("情報", "佐藤", true, first, LocalTime.MIN)?.first)
        assertEquals(first, repository.calculatePreviousLessonDateTime("情報", "山田", true, second, LocalTime.MAX)?.first)
        assertEquals(first, repository.calculateNextLessonDateTime("情報", "不明", true, first, LocalTime.MIN)?.first)
        assertEquals(second, repository.calculatePreviousLessonDateTime("情報", "不明", true, second, LocalTime.MAX)?.first)
    }

    @Test
    fun repeatedRefreshPreservesStoredDaysAndRepairsOnlyMissingOrChangedDates() = runBlocking {
        val monday = LocalDate.of(2026, 4, 6)
        repository.initialize(monday)
        val transferred = DayTypeEntity(monday.plusDays(5), DayType.B, 1, DayType.A)
        dao.upsertDayType(transferred)
        val sqlite = database.openHelper.writableDatabase
        sqlite.execSQL("CREATE TABLE writes (date TEXT)")
        sqlite.execSQL("CREATE TRIGGER check_day AFTER UPDATE ON day_types BEGIN INSERT INTO writes VALUES (NEW.date); END")
        sqlite.execSQL("CREATE TRIGGER check_add AFTER INSERT ON day_types BEGIN INSERT INTO writes VALUES (NEW.date); END")
        repository.initialize(monday)
        repository.refreshAcademicYear(monday)
        fun writeCount() = sqlite.query("SELECT COUNT(*) FROM writes").use { it.moveToFirst(); it.getInt(0) }
        assertEquals(0, writeCount())
        dao.deleteDayTypesInRange(monday, monday)
        repository.refreshAcademicYear(monday)
        assertEquals(1, writeCount())
        assertEquals(transferred, dao.getDayType(transferred.date))
        assertNotNull(dao.getDayType(monday))
    }

    @Test
    fun limitedWidgetTasksKeepTheSameOrderAndIgnoreCompletedTasks() = runBlocking {
        val today = LocalDate.of(2026, 4, 6)
        fun task(id: Long, days: Long, hour: Int, priority: Int = 0) =
            TaskEntity(id = id, title = "課題$id", subject = "数学", dueDate = today.plusDays(days),
                dueHour = hour, priority = priority, createdDate = today)
        dao.upsertTasks(listOf(task(1, 0, 10).copy(isCompleted = true), task(2, 1, 9),
            task(3, 0, 12), task(4, 0, 12, 1), task(5, 0, 11)))
        assertEquals(listOf(5L, 4L), dao.getUpcomingTasks(2).map { it.id })
        assertEquals(dao.getIncompleteTasksOnce().take(3), dao.getUpcomingTasks(3))
        assertEquals(listOf(5L, 4L, 3L), dao.getIncompleteTasksInRange(today, today).map { it.id })
        dao.upsertPlans(listOf(-1L, 0L, 14L, 15L, 10L).mapIndexed { index, days ->
            PlanEntity(id = index + 1L, title = "予定", subject = "数学", dueDate = today.plusDays(days),
                createdDate = today, isCompleted = days == 10L)
        })
        assertEquals(listOf(2L, 3L), dao.getIncompletePlansInRange(today, today.plusDays(14)).map { it.id })
    }

    @Test
    fun calendarRangeClipsVacationsAndKeepsTransfersCancellationsAndExams() = runBlocking {
        val first = LocalDate.of(2026, 4, 6)
        val last = first.plusDays(2)
        repository.initialize(first)
        dao.upsertSettings(dao.getSettings()!!.copy(enableExamTimetable = true))
        dao.upsertUsageMode(UsageModeEntity(mode = SchedulerUsageMode.NITTC.name))
        val vacation = SchoolVacationPeriod("休業", first.minusWeeks(2), last.plusWeeks(1), last.plusWeeks(1), null)
        dao.upsertSchoolVacations(listOf(SchoolVacationEntity("spring", "1", "[]", vacation, vacation)))
        dao.upsertDayType(DayTypeEntity(first, DayType.A, 2, DayType.A))
        dao.upsertLesson(dao.getLesson(2026, TimetableTerm.FIRST, 2, 0)!!.copy(weeklySubject = "振替"))
        dao.upsertChangedLesson(ChangedLessonEntity(first, 1, "変更", "先生"))
        dao.upsertChangedLesson(ChangedLessonEntity(first, 2, "休講", "先生"))
        dao.upsertCancelledLesson(CancelledLessonEntity(first, 2))
        for (date in listOf(last, last.plusDays(1))) {
            dao.upsertDayType(DayTypeEntity(date, DayType.HOLIDAY, holidaySpecialLabel = HolidaySpecialLabel.MIDTERM))
            dao.upsertExamDaySchedule(ExamDayScheduleEntity(date))
            dao.upsertExamLessons(listOf(ExamLessonEntity(date, 0, 9, 0, 10, 0, "試験")))
        }

        val days = dao.getEffectiveDayTypesInRange(true, first, last)
        assertEquals(listOf(first, first.plusDays(1), last), days.map { it.date })
        assertEquals(DayType.HOLIDAY, days[1].dayType)
        val lessons = repository.generateLessons(ExportRange.Custom(first, last), first)
        assertEquals(listOf(first to "振替", first to "変更", last to "試験"), lessons.map { it.date to it.subject })
        assertTrue(repository.generateLessons(ExportRange.Custom(last, first), first).isEmpty())
    }

    @Test
    fun lessonSearchKeepsTimeBoundariesAndTeacherFallbackOrder() = runBlocking {
        val monday = LocalDate.of(2026, 4, 6)
        repository.initialize(monday)
        val first = dao.getSettings()!!.basicClassSlots().first().start
        val tuesday = monday.plusDays(1)
        for ((date, teacher) in listOf(monday to "佐藤", tuesday to "山田、鈴木")) {
            repository.upsertLesson(2026, TimetableTerm.FIRST, date.dayOfWeek.value, 0,
                LessonDraft(weeklySubject = "数学", weeklyTeacher = teacher))
        }

        assertEquals(monday to first, repository.calculateNextLessonDateTime("数学", null, false, monday, first))
        assertEquals(tuesday to first, repository.calculateNextLessonDateTimeSkipCurrent("数学", null, false, monday, first))
        assertEquals(monday to first, repository.calculatePreviousLessonDateTime("数学", null, false, tuesday, first))
        assertEquals(tuesday to first, repository.calculateNextLessonDateTime("数学", "鈴木", true, monday, first))
        assertEquals(monday to first, repository.calculateNextLessonDateTime("数学", "未登録", true, monday, first))
    }

    @Test
    fun preparingNextAcademicYearTwicePreservesEnteredLessons() = runBlocking {
        val preparationDate = LocalDate.of(2027, 2, 1)
        repository.initialize(preparationDate)

        assertTrue(repository.prepareNextAcademicYear(preparationDate))
        assertEquals(20, dao.countLessons(2027, TimetableTerm.FIRST))
        assertEquals(0, dao.countLessons(2027, TimetableTerm.SECOND))

        repository.upsertLesson(
            academicYear = 2027,
            timetableTerm = TimetableTerm.FIRST,
            dayOfWeek = 1,
            slotIndex = 0,
            draft = LessonDraft(weeklySubject = "数学", weeklyTeacher = "山田")
        )

        assertFalse(repository.prepareNextAcademicYear(preparationDate))
        assertEquals(
            "数学",
            dao.getLesson(2027, TimetableTerm.FIRST, 1, 0)?.weeklySubject
        )
        assertNotNull(dao.getDayType(LocalDate.of(2027, 4, 1)))
        assertNotNull(dao.getDayType(LocalDate.of(2027, 9, 30)))
        assertNull(dao.getDayType(LocalDate.of(2027, 10, 1)))
    }

    @Test
    fun AprilRolloverPromotesPreparedYearAndRetainsPreviousYearData() = runBlocking {
        val preparationDate = LocalDate.of(2027, 2, 1)
        repository.initialize(preparationDate)
        repository.upsertLesson(
            academicYear = 2026,
            timetableTerm = TimetableTerm.FIRST,
            dayOfWeek = 1,
            slotIndex = 0,
            draft = LessonDraft(weeklySubject = "旧年度", weeklyTeacher = "旧担当")
        )
        assertTrue(repository.prepareNextAcademicYear(preparationDate))
        repository.upsertLesson(
            academicYear = 2027,
            timetableTerm = TimetableTerm.FIRST,
            dayOfWeek = 1,
            slotIndex = 0,
            draft = LessonDraft(weeklySubject = "新年度", weeklyTeacher = "新担当")
        )

        assertTrue(repository.refreshAcademicYear(LocalDate.of(2027, 4, 1)))

        val settings = checkNotNull(dao.getSettings())
        assertEquals(2027, settings.activeAcademicYear)
        assertEquals(LocalDate.of(2027, 4, 1), settings.termStart)
        assertEquals(LocalDate.of(2028, 3, 31), settings.termEnd)
        assertEquals(
            "新年度",
            dao.getLesson(2027, TimetableTerm.FIRST, 1, 0)?.weeklySubject
        )
        assertEquals(
            "旧年度",
            dao.getLesson(2026, TimetableTerm.FIRST, 1, 0)?.weeklySubject
        )
        assertNotNull(dao.getLesson(2027, TimetableTerm.SECOND, 1, 0))
        assertNotNull(dao.getDayType(LocalDate.of(2026, 4, 1)))
        assertNotNull(dao.getDayType(LocalDate.of(2028, 3, 31)))

        assertFalse(repository.refreshAcademicYear(LocalDate.of(2027, 4, 1)))
        assertEquals(
            "新年度",
            dao.getLesson(2027, TimetableTerm.FIRST, 1, 0)?.weeklySubject
        )
    }

    @Test
    fun preparationAdvancesAStaleActiveYearBeforeCreatingNextYearRows() = runBlocking {
        repository.initialize(LocalDate.of(2026, 2, 1))
        assertEquals(2025, dao.getSettings()?.activeAcademicYear)

        assertTrue(repository.prepareNextAcademicYear(LocalDate.of(2027, 2, 1)))

        assertEquals(2026, dao.getSettings()?.activeAcademicYear)
        assertEquals(20, dao.countLessons(2027, TimetableTerm.FIRST))
        assertEquals(0, dao.countLessons(2027, TimetableTerm.SECOND))
    }

    @Test
    fun nextAcademicYearCanBePreparedOutsideFebruaryAndMarch() = runBlocking {
        val preparationDate = LocalDate.of(2027, 8, 1)
        repository.initialize(preparationDate)

        assertTrue(repository.prepareNextAcademicYear(preparationDate))

        assertEquals(20, dao.countLessons(2028, TimetableTerm.FIRST))
        assertEquals(0, dao.countLessons(2028, TimetableTerm.SECOND))
    }

    @Test
    fun termRangeCannotSwitchTheActiveAcademicYear() = runBlocking {
        repository.initialize(LocalDate.of(2027, 2, 1))

        assertFalse(
            repository.updateTerm(
                LocalDate.of(2027, 4, 1),
                LocalDate.of(2028, 3, 31)
            )
        )
        assertEquals(2026, dao.getSettings()?.activeAcademicYear)

        assertTrue(
            repository.updateTerm(
                LocalDate.of(2026, 5, 1),
                LocalDate.of(2027, 2, 28)
            )
        )
        assertEquals(LocalDate.of(2026, 5, 1), dao.getSettings()?.termStart)
        assertEquals(LocalDate.of(2027, 2, 28), dao.getSettings()?.termEnd)
    }

    @Test
    fun legacyTimetableCanMoveToSecondTermWithoutChangingLessonReferences() = runBlocking {
        repository.initialize(LocalDate.of(2026, 11, 1))
        repository.upsertLesson(
            academicYear = 2026,
            timetableTerm = TimetableTerm.FIRST,
            dayOfWeek = 1,
            slotIndex = 0,
            draft = LessonDraft(weeklySubject = "数学", weeklyTeacher = "山田")
        )
        val oldLesson = checkNotNull(dao.getLesson(2026, TimetableTerm.FIRST, 1, 0))
        dao.upsertTask(TaskEntity(
            lessonId = oldLesson.id,
            subject = "数学",
            title = "課題",
            dueDate = LocalDate.of(2026, 11, 2),
            createdDate = LocalDate.of(2026, 11, 1)
        ))
        dao.upsertPlan(PlanEntity(
            lessonId = oldLesson.id,
            subject = "数学",
            title = "予定",
            dueDate = LocalDate.of(2026, 11, 2),
            createdDate = LocalDate.of(2026, 11, 1)
        ))
        dao.upsertSettings(checkNotNull(dao.getSettings()).copy(pendingLegacyTimetableYear = 2026))

        assertTrue(repository.assignLegacyTimetableTo(TimetableTerm.SECOND))

        val moved = checkNotNull(dao.getLesson(2026, TimetableTerm.SECOND, 1, 0))
        assertEquals(oldLesson.id, moved.id)
        assertEquals("数学", moved.weeklySubject)
        assertEquals("", dao.getLesson(2026, TimetableTerm.FIRST, 1, 0)?.weeklySubject)
        assertEquals(oldLesson.id, dao.getTasksOnce().single().lessonId)
        assertEquals(oldLesson.id, dao.getPlansOnce().single().lessonId)
        assertNull(dao.getSettings()?.pendingLegacyTimetableYear)
    }

    @Test
    fun legacyTimetableSelectionDoesNotOverwriteAnEnteredSecondTerm() = runBlocking {
        repository.initialize(LocalDate.of(2026, 11, 1))
        repository.upsertLesson(
            academicYear = 2026,
            timetableTerm = TimetableTerm.SECOND,
            dayOfWeek = 1,
            slotIndex = 0,
            draft = LessonDraft(weeklySubject = "登録済み")
        )
        dao.upsertSettings(checkNotNull(dao.getSettings()).copy(pendingLegacyTimetableYear = 2026))

        assertFalse(repository.assignLegacyTimetableTo(TimetableTerm.SECOND))
        assertEquals("登録済み", dao.getLesson(2026, TimetableTerm.SECOND, 1, 0)?.weeklySubject)
        assertEquals(2026, dao.getSettings()?.pendingLegacyTimetableYear)
    }
}
