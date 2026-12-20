package jp.linkserver.nittcsc.logic

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimetableDateSelectionTest {
    private val start = LocalDate.of(2026, 12, 20)
    private val next = start.plusDays(1)

    @Test fun coalescedSwipeNotificationsDoNotSwallowALaterExternalSelection() {
        val selection = TimetableDateSelection(start) { it }
        assertTrue(selection.settle(next))
        assertTrue(selection.settle(next.plusDays(1)))
        assertFalse(selection.moveTo(next.plusDays(1), null))
        assertTrue(selection.moveTo(next, null))
        assertEquals(next, selection.pageDate)
        assertFalse(selection.settle(next))
    }

    @Test fun explicitButtonWinsEvenWhenReturningToTheSameDate() {
        val selection = TimetableDateSelection(start) { it }
        assertTrue(selection.moveTo(start, start))
        assertTrue(selection.moveTo(next, start))
        assertEquals(start, selection.pageDate)
        assertFalse(selection.moveTo(start, null))
    }

    @Test fun weekendFocusIsAppliedOnlyWhenNavigatingToASelectedDate() {
        val selection = TimetableDateSelection(start) { if (it == start) next else it }
        assertFalse(selection.settle(next))
        assertTrue(selection.moveTo(start.minusWeeks(1), null))
        assertTrue(selection.settle(start))
        assertFalse(selection.moveTo(start, null))
        assertEquals(start, selection.pageDate)
        assertFalse(selection.settle(start))
    }
}
