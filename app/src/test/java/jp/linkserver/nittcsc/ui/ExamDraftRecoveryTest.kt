package jp.linkserver.nittcsc.ui

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ExamDraftRecoveryTest {
    @Test fun reloadedSlotKeepsOnlyChangedFields() {
        val date = LocalDate.of(2027,2,9)
        val base = ExamSlotDraft(0, LocalTime.of(9,0), LocalTime.of(10,0), "数学", "", "", "")
        val latest = base.copy(subject = "国語", start = LocalTime.of(8,50), memo = "追記")
        fun rows(slot: ExamSlotDraft) = mapOf(date to listOf(slot))
        assertEquals(rows(latest), mergeExamDrafts(rows(latest), rows(base), rows(base)))
        assertEquals(rows(latest.copy(subject = "")), mergeExamDrafts(rows(latest), rows(base.copy(subject = "")), rows(base)))
    }

    @Test fun missingAndEmptyDatesAreRebuiltWithoutLosingClearedSubjects() {
        val original = ExamSlotDraft(0, LocalTime.of(9,0), LocalTime.of(10,0), "数学", "", "", "")
        val blank = original.copy(subject = "")
        for (start in listOf(LocalDate.of(2026,6,8), LocalDate.of(2027,2,9))) {
            val days = listOf(0L,1L,3L,7L).map(start::plusDays)
            val initial = days.associateWith { listOf(original, blank.copy(slotIndex = 1)) }
            val restored = mergeExamDrafts(initial, mapOf(days[0] to listOf(blank),
                days[1] to emptyList(), start.minusMonths(6) to listOf(original)))
            assertEquals(initial.keys, restored.keys)
            assertEquals("", restored.getValue(start).first().subject)
            assertTrue(restored.values.all { it.size == 2 })
            assertEquals(initial.getValue(days[1]), restored.getValue(days[1]))
            assertEquals(initial, mergeExamDrafts(initial, emptyMap()))
        }
    }
}
