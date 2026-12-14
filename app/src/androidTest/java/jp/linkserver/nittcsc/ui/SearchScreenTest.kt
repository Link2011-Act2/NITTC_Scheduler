package jp.linkserver.nittcsc.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import jp.linkserver.nittcsc.data.PlanEntity
import jp.linkserver.nittcsc.data.ResolvedLesson
import jp.linkserver.nittcsc.data.SettingsEntity
import jp.linkserver.nittcsc.data.TaskEntity
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.logic.CLASS_SLOTS
import jp.linkserver.nittcsc.ui.theme.AppTheme
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

class SearchScreenTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.now()

    private fun search(query: String, expected: String, excluded: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(query)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText(excluded).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test fun lessonListMatchesNumbersWithoutRebuildingLessons() {
        val calls = AtomicInteger()
        val state = SchedulerUiState(settings = SettingsEntity(termStart = today, termEnd = today))
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3) {
                LessonSearchScreen(
                    state, CLASS_SLOTS.take(2),
                    resolveLesson = { _, index ->
                        calls.incrementAndGet()
                        ResolvedLesson(if (index == 0) "英語Ⅰ" else "英語II", "山田")
                    },
                    dayTypeEntityForDate = { null },
                    changedLessonForDate = { _, _ -> null },
                    isLessonCancelled = { _, _ -> false },
                    onOpenDate = {}, onOpenLesson = { _, _ -> }, onBack = {}
                )
            }
        }
        compose.waitForIdle()
        val previewCalls = calls.get()
        compose.onNode(hasSetTextAction()).performTextReplacement("英語")
        compose.mainClock.advanceTimeBy(350)
        compose.waitUntil(5_000) { calls.get() >= previewCalls + 2 }
        compose.onNodeWithText("一覧").performClick()
        search("英語I", "英語Ⅰ", "英語II")
        val resolved = calls.get()
        assertEquals(previewCalls + 2, resolved)
        search("＂英語２＂ 山田", "英語II", "英語Ⅰ")
        compose.onNode(hasSetTextAction()).performTextReplacement("")
        compose.mainClock.advanceTimeBy(350)
        compose.onAllNodesWithText("英語II").assertCountEquals(0)
        search("\"英語1\"", "英語Ⅰ", "英語II")
        assertEquals(resolved, calls.get())
    }

    @Test fun taskAndPlanListUsesExactFieldsAndPartialTerms() {
        val task = TaskEntity(subject = "数学Ⅰ", title = "演習 提出", dueDate = today, createdDate = today)
        val plan = PlanEntity(subject = "数学10", title = "演習 面談", dueDate = today, createdDate = today)
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE) {
                TaskPlanCalendarScreen(
                    listOf(task), listOf(plan), false, dayTypeEntityForDate = { null },
                    onBack = {}, onOpenTask = {}, onOpenPlan = {}
                )
            }
        }
        compose.onNodeWithText("一覧").performClick()
        search("数学1", task.title, plan.title)
        search("\"演習 面談\" 数", plan.title, task.title)
        search("\"数学1\" \"演習 提出\"", task.title, plan.title)
    }
}
