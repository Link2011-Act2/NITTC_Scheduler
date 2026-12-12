package jp.linkserver.nittcsc.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import android.view.KeyEvent
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UsageModeEntity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class NittcConfigurationDialogTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val nittc = UsageModeEntity(mode = SchedulerUsageMode.NITTC.name)
    private val first = NittcProfileEntity(2026, "UNDERGRADUATE", 1, "1-3", false, false)

    private data class Saved(val expected: Map<Int, NittcProfileEntity?>, val mode: SchedulerUsageMode, val profiles: List<NittcProfileEntity>)

    private fun show(mode: UsageModeEntity?, profiles: List<NittcProfileEntity>, today: LocalDate, required: Boolean = false,
        announced: Boolean = false): () -> Saved? {
        var saved: Saved? = null
        compose.setContent { MaterialTheme {
            NittcConfigurationDialog(mode, profiles, today, { _, expected, selected, changed ->
                saved = Saved(expected, selected, changed); true
            }, {}, required = required, nextYearAnnounced = announced)
        } }
        return { saved }
    }

    private fun pickClass(number: String) {
        // 所属はホイールピッカーで選ぶ。組のホイールを開いて選択する（未選択時に見えているのは3組まで）。
        val wheel = compose.onNode(hasContentDescription("組"))
        wheel.performClick()
        compose.waitForIdle()
        if (number.toInt() > 3) {
            // 4組以降はホイールをゆっくり上へ送って見える位置まで動かしてから選ぶ。
            wheel.performTouchInput { swipe(center, center.copy(y = center.y - height * 0.4f), durationMillis = 800) }
            compose.waitForIdle()
        }
        compose.onNode(hasContentDescription(number)).performClick()
        compose.waitForIdle()
    }

    private fun systemBack() {
        // 実機の戻るキーと同じく、前面のウィンドウ（ダイアログ）へ送る。
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
    }

    private fun click(text: String) { compose.onNodeWithText(text).performClick(); compose.waitForIdle() }

    @Test fun classMustBeSelectedBeforeSavingSchoolMode() {
        val saved = show(null, emptyList(), LocalDate.of(2026, 6, 1))
        click("選択")
        click("鶴岡高専")
        compose.onNodeWithText("保存").assertIsNotEnabled()
        // 現在の所属は年度を選ばずに設定する。
        compose.onNodeWithText(context.getString(R.string.nittc_academic_year)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.nittc_current_affiliation)).assertExists()
        pickClass("2")
        click("保存")
        val result = requireNotNull(saved())
        assertEquals(SchedulerUsageMode.NITTC, result.mode)
        assertEquals(listOf(NittcProfileEntity(2026, "UNDERGRADUATE", 1, "1-2", false, false)), result.profiles)
        assertEquals(mapOf(2026 to null), result.expected)
    }

    @Test fun requiredChoiceCannotBeSkippedOrImplicitlyDefaulted() {
        val saved = show(null, emptyList(), LocalDate.of(2026, 6, 1), required = true)
        compose.onNodeWithText("保存").assertIsNotEnabled()
        compose.onNodeWithText("キャンセル").assertDoesNotExist()
        click("選択")
        click(context.getString(R.string.nittc_mode_generic))
        click("保存")
        assertEquals(SchedulerUsageMode.GENERIC, saved()?.mode)
        assertEquals(emptyList<NittcProfileEntity>(), saved()?.profiles)
    }

    @Test fun pastClassesCanBeEditedAndAddedWithoutTouchingCurrent() {
        // 4月1日を過ぎ、旧年度の所属が自動的に過去のクラスへ移った状態。
        val saved = show(nittc, listOf(first), LocalDate.of(2027, 4, 1))
        compose.onNodeWithText(context.getString(R.string.nittc_year_missing, 2027)).assertExists()
        click("過去のクラス")
        compose.onNodeWithText("2026年度").assertExists()
        compose.onNodeWithText("1-3").assertExists()
        click("2026年度")
        compose.onNodeWithText("過去のクラスを編集").assertExists()
        pickClass("2")
        click("完了")
        compose.onNodeWithText("1-2").assertExists()
        click("過去のクラスを追加")
        compose.onNodeWithText("完了").assertIsNotEnabled()
        click("選択")
        // 現在の年度と登録済みの年度は選べない。
        compose.onNodeWithText("2027年度").assertDoesNotExist()
        compose.onNodeWithText("2026年度").assertDoesNotExist()
        click("2025年度")
        pickClass("3")
        click("完了")
        compose.onNodeWithText("2025年度").assertExists()
        click("戻る")
        // 現在の所属が未設定でも、利用中なら過去のクラスだけを保存できる。
        compose.onNodeWithText("保存").assertIsEnabled()
        click("保存")
        val result = requireNotNull(saved())
        assertEquals(listOf(
            NittcProfileEntity(2025, "UNDERGRADUATE", 1, "1-3", false, false),
            NittcProfileEntity(2026, "UNDERGRADUATE", 1, "1-2", false, false)
        ), result.profiles)
        assertEquals(mapOf(2025 to null, 2026 to first), result.expected)
    }

    @Test fun nextYearIsGreyedOutBeforeJanuaryFirst() {
        val saved = show(nittc, listOf(first), LocalDate.of(2026, 12, 31))
        // 1月1日より前で先行配信もなければ、来年度はグレー表示のまま押せて、理由を案内する。
        compose.onNodeWithText("過去のクラス").assertExists()
        compose.onNodeWithText(context.getString(R.string.nittc_next_year_unavailable)).assertDoesNotExist()
        click("来年度")
        compose.onNodeWithText(context.getString(R.string.nittc_next_year_unavailable)).assertExists()
        compose.onNodeWithText(context.getString(R.string.nittc_next_year_affiliation)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.nittc_current_affiliation)).assertExists()
        click("キャンセル")
        assertNull(saved())
    }

    @Test fun presetNextYearOpensBeforeJanuary() {
        // 来年度の所属を設定済みなら、1月1日より前でも通常どおり開ける。
        show(nittc, listOf(first, NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2M", false, false)), LocalDate.of(2026, 12, 31))
        click("来年度")
        compose.onNodeWithText(context.getString(R.string.nittc_next_year_affiliation)).assertExists()
        compose.onNodeWithText(context.getString(R.string.nittc_next_year_unavailable)).assertDoesNotExist()
    }

    @Test fun pagesRoundTripWithSystemBackAndBackButton() {
        val past = NittcProfileEntity(2025, "UNDERGRADUATE", 1, "1-1", false, false)
        show(nittc, listOf(past, first), LocalDate.of(2027, 2, 1))
        // 過去のクラス一覧 ↔ メイン（システムの戻る・画面内の戻る）
        click("過去のクラス")
        compose.onNodeWithText("2025年度").assertExists()
        systemBack()
        compose.onNodeWithText(context.getString(R.string.nittc_current_affiliation)).assertExists()
        click("過去のクラス")
        click("戻る")
        compose.onNodeWithText(context.getString(R.string.nittc_current_affiliation)).assertExists()
        // 過去のクラスの追加・編集 ↔ 一覧
        click("過去のクラス")
        click("2025年度")
        compose.onNodeWithText("過去のクラスを編集").assertExists()
        systemBack()
        compose.onNodeWithText("過去のクラスを追加").assertExists()
        click("過去のクラスを追加")
        compose.onNodeWithText("完了").assertIsNotEnabled()
        click("戻る")
        compose.onNodeWithText("2025年度").assertExists()
        click("戻る")
        // 来年度 ↔ メイン
        click("来年度")
        compose.onNodeWithText(context.getString(R.string.nittc_next_year_affiliation)).assertExists()
        systemBack()
        compose.onNodeWithText(context.getString(R.string.nittc_current_affiliation)).assertExists()
        click("来年度")
        click("戻る")
        compose.onNodeWithText(context.getString(R.string.nittc_current_affiliation)).assertExists()
        // タイトルとボタンも本文と一緒に戻る。
        compose.onNodeWithText("学校とクラス").assertExists()
        compose.onNodeWithText("保存").assertExists()
        compose.onNodeWithText("戻る").assertDoesNotExist()
    }

    @Test fun systemBackOnMainClosesDialog() {
        var dismissed = false
        compose.setContent { MaterialTheme {
            NittcConfigurationDialog(nittc, listOf(first), LocalDate.of(2026, 6, 1), { _, _, _, _ -> true }, { dismissed = true })
        } }
        systemBack()
        assertTrue(dismissed)
    }

    @Test fun scrollingWheelSelectsFourthClass() {
        val saved = show(nittc, emptyList(), LocalDate.of(2026, 6, 1))
        pickClass("4")
        click("保存")
        assertEquals(listOf(NittcProfileEntity(2026, "UNDERGRADUATE", 1, "1-4", false, false)), saved()?.profiles)
    }

    @Test fun advanceReleaseOpensNextYearBeforeJanuary() {
        show(nittc, listOf(first), LocalDate.of(2026, 12, 31), announced = true)
        click("来年度")
        compose.onNodeWithText(context.getString(R.string.nittc_next_year_affiliation)).assertExists()
        compose.onNodeWithText("対象：2027年度").assertExists()
    }

    @Test fun nextYearIsSavedIndependentlyOfCurrent() {
        val saved = show(nittc, listOf(first), LocalDate.of(2027, 1, 1))
        click("来年度")
        compose.onNodeWithText("対象：2027年度").assertExists()
        // 対象年度は表示するだけで選ばせない。
        compose.onNodeWithText(context.getString(R.string.nittc_academic_year)).assertDoesNotExist()
        compose.onNodeWithText("完了").assertIsNotEnabled()
        pickClass("3")
        click("完了")
        click("保存")
        val result = requireNotNull(saved())
        assertEquals(listOf(NittcProfileEntity(2027, "UNDERGRADUATE", 1, "1-3", false, false)), result.profiles)
        assertEquals(mapOf(2027 to null), result.expected)
    }

    @Test fun backFromSubPageDiscardsUnfinishedEdit() {
        val saved = show(nittc, listOf(first), LocalDate.of(2027, 2, 1))
        click("来年度")
        pickClass("1")
        click("戻る")
        compose.onNodeWithText(context.getString(R.string.nittc_current_affiliation)).assertExists()
        click("保存")
        assertEquals(emptyList<NittcProfileEntity>(), saved()?.profiles)
    }
}
