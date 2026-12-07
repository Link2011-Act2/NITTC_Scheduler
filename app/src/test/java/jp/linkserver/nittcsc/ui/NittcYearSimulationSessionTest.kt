package jp.linkserver.nittcsc.ui

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.logic.nittcAffiliationOverview
import jp.linkserver.nittcsc.logic.NittcYearSimulationScenario
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.sktjf.SktjfAutomaticCheckResult
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/** 年度切り替えシミュレーションのセッションが、通常の画面へ渡す状態と保存先を切り替えること。 */
class NittcYearSimulationSessionTest {
    private val session = NittcYearSimulationSession

    private val snapshot = nittcAffiliationOverview(
        listOf(NittcProfileEntity(2026, "UNDERGRADUATE", 1, "1-3", true, false)), LocalDate.of(2026, 12, 1))

    @Before fun setUp() = session.end()
    @After fun tearDown() = session.end()

    @Test fun overlayReplacesOnlyAffiliation() {
        val real = SchedulerUiState(usageMode = UsageModeEntity(mode = SchedulerUsageMode.GENERIC.name), initialized = true)
        assertSame(real, real.withYearSimulation(null))
        val simulation = NittcYearSimulationScenario.DEFERRED.initialState(snapshot)
        val shown = real.withYearSimulation(simulation)
        assertEquals(SchedulerUsageMode.NITTC.name, shown.usageMode?.mode)
        assertEquals(simulation.affiliation.profiles, shown.nittcProfiles)
        assertEquals(simulation.affiliation.transitions, shown.nittcYearTransitions)
        assertEquals(real.copy(usageMode = shown.usageMode, nittcProfiles = shown.nittcProfiles,
            nittcYearTransitions = shown.nittcYearTransitions), shown)
    }

    @Test fun savesGoToSessionThroughNormalPlanner() {
        session.start(NittcYearSimulationScenario.NEW_YEAR_UNSET, snapshot)
        val state = session.state!!
        val mode = state.affiliation.mode
        assertTrue(session.record(2027, mode, null, null, NittcYearOutcome.DEFERRED))
        assertEquals(NittcYearOutcome.DEFERRED.name, session.state!!.affiliation.transitions.single().outcome)
        val next = NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2M", false, false)
        assertTrue(session.saveAffiliations(mode, mapOf(2027 to null), SchedulerUsageMode.NITTC, listOf(next)))
        assertEquals(next, session.state!!.affiliation.profiles.single { it.academicYear == 2027 })
        // 所属を設定すると、通常と同じく保留の記録は消える。
        assertEquals(emptyList<Any>(), session.state!!.affiliation.transitions)
        // 画面を開いた後に変わった所属への保存は、通常と同じく競合として扱い、状態を変えない。
        val before = session.state
        assertFalse(session.saveAffiliations(mode, mapOf(2027 to null), SchedulerUsageMode.NITTC, listOf(next.copy(classId = "2E"))))
        assertSame(before, session.state)
    }

    @Test fun dateAndPublicationChangesRequestFreshCheck() {
        session.start(NittcYearSimulationScenario.ADVANCE_RELEASE, snapshot)
        val prefs = session.preferences
        prefs.edit().putLong("next:S|2026:1-3", Long.MAX_VALUE).putBoolean(affiliationPromptedKey(2027), true).apply()
        val request = session.checkRequest
        session.update { it.withDate(LocalDate.of(2027, 3, 31)) }
        // 確認間隔だけを消し、表示済みの記録は残す。
        assertFalse(prefs.contains("next:S|2026:1-3"))
        assertTrue(prefs.getBoolean(affiliationPromptedKey(2027), false))
        assertEquals(request + 1, session.checkRequest)
        session.update { it.togglePublished(SchoolTermRef(2027, TimetableTerm.FIRST)) }
        assertEquals(request + 2, session.checkRequest)
        // 変化がなければ確認し直さない。
        session.update { it }
        assertEquals(request + 2, session.checkRequest)
    }

    @Test fun simulatedCheckUsesVirtualPublicationAndRecordsResult() = runBlocking {
        session.start(NittcYearSimulationScenario.ADVANCE_RELEASE, snapshot)
        val result = session.check(2026, "F", true)
        assertEquals(2027, (result as SktjfAutomaticCheckResult.NeedsAffiliation).year)
        assertEquals(jp.linkserver.nittcsc.R.string.year_simulation_check_needs_affiliation, session.lastCheck)
        session.update { it.togglePublished(SchoolTermRef(2027, TimetableTerm.FIRST)) }
        assertEquals(SktjfAutomaticCheckResult.NoUpdate, session.check(2026, "F", true))
    }

    @Test fun savedChecksKeepRetryAcrossRecreationAndPrioritizeAnotherFreshSave() = runBlocking {
        val prefs = InMemorySharedPreferences()
        val checks = SavedAffiliationChecks(prefs)
        val term = SchoolTermRef(2026, TimetableTerm.SECOND)
        val current = snapshot.current!!
        val next = current.copy(academicYear = 2027, grade = 2, classId = "2M")
        val profiles = listOf(current, next)
        assertTrue(checks.afterSave(profiles) { true })
        val first = requireNotNull(checks.target(term, profiles))
        val retryAt = System.currentTimeMillis() + 10 * 60 * 1000L
        checks.retryLater(first, retryAt)
        val restored = SavedAffiliationChecks(prefs)
        val second = requireNotNull(restored.target(term, profiles))
        assertEquals(2027, second.academicYear)
        assertEquals("S", second.term)
        restored.finish(second)
        assertEquals(first, restored.target(term, profiles))
        assertEquals(retryAt, restored.retryAt(first))
        restored.finish(first)
        assertNull(restored.target(term, profiles))
    }

    @Test fun restartAndEndLeaveNoVirtualState() {
        session.start(NittcYearSimulationScenario.GRADUATED, snapshot)
        val firstPrefs = session.preferences
        firstPrefs.edit().putBoolean(affiliationReminderKey(2027), true).apply()
        val run = session.runId
        session.openPanel()
        session.start(NittcYearSimulationScenario.GRADUATED, snapshot)
        assertNotSame(firstPrefs, session.preferences)
        assertFalse(session.preferences.contains(affiliationReminderKey(2027)))
        assertTrue(session.runId > run)
        session.end()
        assertNull(session.state)
        assertFalse(session.panelOpen)
        assertNull(session.lastCheck)
        assertTrue(session.preferences.all.isEmpty())
        // 終了後の保存はどこにも反映しない。
        assertFalse(session.record(2027, null, null, null, NittcYearOutcome.GRADUATED))
        assertNull(session.state)
    }
}
