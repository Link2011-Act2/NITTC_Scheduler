package jp.linkserver.nittcsc.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** 学期タイムラインの選択・スクロールの分離と、縦方向の位置が動かないことをM3E・M3の両方で確認する。 */
@RunWith(Parameterized::class)
class SktjfTermTimelineTest(private val designMode: UiDesignMode) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun modes() = listOf(UiDesignMode.MATERIAL_3_EXPRESSIVE, UiDesignMode.MATERIAL_3)
    }

    @get:Rule val compose = createComposeRule()

    private fun s(year: Int) = SchoolTermRef(year, TimetableTerm.FIRST)
    private fun f(year: Int) = SchoolTermRef(year, TimetableTerm.SECOND)

    // 次年度の先行配信：実際の現在は2026年度後期、2027年度前期が推奨。
    private val terms = (2018..2026).flatMap { listOf(s(it), f(it)) } + s(2027)
    private val selections = mutableListOf<SchoolTermRef>()

    private fun show(): () -> SchoolTermRef? {
        var selected by mutableStateOf<SchoolTermRef?>(s(2027))
        compose.setContent {
            AppTheme(uiDesignMode = designMode, darkTheme = false, dynamicColor = false) {
                SktjfTermTimeline(terms, recommended = s(2027), actualCurrentYear = 2026, selected = selected,
                    onSelect = { selections += it; selected = it }, enabled = true,
                    modifier = Modifier.width(320.dp).testTag("timeline"))
            }
        }
        compose.waitForIdle()
        return { selected }
    }

    private fun bottomOf(description: String) =
        compose.onNodeWithContentDescription(description).getUnclippedBoundsInRoot().bottom

    @Test fun initialStateSelectsRecommendedTerm() {
        show()
        compose.onNodeWithContentDescription("2027年度 前期").assertIsSelected()
        compose.onNodeWithContentDescription("2026年度 後期").assertIsNotSelected()
    }

    @Test fun scrollingNeverChangesSelectionOrBaseline() {
        val selected = show()
        val baseline = bottomOf("2027年度 前期")
        repeat(2) {
            compose.onNodeWithTag("timeline").performTouchInput { swipeRight() }
            compose.waitForIdle()
            compose.onNodeWithTag("timeline").performTouchInput { swipeLeft() }
            compose.waitForIdle()
        }
        // 古い側の端まで戻しても選択は変わらない。最後に最新側へ戻して位置を比べる。
        compose.onNodeWithTag("timeline").performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertEquals(s(2027), selected())
        compose.onNodeWithTag("timeline").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("2027年度 前期").assertIsSelected()
        assertTrue(selections.isEmpty())
        // 下端そろえのため、形状が変わっても下端は動かない。
        assertEquals(baseline.value, bottomOf("2026年度 後期").value, 1f)
    }

    @Test fun tappingCompactTermSelectsWithoutVerticalJump() {
        val selected = show()
        val bottom = bottomOf("2026年度 後期")
        compose.onNodeWithContentDescription("2026年度 後期").performClick()
        compose.waitForIdle()
        assertEquals(f(2026), selected())
        assertEquals(listOf(f(2026)), selections)
        compose.onNodeWithContentDescription("2026年度 後期").assertIsSelected()
        assertEquals(bottom.value, bottomOf("2026年度 後期").value, 1f)
        assertEquals(bottom.value, bottomOf("2027年度 前期").value, 1f)
    }
}
