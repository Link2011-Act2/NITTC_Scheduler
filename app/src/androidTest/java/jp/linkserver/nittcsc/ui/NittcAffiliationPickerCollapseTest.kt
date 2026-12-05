package jp.linkserver.nittcsc.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.logic.NittcAffiliationSelection
import jp.linkserver.nittcsc.ui.components.NittcAffiliationPicker
import jp.linkserver.nittcsc.ui.components.collapseAffiliationPickersOnOutsideTap
import jp.linkserver.nittcsc.ui.components.rememberAffiliationPickerCollapseState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NittcAffiliationPickerCollapseTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var selection by mutableStateOf(NittcAffiliationSelection.fromProfile(1, "1-3"))
    private var buttonClicks by mutableIntStateOf(0)
    private var checked by mutableStateOf(false)

    private fun setContent() = compose.setContent {
        MaterialTheme {
            val state = rememberAffiliationPickerCollapseState()
            Column(Modifier.fillMaxWidth().collapseAffiliationPickersOnOutsideTap(state)
                .verticalScroll(rememberScrollState())) {
                NittcAffiliationPicker(selection, { selection = it }, enabled = true, collapseState = state)
                Box(Modifier.fillMaxWidth().height(160.dp).testTag("blank"))
                Button(onClick = { buttonClicks++ }, modifier = Modifier.testTag("button")) { Text("button") }
                Checkbox(checked, { checked = it }, modifier = Modifier.testTag("checkbox"))
                Box(Modifier.fillMaxWidth().height(800.dp))
            }
        }
    }

    private val gradeOption get() = hasContentDescription(context.getString(R.string.nittc_grade_value, 3))
    private val classOption get() = hasContentDescription("4")
    private fun expanded(matcher: androidx.compose.ui.test.SemanticsMatcher) =
        compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun expandBoth() {
        compose.onNode(hasContentDescription(context.getString(R.string.nittc_grade))).performClick()
        compose.onNode(hasContentDescription(context.getString(R.string.nittc_class_group))).performClick()
        compose.waitForIdle()
        assertTrue(expanded(gradeOption) && expanded(classOption))
    }

    @Test fun tappingBlankAreaCollapsesBothPickersWithoutChangingSelection() {
        setContent()
        expandBoth()
        compose.onNodeWithTag("blank").performTouchInput { click() }
        compose.waitForIdle()
        assertTrue(!expanded(gradeOption) && !expanded(classOption))
        assertEquals("1-3", selection.classId)
    }

    @Test fun controlsAndScrollingDoNotCollapsePickers() {
        setContent()
        expandBoth()
        compose.onNodeWithTag("button").performClick()
        compose.onNodeWithTag("checkbox").performClick()
        compose.onNodeWithTag("blank").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertEquals(1, buttonClicks)
        assertTrue(checked)
        assertTrue(expanded(gradeOption) && expanded(classOption))
        assertEquals("1-3", selection.classId)
    }
}
