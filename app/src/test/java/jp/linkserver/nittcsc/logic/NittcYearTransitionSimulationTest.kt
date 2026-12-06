package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.sktjf.SktjfAutomaticCheckResult
import jp.linkserver.nittcsc.sktjf.checkSimulatedSktjfUpdates
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** 年度切り替えシミュレーションが、通常の判定を通して各状況を再現すること。 */
class NittcYearTransitionSimulationTest {
    private fun NittcYearSimulationState.missing(announced: Boolean = false) =
        missingNittcAffiliation(usageMode, affiliation.profiles, today, announced, affiliation.transitions)

    private fun NittcYearSimulationState.check() = runBlocking {
        checkSimulatedSktjfUpdates(this@check, currentSchoolTerm(null, today), true)
    }

    @Test fun advanceReleaseIsDetectedThroughNormalCheck() {
        val state = NittcYearSimulationScenario.ADVANCE_RELEASE.initialState()
        assertEquals(2026, academicYearForDate(state.today))
        assertNull(state.missing())
        val result = state.check()
        assertEquals(2027, (result as SktjfAutomaticCheckResult.NeedsAffiliation).year)
        // 検出後は来年度の案内が出る。配信を取り下げると検出されない。
        assertEquals(2027, state.missing(announced = true))
        assertEquals(SktjfAutomaticCheckResult.NoUpdate, state.togglePublished(SchoolTermRef(2027, TimetableTerm.FIRST)).check())
    }

    @Test fun aprilFirstScenariosFollowSavedAffiliation() {
        val unset = NittcYearSimulationScenario.NEW_YEAR_UNSET.initialState()
        assertEquals(LocalDate.of(2027, 4, 1), unset.today)
        assertEquals(2027, unset.missing())
        val set = NittcYearSimulationScenario.NEW_YEAR_SET.initialState()
        assertNull(set.missing())
        assertEquals("2M", nittcAffiliationOverview(set.affiliation.profiles, set.today).current?.classId)
        // 3月31日に戻すと、まだ旧年度が現在の所属で、2027年度は来年度として扱う。
        val march = set.withDate(LocalDate.of(2027, 3, 31))
        val overview = nittcAffiliationOverview(march.affiliation.profiles, march.today)
        assertEquals("1-3", overview.current?.classId)
        assertEquals("2M", overview.next?.classId)
    }

    @Test fun presetScenarioOpensNextYearOnlyFromJanuaryFirst() {
        val state = NittcYearSimulationScenario.NEXT_YEAR_PRESET.initialState()
        val profiles = state.affiliation.profiles
        assertTrue(nextYearAffiliationAvailable(state.today, false, profiles))
        assertFalse(nextYearAffiliationAvailable(state.withDate(state.today.minusDays(1)).today, false, profiles))
        assertEquals(SktjfAutomaticCheckResult.NoUpdate, state.check())
        // 来年度を事前設定すると、4月1日の切り替えで進路確認は不要になる。
        val next = NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2M", false, false)
        val change = NittcAffiliationPlanner.configuration(state.affiliation, state.affiliation.mode, mapOf(2027 to null),
            jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC, listOf(next))
        val saved = state.applying(change).withDate(LocalDate.of(2027, 4, 1))
        assertNull(saved.missing())
        assertEquals(listOf(2026), nittcAffiliationOverview(saved.affiliation.profiles, saved.today).past.map { it.academicYear })
    }

    @Test fun graduatedAndDeferredScenarios() {
        val graduated = NittcYearSimulationScenario.GRADUATED.initialState()
        assertNull(graduated.missing())
        assertEquals(SktjfAutomaticCheckResult.NoUpdate, graduated.check())
        val deferred = NittcYearSimulationScenario.DEFERRED.initialState()
        assertEquals(2027, deferred.missing())
        // 保留中は配信を検出しても進路確認を自動では出さない。
        assertEquals(SktjfAutomaticCheckResult.NoUpdate, deferred.check())
    }

    @Test fun simulatedChangesStayInsideSimulationAndRestartReturnsToInitialState() {
        val initial = NittcYearSimulationScenario.NEW_YEAR_UNSET.initialState()
        val graduated = initial.applying(NittcAffiliationPlanner.record(initial.affiliation, 2027, initial.affiliation.mode,
            null, null, NittcYearOutcome.GRADUATED))
        assertNull(graduated.missing())
        assertEquals(2027, initial.missing())
        assertEquals(initial, NittcYearSimulationScenario.NEW_YEAR_UNSET.initialState())
        // 競合した保存は状態を変えない。
        assertSame(graduated, graduated.applying(null))
    }

    @Test fun dateJumpsCrossYearBoundaries() {
        val (december, january, march, april) = nittcYearSimulationJumpDates()
        assertEquals(LocalDate.of(2026, 12, 31), december)
        assertEquals(january, december.plusDays(1))
        assertEquals(april, march.plusDays(1))
        assertEquals(2026, academicYearForDate(march))
        assertEquals(2027, academicYearForDate(april))
    }

    @Test fun onlyDeveloperBuildsExposeSimulation() {
        assertTrue(nittcYearSimulationAvailable("2.0.0-IntDev"))
        assertFalse(nittcYearSimulationAvailable("2.0.0"))
        assertFalse(nittcYearSimulationAvailable("2.0.0-Release"))
        assertFalse(nittcYearSimulationAvailable("2.0.0-RC1"))
        assertFalse(nittcYearSimulationAvailable("2.0.0-Beta1"))
    }
}
