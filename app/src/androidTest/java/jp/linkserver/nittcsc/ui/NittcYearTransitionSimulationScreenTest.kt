package jp.linkserver.nittcsc.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** 年度切り替えシミュレーションの操作が、シミュレーション内だけで完結すること。 */
class NittcYearTransitionSimulationScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notices = context.getSharedPreferences(SKTJF_UPDATE_NOTICE_PREFERENCES, Context.MODE_PRIVATE)
    private lateinit var before: Map<String, *>
    private var exited = false

    @Before fun setUp() {
        NittcYearSimulationSession.end()
        before = notices.all.toMap()
        compose.setContent { MaterialTheme { NittcYearTransitionSimulationScreen(null) { exited = true } } }
        compose.waitForIdle()
    }

    @After fun tearDown() {
        // 実際の案内記録（先行配信の検出・進路確認の表示済み）は書き換えない。
        assertEquals(before, notices.all.toMap())
        NittcYearSimulationSession.end()
    }

    private fun click(text: String) {
        compose.onNode(hasText(text)).performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test fun deferringNewYearStaysInsideSimulationAndRestartResets() {
        compose.onNodeWithText(context.getString(jp.linkserver.nittcsc.R.string.year_simulation_banner)).assertExists()
        click("4月1日・新年度の所属が未設定")
        compose.onNodeWithText("2027年4月1日（2027年度）").assertExists()
        click("所属を設定")
        compose.onNodeWithText("2027年度の進路").assertExists()
        compose.onNodeWithText("保留").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("2027年度の進路").assertDoesNotExist()
        compose.onNode(hasText("2027年度の進路：保留")).performScrollTo().assertExists()
        // 保留中も所属の案内は残る。
        compose.onNode(hasText("2027年度の所属が未設定です")).performScrollTo().assertExists()
        click("最初からやり直す")
        compose.onNodeWithText("2027年度の進路：保留").assertDoesNotExist()
    }

    @Test fun advanceReleaseOpensTransitionAndSavesAffiliationInSimulation() {
        click("年度切り替え前の先行配信")
        // 通常の自動確認と同じ判定で、先行配信を受けた進路確認が開く。
        compose.onNodeWithText("2027年度の時間割が配信されました").assertExists()
        compose.onNodeWithText("進級").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("2027年度の所属").assertExists()
        compose.onNode(hasContentDescription("組")).performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription("2")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("保存").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("2027年度：1-2")).performScrollTo().assertExists()
        compose.onNode(hasText("2027年度の進路：進級")).performScrollTo().assertExists()
        compose.onNode(hasText("所属の案内は表示されません")).performScrollTo().assertExists()
        // 4月1日へ進めても、設定済みなので進路確認は出ない。
        click("4月1日")
        compose.onNodeWithText("2027年度の進路").assertDoesNotExist()
        compose.onNode(hasText("所属の案内は表示されません")).performScrollTo().assertExists()
    }

    @Test fun presetScenarioShowsNextYearOnlyFromJanuaryFirst() {
        click("1月1日・来年度を事前設定")
        click("前日")
        compose.onNodeWithText("2026年12月31日（2026年度）").assertExists()
        click(context.getString(jp.linkserver.nittcsc.R.string.nittc_settings_title))
        compose.onNodeWithText("来年度").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(jp.linkserver.nittcsc.R.string.nittc_next_year_unavailable)).assertExists()
        compose.onNodeWithText("キャンセル").performClick()
        compose.waitForIdle()
        click("翌日")
        click(context.getString(jp.linkserver.nittcsc.R.string.nittc_settings_title))
        compose.onNodeWithText("来年度").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("対象：2027年度").assertExists()
    }

    @Test fun exitEndsSimulation() {
        click("卒業済み")
        compose.onNode(hasText("所属の案内は表示されません")).performScrollTo().assertExists()
        assertNotNull(NittcYearSimulationSession.state)
        click("シミュレーションを終了")
        assertTrue(exited)
        assertNull(NittcYearSimulationSession.state)
    }
}
