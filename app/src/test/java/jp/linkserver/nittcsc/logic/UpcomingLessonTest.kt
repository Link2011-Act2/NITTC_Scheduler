package jp.linkserver.nittcsc.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class UpcomingLessonTest {
    private val date = LocalDate.of(2026, 8, 10)
    private val first = UpcomingLessonCandidate(
        date = date,
        slotIndex = 0,
        slotLabel = "1校時",
        start = LocalTime.of(8, 50),
        end = LocalTime.of(10, 20),
        content = "国語"
    )
    private val second = UpcomingLessonCandidate(
        date = date,
        slotIndex = 1,
        slotLabel = "2校時",
        start = LocalTime.of(10, 30),
        end = LocalTime.of(12, 0),
        content = "数学"
    )

    @Test
    fun progressFollowsActualTimeUntilEndExclusive() {
        assertNull(first.progressAt(first.startsAt.minusNanos(1)))
        for (elapsed in listOf(0L, 30L, 45L, 80L)) {
            val progress = requireNotNull(first.progressAt(first.startsAt.plusMinutes(elapsed)))
            assertEquals((90 - elapsed) / 90f, progress.remainingFraction, 0.00001f)
            assertEquals(90 - elapsed.toInt(), progress.remainingMinutes)
        }
        assertEquals(1, first.progressAt(first.endsAt.minusNanos(1))?.remainingMinutes)
        assertNull(first.progressAt(first.endsAt))
        assertNull(first.progressAt(first.endsAt.plusDays(1)))
    }

    @Test fun shortenedPeriodRoundsMinutesUpAndRejectsEmptyIntervals() {
        val shortened = first.copy(end = first.start.plusMinutes(35))
        val progress = requireNotNull(shortened.progressAt(shortened.startsAt.plusSeconds(1050)))
        assertEquals(0.5f, progress.remainingFraction, 0f)
        assertEquals(18, progress.remainingMinutes)
        assertNull(first.copy(end = first.start).progressAt(first.startsAt))
    }

    @Test
    fun beforeClass_selectsFirstUpcomingLesson() {
        val result = findUpcomingLesson(listOf(second, first), LocalDateTime.of(date, LocalTime.of(8, 30)))

        assertEquals(first, result?.candidate)
        assertEquals(UpcomingLessonPhase.UPCOMING, result?.phase)
    }

    @Test
    fun atClassStart_marksLessonOngoing() {
        val result = findUpcomingLesson(listOf(first, second), first.startsAt)

        assertEquals(first, result?.candidate)
        assertEquals(UpcomingLessonPhase.ONGOING, result?.phase)
    }

    @Test
    fun atClassEnd_selectsFollowingLesson() {
        val result = findUpcomingLesson(listOf(first, second), first.endsAt)

        assertEquals(second, result?.candidate)
        assertEquals(UpcomingLessonPhase.UPCOMING, result?.phase)
    }

    @Test
    fun afterLastClass_returnsNull() {
        val result = findUpcomingLesson(listOf(first, second), second.endsAt)

        assertNull(result)
    }

    @Test
    fun ongoingLesson_winsOverLaterUpcomingLesson() {
        val result = findUpcomingLesson(
            listOf(second, first),
            LocalDateTime.of(date, LocalTime.of(9, 30))
        )

        assertEquals(first, result?.candidate)
        assertEquals(UpcomingLessonPhase.ONGOING, result?.phase)
    }

    @Test
    fun unorderedCandidates_acrossDatesSelectNearestDate() {
        val nextDay = first.copy(date = date.plusDays(1), content = "英語")

        val result = findUpcomingLesson(
            listOf(nextDay, second),
            LocalDateTime.of(date, LocalTime.of(12, 1))
        )

        assertEquals(nextDay, result?.candidate)
        assertEquals(UpcomingLessonPhase.UPCOMING, result?.phase)
    }

    @Test
    fun emptyCandidates_returnsNull() {
        assertNull(findUpcomingLesson<String>(emptyList(), LocalDateTime.of(date, LocalTime.NOON)))
    }

    @Test fun firstPeriodCardWaitsUntilArrivalWithoutShowingSecondPeriodInstead() {
        val arrival = LocalTime.of(8, 35)
        val candidates = listOf(first, second)
        val before = date.atTime(arrival).minusSeconds(1)
        assertNull(findTodaysUpcomingLesson(candidates, before, date, arrival))
        assertEquals(first, findTodaysUpcomingLesson(candidates, date.atTime(arrival), date, arrival)?.candidate)
        assertEquals(second, findTodaysUpcomingLesson(listOf(second), before, date, arrival)?.candidate)
        assertEquals(first, findUpcomingLesson(candidates, before)?.candidate)
    }

    @Test fun todayCardDoesNotFallThroughToTomorrow() {
        val tomorrow = first.copy(date = date.plusDays(1))
        assertNull(findTodaysUpcomingLesson(listOf(first, second, tomorrow), second.endsAt, date))
        assertEquals(tomorrow, findUpcomingLesson(listOf(tomorrow), second.endsAt)?.candidate)
    }

    @Test fun otherDatePageNeverHasTodayCard() {
        assertNull(findTodaysUpcomingLesson(listOf(first), first.startsAt, date.minusDays(1)))
        assertEquals(first, findTodaysUpcomingLesson(listOf(first), first.startsAt, date)?.candidate)
    }
}
