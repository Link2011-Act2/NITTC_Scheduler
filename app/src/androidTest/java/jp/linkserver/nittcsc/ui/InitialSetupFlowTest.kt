package jp.linkserver.nittcsc.ui

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.AppDatabase
import jp.linkserver.nittcsc.data.SchedulerRepository
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.data.UiDesignPreferences
import jp.linkserver.nittcsc.logic.currentSchoolTerm
import jp.linkserver.nittcsc.ui.theme.AppTheme
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.util.UUID

/** 標準のM3Eと、明示的に選んだ通常M3の両方で同じ手順を確認する。 */
@RunWith(Parameterized::class)
class InitialSetupFlowTest(private val designMode: UiDesignMode) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun modes() = listOf(UiDesignMode.MATERIAL_3_EXPRESSIVE, UiDesignMode.MATERIAL_3)
    }

    @get:Rule val compose = createComposeRule()

    private class Fixture(val context: Context, val db: AppDatabase, val repository: SchedulerRepository,
        val prefs: android.content.SharedPreferences)

    private fun withFixture(prepare: suspend (SchedulerRepository, AppDatabase) -> Unit = { _, _ -> }, test: (Fixture) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repository = SchedulerRepository(db, UiDesignPreferences(context))
        runBlocking { repository.initialize(); prepare(repository, db) }
        val prefsName = "setup-test-${UUID.randomUUID()}"
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val store = ViewModelStore()
        lateinit var model: SchedulerViewModel
        compose.runOnIdle { model = SchedulerViewModel(repository); store.put("model", model) }
        compose.setContent {
            AppTheme(uiDesignMode = designMode, darkTheme = false, dynamicColor = false) {
                val state by model.uiState.collectAsState()
                if (state.initialized && state.settings?.initialSetupCompleted == false) {
                    InitialSetupScreen(model, state, onFinished = {}, noticePreferences = prefs)
                } else if (state.initialized) Text("setup-finished")
            }
        }
        try { test(Fixture(context, db, repository, prefs)) }
        finally { compose.runOnIdle { store.clear() }; db.close(); context.deleteSharedPreferences(prefsName) }
    }

    private fun waitForText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun newInstallStartsWithSchoolChoice() = withFixture { fixture ->
        assertFalse(runBlocking { fixture.db.schedulerDao().getSettings() }!!.initialSetupCompleted)
        waitForText(fixture.context.getString(R.string.setup_school_title))
        compose.onNodeWithText(fixture.context.getString(R.string.setup_restore)).assertExists()
        // 学校はカードを押して直接選ぶため、確定用の「次へ」は表示しない。
        assertTrue(compose.onAllNodesWithText(fixture.context.getString(R.string.setup_next)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun schoolCardsAdvanceOnceAndCanBeChosenAgainAfterBack() = withFixture { fixture ->
        fun text(id: Int) = fixture.context.getString(id)
        waitForText(text(R.string.setup_school_nittc))
        // 画面が切り替わる前に連続で押しても、所属の画面へ一度だけ進む。
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(text(R.string.setup_school_nittc)).performClick()
        compose.onNodeWithText(text(R.string.setup_school_nittc)).performClick()
        compose.mainClock.autoAdvance = true
        waitForText(text(R.string.setup_affiliation_title))
        compose.onNodeWithText(text(R.string.setup_progress).format(2, 3)).assertExists()
        assertTrue(compose.onAllNodesWithText(text(R.string.setup_auto_fill_title)).fetchSemanticsNodes().isEmpty())
        // 戻って別の学校を選び直せる。学校を選んだだけでは完了にならない。
        compose.onNodeWithText(text(R.string.setup_back)).performClick()
        waitForText(text(R.string.setup_school_title))
        compose.onNodeWithText(text(R.string.setup_school_other)).performClick()
        waitForText(text(R.string.setup_patterns_title))
        compose.onNodeWithText(text(R.string.setup_progress).format(2, 5)).assertExists()
        assertFalse(runBlocking { fixture.db.schedulerDao().getSettings() }!!.initialSetupCompleted)
    }

    /** 表示中（切り取られていない）のテキストの上端。 */
    private fun visibleTops(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true)
        .fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.height > 0f }.map { it.top }

    /** 操作から1フレームずつ進め、遷移元・遷移先の基準テキストが縦に動かないことを確かめる。 */
    private fun assertHorizontalOnly(fromAnchor: String, toAnchor: String, expectedTop: Float, action: () -> Unit) {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        action()
        repeat(40) { frame ->
            (visibleTops(fromAnchor) + visibleTops(toAnchor)).forEach {
                assertEquals("frame $frame", expectedTop, it, 1f)
            }
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.autoAdvance = true
        waitForText(toAnchor)
    }

    // 下部の操作ボタンの高さが変わる遷移でも、ページは横にだけ動く（縦にずれない）。
    @Test fun stepTransitionsDoNotMovePagesVertically() = withFixture { fixture ->
        fun text(id: Int) = fixture.context.getString(id)
        val school = text(R.string.setup_school_title)
        val affiliation = text(R.string.setup_affiliation_title)
        waitForText(school)
        compose.waitForIdle()
        val titleTop = visibleTops(school).single()
        assertHorizontalOnly(school, affiliation, titleTop) { compose.onNodeWithText(text(R.string.setup_school_nittc)).performClick() }
        assertHorizontalOnly(affiliation, school, titleTop) { compose.onNodeWithText(text(R.string.setup_back)).performClick() }
        assertHorizontalOnly(school, affiliation, titleTop) { compose.onNodeWithText(text(R.string.setup_school_nittc)).performClick() }
        compose.onNode(hasContentDescription(text(R.string.nittc_class_group))).performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription("3")).performClick()
        assertHorizontalOnly(affiliation, text(R.string.setup_auto_fill_title), titleTop) {
            compose.onNodeWithText(text(R.string.setup_next)).performClick()
        }
    }

    // スクロールしたページから進んでも、退出中のページはスクロール位置を保ったまま去る。
    @Test fun scrolledPageKeepsPositionWhileLeaving() = withFixture { fixture ->
        fun text(id: Int) = fixture.context.getString(id)
        waitForText(text(R.string.setup_school_other))
        compose.onNodeWithText(text(R.string.setup_school_other)).performClick()
        waitForText(text(R.string.setup_patterns_title))
        compose.onNodeWithText(text(R.string.setup_next)).performClick()
        waitForText(text(R.string.setup_regular_title))
        val bottomText = text(R.string.setup_arrival_description)
        compose.onNodeWithText(bottomText).performScrollTo()
        compose.waitForIdle()
        val scrolledTop = visibleTops(bottomText).single()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(text(R.string.setup_next)).performClick()
        repeat(6) { frame ->
            // 退出中もスクロール位置のまま見えている（先頭へ戻ると画面外へ消える）。
            val tops = visibleTops(bottomText)
            assertTrue("frame $frame", tops.isNotEmpty())
            tops.forEach { assertEquals("frame $frame", scrolledTop, it, 1f) }
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.autoAdvance = true
        waitForText(text(R.string.setup_exam_title))
        // 戻ったページは先頭から表示する。
        compose.onNodeWithText(text(R.string.setup_back)).performClick()
        waitForText(text(R.string.setup_regular_title))
        compose.waitForIdle()
        assertEquals(1, visibleTops(text(R.string.setup_regular_title)).size)
    }

    @Test fun declinedAutoFillCompletesSchoolSetupWithoutTimetable() = withFixture { fixture ->
        val context = fixture.context
        waitForText(context.getString(R.string.setup_school_nittc))
        compose.onNodeWithText(context.getString(R.string.setup_school_nittc)).performClick()
        waitForText(context.getString(R.string.setup_affiliation_title))
        compose.onNode(hasContentDescription(context.getString(R.string.nittc_class_group))).performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription("3")).performClick()
        compose.onNodeWithText(context.getString(R.string.nittc_dd)).performClick()
        compose.onNodeWithText(context.getString(R.string.setup_next)).performClick()
        waitForText(context.getString(R.string.setup_auto_fill_title))
        // 「手動で入力する」を押すだけで開始し、配信時間割は適用しない。
        compose.onNodeWithText(context.getString(R.string.setup_manual_input)).performClick()
        waitForText("setup-finished")
        val dao = fixture.db.schedulerDao()
        val settings = runBlocking { dao.getSettings() }!!
        assertTrue(settings.initialSetupCompleted)
        assertTrue(settings.enableSemesterTimetables && settings.enableAbTimetable && settings.enableExamTimetable)
        assertEquals(SchedulerUsageMode.NITTC.name, runBlocking { dao.getUsageMode() }?.mode)
        val term = currentSchoolTerm(settings)
        val profile = runBlocking { dao.getNittcProfilesOnce() }.single()
        assertEquals(term.academicYear, profile.academicYear)
        assertEquals("1-3", profile.classId)
        assertTrue(profile.isDd)
        assertTrue(fixture.prefs.getBoolean(sktjfInitialImportDeclinedKey(term.academicYear, term.sktjfCode, "1-3"), false))
        assertTrue(fixture.prefs.getBoolean(SKTJF_SILENT_INITIAL_APPLY_DISABLED, false))
        assertTrue(runBlocking { dao.getLessonsOnce() }.all { it.weeklySubject.isBlank() })
    }

    @Test fun genericSetupKeepsDisabledSpecialTimetablesAfterRestart() = withFixture { fixture ->
        val context = fixture.context
        waitForText(context.getString(R.string.setup_school_other))
        compose.onNodeWithText(context.getString(R.string.setup_school_other)).performClick()
        waitForText(context.getString(R.string.setup_patterns_title))
        compose.onNodeWithText(context.getString(R.string.setup_next)).performClick()
        waitForText(context.getString(R.string.setup_regular_title))
        compose.onNodeWithText(context.getString(R.string.setup_next)).performClick()
        waitForText(context.getString(R.string.setup_exam_title))
        compose.onNodeWithText(context.getString(R.string.setup_next)).performClick()
        waitForText(context.getString(R.string.setup_review_title))
        compose.onNodeWithText(context.getString(R.string.setup_start)).performClick()
        waitForText("setup-finished")
        val dao = fixture.db.schedulerDao()
        fun check() {
            val settings = runBlocking { dao.getSettings() }!!
            assertTrue(settings.initialSetupCompleted)
            assertFalse(settings.enableSemesterTimetables)
            assertFalse(settings.enableAbTimetable)
            assertFalse(settings.enableExamTimetable)
            assertEquals(SchedulerUsageMode.GENERIC.name, runBlocking { dao.getUsageMode() }?.mode)
        }
        check()
        // 再起動時の初期化で特殊時間割が強制的に有効へ戻らない。
        runBlocking { SchedulerRepository(fixture.db, UiDesignPreferences(context)).initialize() }
        check()
    }

    // 所属を保存した後に中断し、再起動した状態から始める。
    @Test fun interruptedSchoolSetupIsNotCompletedAndResumesWithSavedAffiliation() = withFixture(prepare = { repository, db ->
        val term = currentSchoolTerm(db.schedulerDao().getSettings())
        val profile = jp.linkserver.nittcsc.data.NittcProfileEntity(term.academicYear, "UNDERGRADUATE", 2, "2E", false, true)
        assertTrue(repository.saveInitialNittcSetup(profile))
        repository.initialize()
    }) { fixture ->
        val term = currentSchoolTerm(runBlocking { fixture.db.schedulerDao().getSettings() })
        // 所属を保存しただけでは完了扱いにならない。
        assertFalse(runBlocking { fixture.db.schedulerDao().getSettings() }!!.initialSetupCompleted)
        waitForText(fixture.context.getString(R.string.setup_school_title))
        compose.onNodeWithText(fixture.context.getString(R.string.setup_school_nittc)).performClick()
        waitForText(fixture.context.getString(R.string.setup_affiliation_title))
        compose.onNodeWithText(fixture.context.getString(R.string.setup_next)).performClick()
        waitForText(fixture.context.getString(R.string.setup_auto_fill_title))
        compose.onNodeWithText(fixture.context.getString(R.string.setup_auto_fill_description)).assertExists()
        compose.onNodeWithText(fixture.context.getString(R.string.setup_auto_fill_yes)).assertExists()
        compose.onNodeWithText(fixture.context.getString(R.string.setup_manual_input)).assertExists()
        // 選択を挟まずに開始するため「この設定で始める」は出さない。
        assertTrue(compose.onAllNodesWithText(fixture.context.getString(R.string.setup_start)).fetchSemanticsNodes().isEmpty())
    }
}
