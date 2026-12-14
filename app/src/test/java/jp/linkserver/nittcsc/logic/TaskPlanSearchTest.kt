package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.PlanEntity
import jp.linkserver.nittcsc.data.TaskEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TaskPlanSearchTest {
    private val date = LocalDate.of(2026, 7, 13)

    @Test fun repeatedQueriesReuseOnlyTheCurrentListAndPreserveOrder() = runBlocking {
        val task = TaskEntity(subject = "情報Ⅲ", title = "レポート", dueDate = date, createdDate = date)
        val items = listOf(task.copy(id = 2), task.copy(id = 1), task.copy(id = 3, subject = "英語"))
        var conversions = 0
        val index = TaskPlanSearchIndex(items) { conversions++; it.searchText() }
        assertEquals(items, index.search(emptyList()))
        assertEquals(0, conversions)
        index.prepare()
        for (query in listOf("レ", "レポート 情報III", "\"情報3\" レ", "課題", "月曜", "予定", "英語")) {
            val tokens = tokenizeSearchQuery(query)
            assertEquals(items.filter { it.matchesTaskPlanSearch(tokens) }, index.search(tokens))
        }
        assertEquals(items.size, conversions)
        val updated = TaskPlanSearchIndex(listOf(task.copy(subject = "数学")), TaskEntity::searchText)
        assertTrue(updated.search(tokenizeSearchQuery("情報")).isEmpty())
        val plan = PlanEntity(subject = "数学", title = "面談", dueDate = date, createdDate = date)
        val plans = TaskPlanSearchIndex(listOf(plan), PlanEntity::searchText)
        assertEquals(listOf(plan), plans.search(tokenizeSearchQuery("予定 面談")))
        assertTrue(plans.search(tokenizeSearchQuery("\"予定 面談\"")).isEmpty())
        assertTrue(plans.search(tokenizeSearchQuery("\"面\"")).isEmpty())
        assertEquals(listOf(plan), plans.search(tokenizeSearchQuery("＂面談＂ \"数学\"")))
    }

    @Test fun subjectSearchFindsEitherRomanRepresentation() {
        val task = TaskEntity(subject = "数学Ⅳ", title = "課題", dueDate = date, createdDate = date)
        assertTrue(task.matchesTaskPlanSearch(tokenizeSearchQuery("数学IV")))
        assertTrue(task.copy(subject = "英語II").matchesTaskPlanSearch(tokenizeSearchQuery("英語Ⅱ")))
    }

    @Test
    fun tokenizerNormalizesWidthCaseAndSeparators() {
        val tokens = tokenizeSearchQuery(" 英語Ｉ　ＹＡＭＡＤＡ・先生 ").map { it.text }

        assertTrue(tokens.contains("英語i"))
        assertTrue(tokens.contains("yamada先生"))
    }

    @Test
    fun taskMatchesSubjectTeacherDateAndTime() {
        val task = TaskEntity(
            subject = "英語I",
            teacher = "山田",
            title = "レポート提出",
            description = "研究室前の箱へ提出",
            dueDate = date,
            dueHour = 17,
            dueMinute = 30,
            createdDate = LocalDate.of(2026, 7, 10)
        )

        assertTrue(task.matchesTaskPlanSearch(tokenizeSearchQuery("英語 山田")))
        assertTrue(task.matchesTaskPlanSearch(tokenizeSearchQuery("月曜 17:30")))
        assertTrue(task.matchesTaskPlanSearch(tokenizeSearchQuery("2026/07/13 提出")))
        assertTrue(task.matchesTaskPlanSearch(tokenizeSearchQuery("\"英語1\" 山田 07/13 17:3")))
        assertTrue(task.matchesTaskPlanSearch(tokenizeSearchQuery("\"月\" \"2026/07/13\" \"17:30\"")))
        assertTrue(task.matchesTaskPlanSearch(tokenizeSearchQuery("\"月曜日\" \"17時30分\"")))
        assertFalse(task.matchesTaskPlanSearch(tokenizeSearchQuery("\"レポート\"")))
        assertFalse(task.matchesTaskPlanSearch(tokenizeSearchQuery("\"英語I\" \"17:3\"")))
        assertFalse(task.matchesTaskPlanSearch(tokenizeSearchQuery("英語II")))
        assertFalse(task.matchesTaskPlanSearch(tokenizeSearchQuery("数学")))
    }

    @Test
    fun taskAndPlanTypeCanBeSearched() {
        val task = TaskEntity(
            subject = "国語",
            title = "作文",
            dueDate = date,
            createdDate = date
        )
        val plan = PlanEntity(
            subject = "国語",
            title = "面談",
            dueDate = date,
            createdDate = date
        )

        assertTrue(task.matchesTaskPlanSearch(tokenizeSearchQuery("課題")))
        assertFalse(task.matchesTaskPlanSearch(tokenizeSearchQuery("予定")))
        assertTrue(plan.matchesTaskPlanSearch(tokenizeSearchQuery("予定")))
    }
}
