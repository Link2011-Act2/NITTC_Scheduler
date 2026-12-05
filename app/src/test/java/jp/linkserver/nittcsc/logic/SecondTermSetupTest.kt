package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.LessonEntity
import jp.linkserver.nittcsc.data.LessonMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecondTermSetupTest {
    private fun lesson(year: Int, term: TimetableTerm, subject: String, mode: LessonMode = LessonMode.WEEKLY,
        a: String = "", b: String = "") = LessonEntity(
        academicYear = year, timetableTerm = term, dayOfWeek = 1, slotIndex = 0,
        mode = mode, weeklySubject = subject, weeklyTeacher = "",
        aSubject = a, aTeacher = "", bSubject = b, bTeacher = ""
    )
    private val first2026 = SchoolTermRef(2026, TimetableTerm.FIRST)
    private val second2026 = SchoolTermRef(2026, TimetableTerm.SECOND)

    @Test
    fun `terms are judged independently for all four combinations`() {
        val lessons = listOf(
            lesson(2026, TimetableTerm.FIRST, "数学"), lesson(2026, TimetableTerm.SECOND, ""),
            lesson(2027, TimetableTerm.FIRST, ""), lesson(2027, TimetableTerm.SECOND, "英語"),
            lesson(2028, TimetableTerm.FIRST, ""), lesson(2028, TimetableTerm.SECOND, ""),
            lesson(2029, TimetableTerm.FIRST, "国語"), lesson(2029, TimetableTerm.SECOND, "理科")
        )
        assertEquals(setOf(first2026, SchoolTermRef(2027, TimetableTerm.SECOND),
            SchoolTermRef(2029, TimetableTerm.FIRST), SchoolTermRef(2029, TimetableTerm.SECOND)),
            configuredTimetableTerms(lessons))
    }

    @Test
    fun `blank rows hidden drafts and teachers alone do not configure a term`() {
        val hidden = lesson(2026, TimetableTerm.SECOND, "", a = "前のA授業").copy(inactiveModeDraftsJson = "[[\"WEEKLY\",[\"数学\",\"\",null]]]")
        val teacherOnly = lesson(2026, TimetableTerm.SECOND, "").copy(weeklyTeacher = "先生")
        assertTrue(configuredTimetableTerms(listOf(hidden, teacherOnly)).isEmpty())
        val alternating = lesson(2026, TimetableTerm.SECOND, "", LessonMode.ALTERNATING, b = "B授業")
        assertEquals(setOf(second2026), configuredTimetableTerms(listOf(alternating)))
    }

    @Test
    fun `applied distribution or extra lessons configure an otherwise empty term`() {
        val empty = listOf(lesson(2026, TimetableTerm.SECOND, ""))
        assertEquals(setOf(second2026), configuredTimetableTerms(empty, listOf(second2026)))
    }

    @Test
    fun `second term can be used without entering the first term`() {
        val configured = configuredTimetableTerms(listOf(lesson(2026, TimetableTerm.SECOND, "英語")))
        // 後期に新規インストールした場合、終了済みの前期は未設定でも案内しない。
        assertFalse(timetableTermNeedsSetup(first2026, second2026, configured))
        assertFalse(timetableTermNeedsSetup(second2026, second2026, configured))
    }

    @Test
    fun `current and upcoming unconfigured terms need setup but ended ones do not`() {
        val configured = setOf(first2026)
        assertTrue(timetableTermNeedsSetup(second2026, first2026, configured))
        assertTrue(timetableTermNeedsSetup(second2026, second2026, emptySet()))
        assertFalse(timetableTermNeedsSetup(first2026, second2026, emptySet()))
        assertTrue(timetableTermNeedsSetup(SchoolTermRef(2027, TimetableTerm.FIRST), second2026, configured))
    }
}
