package jp.linkserver.nittcsc.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.UsageModeEntity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NittcYearTransitionDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun graduationIsAnExplicitChoice() {
        var result: NittcYearOutcome? = null
        var dismissed = false
        compose.setContent { MaterialTheme {
            NittcYearTransitionDialog(2027, UsageModeEntity(mode = "NITTC"), emptyList(), emptyList(),
                { _, _, _, _, outcome -> result = outcome; true }, { _, _, _, _, _, _ -> false }, { dismissed = true })
        } }
        compose.onNodeWithText("卒業").performClick()
        compose.waitForIdle()
        assertEquals(NittcYearOutcome.GRADUATED, result)
        assertTrue(dismissed)
    }

    @Test fun deferralIsRecordedSeparately() {
        var result: NittcYearOutcome? = null
        compose.setContent { MaterialTheme {
            NittcYearTransitionDialog(2027, UsageModeEntity(mode = "NITTC"), emptyList(), emptyList(),
                { _, _, _, _, outcome -> result = outcome; true }, { _, _, _, _, _, _ -> false }, {})
        } }
        compose.onNodeWithText("保留").performClick()
        compose.waitForIdle()
        assertEquals(NittcYearOutcome.DEFERRED, result)
    }

    @Test fun promotionOpensYearAffiliationWithoutGuessingClass() {
        var saved: Pair<NittcYearOutcome, NittcProfileEntity>? = null
        val previous = NittcProfileEntity(2026, "UNDERGRADUATE", 1, "1-3", false, false)
        compose.setContent { MaterialTheme {
            NittcYearTransitionDialog(2027, UsageModeEntity(mode = "NITTC"), listOf(previous), emptyList(),
                { _, _, _, _, _ -> false }, { year, _, _, _, outcome, profile -> saved = outcome to profile; year == 2027 }, {})
        } }
        compose.onNodeWithText("進級").performClick()
        compose.waitForIdle()
        // 対象年度は確認のために表示し、学年・組は利用者が選ぶまで保存できない。
        compose.onNodeWithText("2027年度の所属").assertExists()
        compose.onNodeWithText("保存").assertIsNotEnabled()
        compose.onNode(hasContentDescription("組")).performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription("1")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("保存").performClick()
        compose.waitForIdle()
        assertEquals(NittcYearOutcome.PROMOTED to NittcProfileEntity(2027, "UNDERGRADUATE", 1, "1-1", false, false), saved)
    }

    @Test fun cancellingAffiliationReturnsToOutcomeChoice() {
        compose.setContent { MaterialTheme {
            NittcYearTransitionDialog(2027, UsageModeEntity(mode = "NITTC"), emptyList(), emptyList(),
                { _, _, _, _, _ -> false }, { _, _, _, _, _, _ -> false }, {})
        } }
        compose.onNodeWithText("留年").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("キャンセル").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("2027年度の進路").assertExists()
        compose.onNodeWithText("転科・転コース").assertExists()
    }
}
