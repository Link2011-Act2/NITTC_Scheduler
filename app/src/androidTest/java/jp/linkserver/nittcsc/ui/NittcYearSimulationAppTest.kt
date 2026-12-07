package jp.linkserver.nittcsc.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.logic.NittcYearSimulationScenario
import jp.linkserver.nittcsc.ui.theme.AppTheme
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/**
 * 年度切り替えシミュレーションを通常のアプリ画面そのものに適用し、実際のデータを変えないこと。
 * 実際の利用モードは汎用のまま、シミュレーションだけが鶴岡高専の所属・日付・配信状況を与える。
 */
class NittcYearSimulationAppTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notices = context.getSharedPreferences(SKTJF_UPDATE_NOTICE_PREFERENCES, Context.MODE_PRIVATE)
    private val hints = context.getSharedPreferences("tutorial_hints", 0)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val repository = SchedulerRepository(db, UiDesignPreferences(context))
    private val store = ViewModelStore()
    private val visible = mutableStateOf(true)
    private lateinit var noticesBefore: Map<String, *>
    private lateinit var hintsBefore: Map<String, *>
    private lateinit var realBefore: Triple<UsageModeEntity?, List<NittcProfileEntity>, List<NittcYearTransitionEntity>>

    private fun real() = runBlocking {
        val dao = db.schedulerDao()
        Triple(dao.getUsageMode(), dao.getNittcProfilesOnce(), dao.getNittcYearTransitions())
    }

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)
    private fun waitFor(text: String) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun waitGone(text: String) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
    private fun click(text: String) { compose.onNodeWithText(text).performClick(); compose.waitForIdle() }
    private fun session(action: NittcYearSimulationSession.() -> Unit) { compose.runOnIdle { NittcYearSimulationSession.action() } }
    private fun barDate(date: LocalDate, year: Int) = text(R.string.year_simulation_date_value, date.year, date.monthValue, date.dayOfMonth, year)

    @Before fun setUp() {
        NittcYearSimulationSession.end()
        noticesBefore = notices.all.toMap()
        hintsBefore = hints.all.toMap()
        // 時間割画面の初回案内を出さない。
        hints.edit().putBoolean("exam_button_hint_shown", true).putBoolean("semester_switch_hint_shown", true)
            .putBoolean("lesson_long_press_hint_shown", true).commit()
        runBlocking {
            repository.initialize(LocalDate.now())
            repository.setUsageMode(SchedulerUsageMode.GENERIC)
            db.schedulerDao().upsertSettings(db.schedulerDao().getSettings()!!.copy(initialSetupCompleted = true))
        }
        realBefore = real()
        lateinit var model: SchedulerViewModel
        compose.runOnIdle { model = SchedulerViewModel(repository); store.put("year-simulation", model) }
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) { if (visible.value) NittcSchedulerApp(model) }
        }
        compose.waitForIdle()
    }

    @After fun tearDown() {
        try {
            NittcYearSimulationSession.end()
            compose.waitForIdle()
            // 実際の利用モード・所属・進路の記録と、案内の記録（先行配信の検出・進路確認の表示済み）は変わらない。
            assertEquals(realBefore, real())
            assertEquals(noticesBefore, notices.all.toMap())
        } finally {
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            compose.runOnIdle { store.clear() }
            hints.edit().clear().also { editor ->
                hintsBefore.forEach { (key, value) -> if (value is Boolean) editor.putBoolean(key, value) }
            }.commit()
            db.close()
        }
    }

    @Test fun unsetNewYearShowsReminderInRealTimetableAndEndingRestoresRealState() {
        session { start(NittcYearSimulationScenario.NEW_YEAR_UNSET) }
        // 通常の時間割タブに、仮想的な新年度の所属の案内が出る。上端には仮想的な日付が出る。
        waitFor("2027年度の所属が未設定です")
        compose.onNodeWithText(barDate(LocalDate.of(2027, 4, 1), 2027)).assertExists()
        click("所属を設定")
        compose.onNodeWithText("2027年度の所属").assertExists()
        click("卒業")
        // 卒業を選ぶと案内は消え、シミュレーション内の記録だけが変わる。
        waitGone("2027年度の所属が未設定です")
        assertEquals(NittcYearOutcome.GRADUATED.name,
            NittcYearSimulationSession.state!!.affiliation.transitions.single { it.academicYear == 2027 }.outcome)
        assertEquals(realBefore, real())
        // 上端の「終了」で通常状態へ戻り、仮想的な表示は残らない。
        click(text(R.string.year_simulation_end))
        assertNull(NittcYearSimulationSession.state)
        compose.onNodeWithText(text(R.string.year_simulation_bar)).assertDoesNotExist()
        compose.onNodeWithText("2027年度の所属が未設定です").assertDoesNotExist()
    }

    @Test fun realAutomaticCheckOffersPathAndSavedAffiliationReachesSettings() {
        session { start(NittcYearSimulationScenario.ADVANCE_RELEASE) }
        // 通常の配信の自動確認が、仮想的な先行配信を検出して進路確認を出す。
        waitFor(text(R.string.nittc_year_release_available, 2027))
        compose.onNodeWithText("2027年度の所属").assertExists()
        compose.onNode(hasContentDescription("コース")).performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription("E")).performClick()
        compose.waitForIdle()
        click("保存")
        compose.waitUntil(15_000) { NittcYearSimulationSession.state!!.affiliation.profiles.any { it.academicYear == 2027 } }
        assertEquals("2E", NittcYearSimulationSession.state!!.affiliation.profiles.single { it.academicYear == 2027 }.classId)
        assertEquals("PROMOTED", NittcYearSimulationSession.state!!.affiliation.transitions.single().outcome)
        // 4月1日へ進めると、保存した所属が通常の設定画面の「現在の所属」になる。
        session { update { it.withDate(LocalDate.of(2027, 4, 1)) } }
        waitFor(barDate(LocalDate.of(2027, 4, 1), 2027))
        compose.onNodeWithText("2027年度の所属が未設定です").assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.cd_settings)).performClick()
        waitFor(text(R.string.nittc_settings_title))
        compose.onAllNodesWithText(text(R.string.nittc_settings_title))[0].performClick()
        compose.waitUntil(15_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasContentDescription("コース") and hasStateDescription("2E")).assertExists()
        click("過去のクラス")
        compose.onNodeWithText("1-3").assertExists()
        assertEquals(realBefore, real())
    }

    @Test fun deferredStudentCanSavePrefilledPromotionFromReminder() {
        session { start(NittcYearSimulationScenario.DEFERRED) }
        waitFor("2027年度の所属が未設定です")
        click("所属を設定")
        compose.onNode(hasContentDescription("コース") and hasStateDescription("3E")).assertExists()
        click("保存")
        waitGone("2027年度の所属が未設定です")
        val saved = NittcYearSimulationSession.state!!.affiliation
        assertEquals("3E", saved.profiles.single { it.academicYear == 2027 }.classId)
        assertEquals("PROMOTED", saved.transitions.single().outcome)
    }

    @Test fun movingFromMarchThirtyFirstToAprilFirstUpdatesRealTimetable() {
        session { start(NittcYearSimulationScenario.NEXT_YEAR_PRESET) }
        waitFor(barDate(LocalDate.of(2027, 1, 1), 2026))
        session { update { it.withDate(LocalDate.of(2027, 3, 31)) } }
        waitFor(barDate(LocalDate.of(2027, 3, 31), 2026))
        // 配信も事前設定もないので、3月31日までは案内が出ない。
        compose.onNodeWithText("2027年度の所属が未設定です").assertDoesNotExist()
        session { update { it.withDate(LocalDate.of(2027, 4, 1)) } }
        waitFor("2027年度の所属が未設定です")
        // 操作パネルは上端の「操作」から開き、「アプリに戻る」で通常の画面へ戻る。
        click(text(R.string.year_simulation_operate))
        waitFor(text(R.string.year_simulation_scenarios))
        compose.onNode(hasText(text(R.string.year_simulation_back_to_app)) and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse(NittcYearSimulationSession.panelOpen)
        compose.onNodeWithText("2027年度の所属が未設定です").assertExists()
    }

    @Test fun manualTimetableImportIsDisabledDuringSimulation() {
        session { start(NittcYearSimulationScenario.NEW_YEAR_SET) }
        waitFor(barDate(LocalDate.of(2027, 4, 1), 2027))
        compose.onAllNodes(hasText("編集") and hasClickAction())[0].performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription(text(R.string.cd_open_sktjf_import)).fetchSemanticsNodes().isNotEmpty() }
        // シミュレーション中は実際の時間割を変える取り込みを開けない。
        compose.onNodeWithContentDescription(text(R.string.cd_open_sktjf_import)).assertIsNotEnabled()
        session { end() }
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription(text(R.string.cd_open_sktjf_import)).fetchSemanticsNodes().isEmpty() }
    }
}
