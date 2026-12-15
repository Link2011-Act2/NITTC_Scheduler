package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.LongBreakEntity
import jp.linkserver.nittcsc.data.SchoolVacationEntity
import jp.linkserver.nittcsc.data.SchoolVacationPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LongBreakMatchingTest {
    private fun manual(start: Int, end: Int, name: String = "冬期休業", month: Int = 12) =
        LongBreakEntity(name = name, startDate = LocalDate.of(2026, month, start), endDate = LocalDate.of(2026, month, end))

    private fun official(dates: LongBreakEntity): SchoolVacationEntity {
        val period = SchoolVacationPeriod(dates.name, dates.startDate, dates.endDate, dates.endDate, null)
        return SchoolVacationEntity("2026-winter", "2026.F.1", "[]", period, period)
    }

    @Test fun matchesOnlyTheSameWeekdaysAndSchoolBreakType() {
        val duplicates = listOf(manual(21, 25), manual(19, 25, "冬季休業"), manual(21, 27), manual(19, 27, "冬休み"))
        val other = listOf(manual(18, 27), manual(21, 24), manual(23, 28), manual(21, 25, "夏休み"),
            manual(21, 25, "部活の冬休み"), manual(21, 25, "帰省"), manual(25, 21))
        for (dates in listOf(manual(21, 25, "冬休み"), manual(19, 27, "冬季休業"))) {
            assertEquals(duplicates, duplicateLongBreaks(duplicates + other, listOf(official(dates))))
        }
    }

    @Test fun trimsConsecutiveHolidaysAtEitherEndIncludingSubstituteAndCitizensHolidays() {
        // 5/6 は振替休日、9/22 は国民の休日。期間内の連休では分割しない。
        for ((month, before, after) in listOf(Triple(5, 1, 7), Triple(9, 18, 24))) {
            fun dates(start: Int, end: Int) = manual(start, end, "夏休み", month)
            val first = dates(before, before)
            val last = dates(after, after)
            val whole = dates(before, after)
            val holidays = dates(before + 1, after - 1)
            val rows = listOf(first, last, whole, holidays)
            assertEquals(listOf(first), duplicateLongBreaks(rows, listOf(official(dates(before, after - 1)))))
            assertEquals(listOf(last), duplicateLongBreaks(rows, listOf(official(dates(before + 1, after)))))
            assertEquals(listOf(whole), duplicateLongBreaks(rows, listOf(official(whole))))
            assertTrue(duplicateLongBreaks(rows, listOf(official(holidays))).isEmpty())
        }
    }

    @Test fun protectsEmptyPeriodsAndPendingEditedOrDeletedVacations() {
        val weekend = manual(19, 20)
        val winter = manual(21, 25)
        val saved = official(winter)
        val pending = saved.base.copy(end = null)
        val edited = saved.base.copy(start = winter.startDate.minusDays(2))
        val events = listOf(official(weekend), saved.copy(base = pending, local = pending),
            saved.copy(local = edited), saved.copy(local = null))
        assertTrue(duplicateLongBreaks(listOf(weekend, winter), events).isEmpty())
    }
}
