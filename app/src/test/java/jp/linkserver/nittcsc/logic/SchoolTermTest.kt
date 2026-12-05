package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.SettingsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SchoolTermTest {
    private fun term(year: Int, first: Boolean) = SchoolTermRef(year, if (first) TimetableTerm.FIRST else TimetableTerm.SECOND)
    private fun at(y: Int, m: Int, d: Int, month: Int = 10, day: Int = 1, semesters: Boolean = true) =
        schoolTermForDate(LocalDate.of(y, m, d), semesters, month, day)

    @Test fun currentTermFollowsAcademicYearAndSecondTermStart() {
        assertEquals(term(2026, true), at(2026, 4, 6))     // 前期開始直後
        assertEquals(term(2026, true), at(2026, 9, 25))    // 前期終了間近
        assertEquals(term(2026, true), at(2026, 9, 30))    // 後期開始日の前日
        assertEquals(term(2026, false), at(2026, 10, 1))   // 後期開始日
        assertEquals(term(2026, false), at(2026, 12, 5))   // 12月
        assertEquals(term(2026, false), at(2027, 1, 15))   // 暦年が変わっても同じ年度の後期
        assertEquals(term(2026, false), at(2027, 3, 31))   // 年度末
        assertEquals(term(2027, true), at(2027, 4, 1))     // 年度切り替え
    }

    @Test fun customSecondTermStartIsRespected() {
        assertEquals(term(2026, true), at(2026, 10, 1, month = 10, day = 6))
        assertEquals(term(2026, false), at(2026, 10, 6, month = 10, day = 6))
        assertEquals(term(2026, true), at(2026, 9, 14, month = 9, day = 15))
        assertEquals(term(2026, false), at(2026, 9, 15, month = 9, day = 15))
        // 1月始まりの後期も同じ年度として扱う。
        assertEquals(term(2026, true), at(2026, 12, 31, month = 1, day = 10))
        assertEquals(term(2026, false), at(2027, 1, 10, month = 1, day = 10))
    }

    @Test fun withoutSemestersTheWholeYearIsOneTerm() {
        assertEquals(term(2026, true), at(2026, 12, 1, semesters = false))
        assertEquals(term(2026, true), at(2027, 3, 31, semesters = false))
        assertEquals(term(2027, true), at(2027, 4, 1, semesters = false))
    }

    @Test fun settingsAreUsedWhenAvailable() {
        val settings = SettingsEntity(termStart = LocalDate.of(2026, 4, 1), termEnd = LocalDate.of(2027, 3, 31),
            secondTermStartMonth = 10, secondTermStartDay = 6)
        assertEquals(term(2026, true), currentSchoolTerm(settings, LocalDate.of(2026, 10, 5)))
        assertEquals(term(2026, false), currentSchoolTerm(settings, LocalDate.of(2026, 10, 6)))
        assertEquals(term(2026, true), currentSchoolTerm(settings.copy(enableSemesterTimetables = false), LocalDate.of(2026, 12, 1)))
        assertEquals(term(2026, false), currentSchoolTerm(null, LocalDate.of(2026, 12, 1)))
    }

    @Test fun automaticTargetsExcludeEndedTerms() {
        assertEquals(listOf(SchoolTermTarget(term(2026, true), false), SchoolTermTarget(term(2026, false), true)),
            automaticSchoolTermTargets(term(2026, true), true))
        assertEquals(listOf(SchoolTermTarget(term(2026, false), false), SchoolTermTarget(term(2027, true), true)),
            automaticSchoolTermTargets(term(2026, false), true))
        assertEquals(listOf(SchoolTermTarget(term(2026, true), false), SchoolTermTarget(term(2027, true), true)),
            automaticSchoolTermTargets(term(2026, true), false))
    }

    @Test fun termsAreOrderedChronologically() {
        assertTrue(term(2026, true) < term(2026, false))
        assertTrue(term(2026, false) < term(2027, true))
        assertEquals("S", TimetableTerm.FIRST.sktjfCode)
        assertEquals(TimetableTerm.SECOND, timetableTermFromSktjfCode("F"))
    }
}
