package jp.linkserver.nittcsc.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.TaskEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class LessonTaskLinkTest {
    @get:Rule val compose = createComposeRule()

    @Test fun romanNumeralChangeKeepsTheLessonLink() {
        var saved: TaskEntity? = null
        val date = LocalDate.of(2026, 4, 6)
        val draft = TaskEntity(lessonId = 71, subject = "英語II", title = "課題", dueDate = date, createdDate = date)
        compose.setContent { MaterialTheme { AddTaskScreen(task = draft, autoResolveInitialSubject = false,
            onSave = { saved = it }, onBack = {}) } }
        compose.onNodeWithText("英語II").performTextReplacement("英語Ⅱ")
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle { assertEquals(71L, saved?.lessonId) }
    }

    @Test fun submissionUrlCanBeCorrectedAndRemoved() {
        var saved: TaskEntity? = null
        val date = LocalDate.of(2026, 4, 6)
        val draft = TaskEntity(subject = "数学", title = "課題", dueDate = date, createdDate = date)
        compose.setContent { MaterialTheme { AddTaskScreen(task = draft, onSave = { saved = it }, onBack = {}) } }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val field = compose.onNodeWithText(context.getString(R.string.submission_url))
        field.performScrollTo().performTextReplacement("file:///private")
        compose.onNodeWithText("保存").assertIsNotEnabled()
        field.performTextReplacement(" https://example.edu/?x=%20#fine ")
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle { assertEquals("https://example.edu/?x=%20#fine", saved?.submissionUrl) }
        field.performTextReplacement("")
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle { assertNull(saved!!.submissionUrl) }
    }

    @Test fun duplicateUsesCurrentDraftWithoutSavingTheSource() {
        var duplicate: TaskEntity? = null
        val date = LocalDate.of(2026, 4, 6)
        val original = TaskEntity(id = 17, subject = "数学", title = "課題", dueDate = date, createdDate = date)
        compose.setContent { MaterialTheme { AddTaskScreen(task = original, onDuplicate = { duplicate = it },
            onSave = { error("複製で元の課題が更新された") }, onBack = {}) } }
        compose.onNodeWithText("課題", substring = false).performTextReplacement("変更中")
        compose.onNodeWithText("複製").performClick()
        compose.runOnIdle {
            assertEquals("変更中", duplicate?.title)
            assertEquals("課題", original.title)
        }
    }

    @Test fun selectingAnotherSubjectRemovesTheLessonLink() {
        var saved: TaskEntity? = null
        val date = LocalDate.of(2026, 4, 6)
        val draft = TaskEntity(lessonId = 71, subject = "英語II", title = "課題", dueDate = date, createdDate = date)
        compose.setContent { MaterialTheme { AddTaskScreen(task = draft, autoResolveInitialSubject = false,
            onSave = { saved = it }, onBack = {}) } }
        compose.onNodeWithText("英語II").performTextReplacement("数学I")
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle { assertEquals("数学I", saved?.subject); assertNull(saved?.lessonId) }
    }
}
