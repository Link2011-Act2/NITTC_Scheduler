package jp.linkserver.nittcsc.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import android.view.KeyEvent
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.UsageModeEntity
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NittcYearTransitionDialogTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val previous = NittcProfileEntity(2026, "UNDERGRADUATE", 2, "2E", true, true)
    private val profiles = mutableStateOf(listOf(previous))
    private var recorded: NittcYearOutcome? = null
    private var saved: NittcProfileEntity? = null
    private var dismissed = false

    private fun show(complete: suspend () -> Boolean = { true }) {
        compose.setContent { MaterialTheme {
            NittcYearTransitionDialog(2027, UsageModeEntity(mode = "NITTC"), profiles.value, emptyList(),
                { _, _, _, _, outcome -> recorded = outcome; true },
                { _, _, _, _, _, profile -> saved = profile; complete() }, { dismissed = true })
        } }
    }

    private fun click(label: String) {
        compose.onNodeWithText(label).performClick()
        compose.waitForIdle()
    }

    private fun pick(label: String, value: String) {
        compose.onNodeWithContentDescription(label).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(value).performClick()
        compose.waitForIdle()
    }

    @Test fun firstYearMustSelectACourseBeforeSaving() {
        profiles.value = listOf(previous.copy(grade = 1, classId = "1-4"))
        show()
        compose.onNodeWithText(context.getString(R.string.nittc_year_affiliation_title, 2027)).assertExists()
        compose.onNode(hasContentDescription("学年") and hasStateDescription("2年")).assertExists()
        compose.onNodeWithText("進級").assertDoesNotExist()
        compose.onNodeWithText("保存").assertIsNotEnabled()
        pick("コース", "I")
        click("保存")
        assertEquals(previous.copy(academicYear = 2027, classId = "2I"), saved)
        assertTrue(dismissed)
    }

    @Test fun savedYearTakesPriorityAndPickerExpansionKeepsWindowSize() {
        val stored = previous.copy(academicYear = 2027, grade = 4, classId = "4B", isDd = false)
        profiles.value = listOf(previous, stored)
        show()
        val window = compose.onNode(isDialog())
        val bounds = window.getUnclippedBoundsInRoot()
        compose.onNode(hasContentDescription("コース") and hasStateDescription("4B")).performClick()
        compose.waitForIdle()
        assertEquals(bounds, window.getUnclippedBoundsInRoot())
        compose.onNodeWithContentDescription("B").performClick()
        compose.waitForIdle()
        assertEquals(bounds, window.getUnclippedBoundsInRoot())
        click("保存")
        assertEquals(stored, saved)
    }

    @Test fun editingSurvivesRecompositionAndCanBeRetriedAfterFailure() {
        var attempts = 0
        show { ++attempts > 1 }
        compose.onNode(hasContentDescription("コース") and hasStateDescription("3E")).assertExists()
        pick("学年", "2年")
        pick("コース", "I")
        compose.runOnIdle { profiles.value = listOf(previous.copy(grade = 3, classId = "3M")) }
        click("保存")
        assertFalse(dismissed)
        assertEquals(previous.copy(academicYear = 2027, classId = "2I"), saved)
        click("保存")
        assertEquals(2, attempts)
        assertTrue(dismissed)
    }

    @Test fun graduationIsAnExplicitAlternativeToSavingFifthYear() {
        profiles.value = listOf(previous.copy(grade = 5, classId = "5B"))
        show()
        compose.onNode(hasContentDescription("コース") and hasStateDescription("5B")).assertExists()
        compose.onNodeWithText("保存").assertIsEnabled()
        assertNull(recorded)
        click("卒業")
        assertEquals(NittcYearOutcome.GRADUATED, recorded)
        assertNull(saved)
        assertTrue(dismissed)
    }

    @Test fun laterOnlyRecordsDeferral() {
        show()
        compose.onNodeWithText("卒業").assertDoesNotExist()
        click("後で")
        assertEquals(NittcYearOutcome.DEFERRED, recorded)
        assertNull(saved)
        assertTrue(dismissed)
    }

    @Test fun backDismissesWithoutRecordingOrSaving() {
        show()
        compose.onNodeWithText(context.getString(R.string.nittc_year_affiliation_title, 2027)).assertExists()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        assertTrue(dismissed)
        assertNull(recorded)
        assertNull(saved)
    }

    @Test fun actionsAreDisabledDuringSave() {
        profiles.value = listOf(previous.copy(grade = 5, classId = "5B"))
        val gate = CompletableDeferred<Boolean>()
        show { gate.await() }
        click("保存")
        compose.onNodeWithText("保存").assertIsNotEnabled()
        compose.onNodeWithText("後で").assertIsNotEnabled()
        compose.onNodeWithText("卒業").assertIsNotEnabled()
        gate.complete(true)
        compose.waitForIdle()
        assertTrue(dismissed)
        assertNull(recorded)
    }
}
