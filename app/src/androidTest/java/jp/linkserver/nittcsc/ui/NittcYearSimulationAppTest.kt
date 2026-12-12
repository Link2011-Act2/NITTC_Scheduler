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
import jp.linkserver.nittcsc.logic.academicYearForDate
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
    private lateinit var timetableBefore: Pair<List<LessonEntity>, List<SktjfSourceStateEntity>>
    private fun realTimetable() = runBlocking { db.schedulerDao().getLessonsOnce() to db.schedulerDao().getSktjfSourceStates() }
    private lateinit var realBefore: Triple<UsageModeEntity?, List<NittcProfileEntity>, List<NittcYearTransitionEntity>>

    private val base = academicYearForDate(LocalDate.now())
    private val next = base + 1

    private fun current(grade: Int, id: String) = NittcProfileEntity(base, "UNDERGRADUATE", grade, id, false, false)

    private fun start(label: Int, vararg profiles: NittcProfileEntity) {
        if (profiles.isNotEmpty()) {
            runBlocking { db.schedulerDao().upsertNittcProfiles(profiles.toList()) }
            realBefore = real()
        }
        session { openPanel() }
        waitFor(text(label))
        if (profiles.any { it.academicYear == base }) waitGone(text(R.string.year_simulation_missing_current, base))
        compose.onNodeWithText(text(label)).performScrollTo().performClick()
        compose.waitForIdle()
    }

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
        timetableBefore = realTimetable()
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
            assertEquals(timetableBefore, realTimetable())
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
        start(R.string.year_simulation_scenario_unset, current(5, "5B"))
        waitFor(text(R.string.nittc_year_affiliation_title, next))
        click("卒業")
        // 卒業を選ぶと案内は消え、シミュレーション内の記録だけが変わる。
        waitGone(text(R.string.nittc_year_missing, next))
        assertEquals(NittcYearOutcome.GRADUATED.name,
            NittcYearSimulationSession.state!!.affiliation.transitions.single { it.academicYear == next }.outcome)
        assertEquals(realBefore, real())
        // 上端の「終了」で通常状態へ戻り、仮想的な表示は残らない。
        click(text(R.string.year_simulation_end))
        assertNull(NittcYearSimulationSession.state)
        compose.onNodeWithText(text(R.string.year_simulation_bar)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.nittc_year_missing, next)).assertDoesNotExist()
    }

    @Test fun realAutomaticCheckOffersPathAndSavedAffiliationReachesSettings() {
        start(R.string.year_simulation_scenario_advance, current(1, "1-3"))
        // 通常の配信の自動確認が、仮想的な先行配信を検出して進路確認を出す。
        waitFor(text(R.string.nittc_year_release_available, next))
        compose.onNodeWithText(text(R.string.nittc_year_affiliation_title, next)).assertExists()
        compose.onNode(hasContentDescription("コース")).performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription("E")).performClick()
        compose.waitForIdle()
        click("保存")
        compose.waitUntil(15_000) { NittcYearSimulationSession.state!!.affiliation.profiles.any { it.academicYear == next } }
        assertEquals("2E", NittcYearSimulationSession.state!!.affiliation.profiles.single { it.academicYear == next }.classId)
        assertEquals("PROMOTED", NittcYearSimulationSession.state!!.affiliation.transitions.single().outcome)
        compose.waitUntil(15_000) { NittcYearSimulationSession.lastCheck == R.string.year_simulation_check_available }
        // 4月1日へ進めると、保存した所属が通常の設定画面の「現在の所属」になる。
        session { update { it.withDate(LocalDate.of(next, 4, 1)) } }
        waitFor(barDate(LocalDate.of(next, 4, 1), next))
        compose.onNodeWithText(text(R.string.nittc_year_missing, next)).assertDoesNotExist()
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
        start(R.string.year_simulation_scenario_deferred, current(2, "2E"))
        waitFor(text(R.string.nittc_year_missing, next))
        click(text(R.string.nittc_configure_affiliation))
        compose.onNode(hasContentDescription("コース") and hasStateDescription("3E")).assertExists()
        click("保存")
        waitGone(text(R.string.nittc_year_missing, next))
        val saved = NittcYearSimulationSession.state!!.affiliation
        assertEquals("3E", saved.profiles.single { it.academicYear == next }.classId)
        assertEquals("PROMOTED", saved.transitions.single().outcome)
    }

    @Test fun movingFromMarchThirtyFirstToAprilFirstUpdatesRealTimetable() {
        start(R.string.year_simulation_scenario_preset, current(4, "4B"))
        waitFor(barDate(LocalDate.of(next, 1, 1), base))
        session { openPanel() }
        compose.onNodeWithText(text(R.string.year_simulation_jump, 3, 31)).performScrollTo().performClick()
        session { closePanel() }
        waitFor(barDate(LocalDate.of(next, 3, 31), base))
        // 配信も事前設定もないので、3月31日までは案内が出ない。
        compose.onNodeWithText(text(R.string.nittc_year_missing, next)).assertDoesNotExist()
        session { update { it.withDate(LocalDate.of(next, 4, 1)) } }
        waitFor(text(R.string.nittc_year_affiliation_title, next))
        click("後で")
        waitFor(text(R.string.nittc_year_missing, next))
        // 操作パネルは上端の「操作」から開き、「アプリに戻る」で通常の画面へ戻る。
        click(text(R.string.year_simulation_operate))
        waitFor(text(R.string.year_simulation_scenarios))
        compose.onNode(hasText(text(R.string.year_simulation_back_to_app)) and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse(NittcYearSimulationSession.panelOpen)
        compose.onNodeWithText(text(R.string.nittc_year_missing, next)).assertExists()
        compose.onNodeWithText(text(R.string.nittc_year_affiliation_title, next)).assertDoesNotExist()
        click(text(R.string.nittc_configure_affiliation))
        click("保存")
        waitGone(text(R.string.nittc_year_missing, next))
        compose.waitUntil(15_000) { NittcYearSimulationSession.lastCheck == R.string.year_simulation_check_none }

    }

    @Test fun savingNextYearFromSettingsChecksVirtualReleaseAfterFinalSave() {
        start(R.string.year_simulation_scenario_deferred, current(2, "2B"))
        waitFor(text(R.string.nittc_year_missing, next))
        compose.onNodeWithContentDescription(text(R.string.cd_settings)).performClick()
        waitFor(text(R.string.nittc_settings_title))
        compose.onAllNodesWithText(text(R.string.nittc_settings_title))[0].performClick()
        click("来年度")
        compose.onNodeWithContentDescription("組").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("2").performClick()
        click("完了")
        assertTrue(NittcYearSimulationSession.state!!.affiliation.profiles.none { it.academicYear == next })
        click("保存")
        compose.waitUntil(15_000) { NittcYearSimulationSession.lastCheck == R.string.year_simulation_check_available }
        assertEquals("1-2", NittcYearSimulationSession.state!!.affiliation.profiles.single { it.academicYear == next }.classId)
    }

    @Test fun incompletePromotionPromptsForCourseAndRestartUsesRealProfile() {
        val first = current(1, "1-4").copy(isDd = true, isInternational = true)
        start(R.string.year_simulation_scenario_set, first)
        waitFor(text(R.string.nittc_year_affiliation_title, next))
        compose.onNodeWithText("保存").assertIsNotEnabled()
        compose.onNodeWithContentDescription("コース").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("E").performClick()
        click("保存")
        val virtual = NittcYearSimulationSession.state!!.affiliation
        assertEquals(first.copy(academicYear = next, grade = 2, classId = "2E"), virtual.profiles.last())
        session { openPanel() }
        compose.onNodeWithText(text(R.string.year_simulation_restart)).performScrollTo().performClick()
        waitFor(text(R.string.nittc_year_affiliation_title, next))
        compose.onNodeWithText("保存").assertIsNotEnabled()
        assertEquals(listOf(first), NittcYearSimulationSession.state!!.affiliation.profiles)
    }

    @Test fun missingRealProfileIsExplainedAndGraduationCreatesOnlyVirtualRecord() {
        session { openPanel() }
        waitFor(text(R.string.year_simulation_missing_current, base))
        compose.onNodeWithText(text(R.string.year_simulation_scenario_graduated)).performScrollTo().performClick()
        compose.waitForIdle()
        val virtual = NittcYearSimulationSession.state!!.affiliation
        assertTrue(virtual.profiles.isEmpty())
        assertEquals(NittcYearTransitionEntity(next, "GRADUATED"), virtual.transitions.single())
        compose.onNodeWithText(text(R.string.nittc_year_affiliation_title, next)).assertDoesNotExist()
    }

    @Test fun deferredAdvanceOfferIsShownOnceAfterAprilEvenOnALaterLaunch() {
        start(R.string.year_simulation_scenario_advance, current(2, "2B"))
        waitFor(text(R.string.nittc_year_release_available, next))
        click("後で")
        session { update { it.withDate(LocalDate.of(next, 4, 18)) } }
        waitFor(text(R.string.nittc_year_affiliation_title, next))
        compose.onNodeWithText(text(R.string.nittc_year_release_available, next)).assertDoesNotExist()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        waitGone(text(R.string.nittc_year_affiliation_title, next))
        compose.runOnIdle { visible.value = false }
        compose.runOnIdle { visible.value = true }
        waitFor(text(R.string.nittc_year_missing, next))
        compose.onNodeWithText(text(R.string.nittc_year_affiliation_title, next)).assertDoesNotExist()
    }

    @Test fun manualTimetableImportIsDisabledDuringSimulation() {
        start(R.string.year_simulation_scenario_set, current(3, "3M"))
        waitFor(barDate(LocalDate.of(next, 4, 1), next))
        compose.onAllNodes(hasText("編集") and hasClickAction())[0].performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription(text(R.string.cd_open_sktjf_import)).fetchSemanticsNodes().isNotEmpty() }
        // シミュレーション中は実際の時間割を変える取り込みを開けない。
        compose.onNodeWithContentDescription(text(R.string.cd_open_sktjf_import)).assertIsNotEnabled()
        session { end() }
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription(text(R.string.cd_open_sktjf_import)).fetchSemanticsNodes().isEmpty() }
    }
}
