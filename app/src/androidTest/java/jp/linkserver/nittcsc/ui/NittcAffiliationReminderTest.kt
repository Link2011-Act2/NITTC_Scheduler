package jp.linkserver.nittcsc.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NittcAffiliationReminderTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun missingYearOpensAffiliationSettings() {
        var opened = false
        compose.setContent { MaterialTheme { NittcAffiliationReminder(2027) { opened = true } } }
        compose.onNodeWithText(context.getString(R.string.nittc_year_missing, 2027)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.nittc_configure_affiliation)).performClick()
        compose.waitForIdle()
        assertTrue(opened)
    }
}
