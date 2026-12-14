package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.sktjf.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SktjfMergeDisplayTest {
    private val day = LocalDate.of(2026, 10, 1)
    private val snapshot = SktjfApplySnapshot(null, null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    private val lesson = SktjfLesson("a", 1, 2, SktjfCycle.A, "数学", listOf("佐藤"), emptyList(),
        SktjfConditions(emptySet(), emptySet()), SktjfLessonKind.NORMAL, null, emptyList())
    private val doc = SktjfDocument(2026, "F", day, day, "3I", "2026.F.1", emptyList(), emptyList(),
        listOf(SktjfSlot(1, 2, SktjfSlotState.PRESENT, false, emptyList())), listOf(lesson), emptyList())

    @Test fun electiveChoicesAndRemainingWeekMatchResolvedLessons() {
        val second = lesson.copy(id = "b", subject = "英語")
        val incoming = doc.copy(lessons = listOf(lesson, second))
        val group = SktjfSelectionGroup("g", 1, 2, listOf("a", "b"), emptyList())
        val local = SktjfLocalLesson("base:71:WEEKLY", null, lesson.content().copy(cycle = SktjfCycle.WEEKLY, subject = "手入力"))
        val plan = SktjfLessonMergePlan.create(null, SktjfLocalTimetable(2026, "F", "3I", listOf(local)), incoming)
        val calendar = SktjfCalendarMergePlan.create(null, SktjfLocalCalendar(2026, "F", "3I", emptyMap()), incoming)
        val prepared = SktjfV2MergePreparation.Ready(SktjfV2Candidate(incoming, emptyMap(), emptyMap()), plan, calendar)
        val preview = SktjfV2ApplyPreview(snapshot, prepared, selectionGroups = listOf(group),
            hasExplicitSelectionGroups = true, selectionChoices = mapOf("g" to "b")).forReview()
        val slot = preview.mergeSlots().single()
        assertEquals(listOf(local.content), slot.current.map { it.content })
        assertEquals("英語", slot.incoming.single { it.elective == true }.content.subject)
        assertEquals(setOf("a", "b"), slot.ids.toSet())
        for (choice in SktjfConflictChoice.entries) {
            val choices = slot.ids.associateWith { choice }
            val result = plan.resolve(choices, listOf(group))
            val shown = if (slot.adopts(choices)) slot.incoming else slot.current
            assertEquals(result.lessons.map { it.content }.toSet(), shown.map { it.content }.toSet())
        }
    }

    @Test fun filteredAttributesAreOnlyRestoredForTheReviewedLesson() {
        val filtered = lesson.copy(conditions = SktjfConditions(setOf("DD"), setOf("INTERNATIONAL")))
        val source = doc.copy(lessons = listOf(filtered, lesson.copy(id = "excluded")))
        val update = SktjfLessonReview("a", 1, 2, lesson.cycle, null, lesson.content(), SktjfLessonReviewStatus.AUTOMATIC)
        val manual = lesson.content().copy(cycle = SktjfCycle.B, subject = "物理")
        val fixed = SktjfLessonReview(null, 1, 2, manual.cycle, manual, null, SktjfLessonReviewStatus.PROTECTED)
        val preview = SktjfApplyPreview(doc, snapshot, emptyList(), emptyList(), lessonReview = listOf(update, fixed))
        val slot = preview.mergeSlots(source).single()
        assertEquals(listOf("a"), slot.ids)
        assertEquals(listOf(manual), slot.current.map { it.content })
        assertEquals(listOf(filtered.content(), manual), slot.incoming.map { it.content })
        assertEquals(lesson.content(), preview.lessonReview.first().incoming)
        assertEquals(SktjfLessonReviewStatus.PROTECTED, slot.marker(mapOf("a" to SktjfConflictChoice.KEEP_LOCAL)))
        assertEquals(SktjfLessonReviewStatus.AUTOMATIC, slot.marker(mapOf("a" to SktjfConflictChoice.APPLY_INCOMING)))
    }
}
