package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.data.SktjfSourceStateBackup
import jp.linkserver.nittcsc.data.SktjfSourceStateEntity
import java.time.LocalDate
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class SktjfScheduleDataTest {
    private val monday = LocalDate.of(2026, 4, 6)
    private val sources = listOf(SktjfReference("src", 1, null))
    private val series = SktjfV2WeekSeries("m", 1, setOf(1), setOf("lesson"), SktjfCycle.WEEKLY,
        sources, SktjfCountingPolicy(true, false, emptyMap(), true, sources = sources))
    private val content = SktjfLessonContent(1, 1, SktjfCycle.WEEKLY, "数学", emptyList(), emptyList(),
        SktjfConditions(emptySet(), emptySet()), SktjfLessonKind.NORMAL, null)

    private fun state(day: SktjfDayType): SktjfSourceStateEntity {
        val baseline = SktjfStoredBaseline(
            SktjfBaseline(2026, "S", "2M", mapOf("lesson" to content)),
            SktjfCalendarBaseline(2026, "S", "2M", mapOf(monday to SktjfCalendarContent(day, null, null, null))),
            series = listOf(series), termBounds = SktjfTermBounds(monday, monday))
        return SktjfSourceStateEntity(2026, "S", "2M", "2026.S.0", SktjfBaselineCodec.encode(baseline), false)
    }

    @Test fun concurrentReadersShareOnlyTheSameInputAndRevalidateTheState() {
        val original = state(SktjfDayType.A)
        val data = SktjfScheduleData(listOf(original), emptyList())
        val pool = Executors.newFixedThreadPool(4)
        try {
            val reads = List(16) { pool.submit<SktjfStoredBaseline> {
                SktjfSourceStateBackup.validated(original, data).baseline.also {
                    assertEquals(1, it.ordinalsBySeries.getValue("m").value[monday])
                }
            } }
            val first = reads.first().get()
            for (read in reads) assertSame(first, read.get())
            assertThrows(IllegalArgumentException::class.java) {
                SktjfSourceStateBackup.validated(original.copy(classId = "2E"), data)
            }
            val updated = state(SktjfDayType.HOLIDAY)
            val refreshed = SktjfScheduleData(listOf(updated), emptyList()).decode(updated.baselineJson)
            assertNotSame(first, refreshed)
            assertEquals(emptyMap<LocalDate, Int?>(), refreshed.ordinalsBySeries.getValue("m").value)
            assertEquals(1, first.ordinalsBySeries.getValue("m").value[monday])
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun missingBoundsAndDuplicateSeriesRemainUnconfirmedOnACopy() {
        val baseline = SktjfBaselineCodec.decode(state(SktjfDayType.A).baselineJson)
        assertEquals(1, baseline.ordinalsBySeries.size)
        val older = baseline.copy(termBounds = null)
        val ambiguous = baseline.copy(series = listOf(series, series))
        assertNull(ambiguous.seriesById["m"])
        for (source in listOf(older, ambiguous)) {
            assertEquals(SktjfWeekSelection.UnconfirmedWeek,
                resolveStoredSktjfOpportunity(source, "m", 1, monday, SktjfCycle.A, emptySet()))
        }
    }
}
