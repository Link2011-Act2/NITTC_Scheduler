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
    private val today = LocalDate.of(2035, 3, 31)
    private val current = NittcProfileEntity(2034, "UNDERGRADUATE", 2, "2I", true, true, """["extra"]""")
    private val real = nittcAffiliationOverview(listOf(current), today)

    private fun NittcYearSimulationState.missing(announced: Boolean = false) =
        missingNittcAffiliation(usageMode, affiliation.profiles, today, announced, affiliation.transitions)

    private fun NittcYearSimulationState.check() = runBlocking {
        checkSimulatedSktjfUpdates(this@check, currentSchoolTerm(null, today), true)
    }

    @Test fun advanceReleaseIsDetectedThroughNormalCheck() {
        val state = NittcYearSimulationScenario.ADVANCE_RELEASE.initialState(real)
        assertEquals(2034, academicYearForDate(state.today))
        assertNull(state.missing())
        val result = state.check()
        assertEquals(2035, (result as SktjfAutomaticCheckResult.NeedsAffiliation).year)
        // 検出後は来年度の案内が出る。配信を取り下げると検出されない。
        assertEquals(2035, state.missing(announced = true))
        assertEquals(SktjfAutomaticCheckResult.NoUpdate, state.togglePublished(SchoolTermRef(2035, TimetableTerm.FIRST)).check())
    }

    @Test fun aprilFirstScenariosFollowSavedAffiliation() {
        val unset = NittcYearSimulationScenario.NEW_YEAR_UNSET.initialState(real)
        assertEquals(LocalDate.of(2035, 4, 1), unset.today)
        assertEquals(2035, unset.missing())
        val set = NittcYearSimulationScenario.NEW_YEAR_SET.initialState(real)
        assertNull(set.missing())
        assertEquals("3I", nittcAffiliationOverview(set.affiliation.profiles, set.today).current?.classId)
        // 3月31日に戻すと、まだ旧年度が現在の所属で、2035年度は来年度として扱う。
        val march = set.withDate(LocalDate.of(2035, 3, 31))
        val overview = nittcAffiliationOverview(march.affiliation.profiles, march.today)
        assertEquals("2I", overview.current?.classId)
        assertEquals("3I", overview.next?.classId)
    }

    @Test fun presetScenarioOpensNextYearOnlyFromJanuaryFirst() {
        val state = NittcYearSimulationScenario.NEXT_YEAR_PRESET.initialState(real)
        val profiles = state.affiliation.profiles
        assertTrue(nextYearAffiliationAvailable(state.today, false, profiles))
        assertFalse(nextYearAffiliationAvailable(state.withDate(state.today.minusDays(1)).today, false, profiles))
        assertEquals(SktjfAutomaticCheckResult.NoUpdate, state.check())
        // 来年度を事前設定すると、4月1日の切り替えで進路確認は不要になる。
        val next = NittcProfileEntity(2035, "UNDERGRADUATE", 2, "2M", false, false)
        val change = NittcAffiliationPlanner.configuration(state.affiliation, state.affiliation.mode, mapOf(2035 to null),
            jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC, listOf(next))
        val saved = state.applying(change).withDate(LocalDate.of(2035, 4, 1))
        assertNull(saved.missing())
        assertEquals(listOf(2034), nittcAffiliationOverview(saved.affiliation.profiles, saved.today).past.map { it.academicYear })
    }

    @Test fun graduatedAndDeferredScenarios() {
        val graduated = NittcYearSimulationScenario.GRADUATED.initialState(real)
        assertNull(graduated.missing())
        assertEquals(SktjfAutomaticCheckResult.NoUpdate, graduated.check())
        val deferred = NittcYearSimulationScenario.DEFERRED.initialState(real)
        assertEquals(2035, deferred.missing())
        // 保留中は配信を検出しても進路確認を自動では出さない。
        assertEquals(SktjfAutomaticCheckResult.NoUpdate, deferred.check())
    }

    @Test fun simulatedChangesStayInsideSimulationAndRestartReturnsToInitialState() {
        val initial = NittcYearSimulationScenario.NEW_YEAR_UNSET.initialState(real)
        val deferred = initial.applying(NittcAffiliationPlanner.record(initial.affiliation, 2035, initial.affiliation.mode,
            null, null, NittcYearOutcome.DEFERRED))
        assertEquals("DEFERRED", deferred.affiliation.transitions.single().outcome)
        assertEquals(2035, initial.missing())
        assertEquals(initial, NittcYearSimulationScenario.NEW_YEAR_UNSET.initialState(real))
        // 競合した保存は状態を変えない。
        assertSame(deferred, deferred.applying(null))
    }

    @Test fun dateJumpsCrossYearBoundaries() {
        val (december, january, march, april) = nittcYearSimulationJumpDates(real.currentYear)
        assertEquals(LocalDate.of(2034, 12, 31), december)
        assertEquals(january, december.plusDays(1))
        assertEquals(april, march.plusDays(1))
        assertEquals(2034, academicYearForDate(march))
        assertEquals(2035, academicYearForDate(april))
    }

    @Test fun scenariosCopyCurrentAndOnlySetScenarioUsesSavedNext() {
        val saved = current.copy(academicYear = 2035, program = "ADVANCED", grade = 1, classId = "AC-A", isDd = false)
        val input = nittcAffiliationOverview(listOf(current.copy(academicYear = 2033), current, saved), today)
        for (scenario in NittcYearSimulationScenario.entries) {
            val state = scenario.initialState(input)
            val expected = if (scenario == NittcYearSimulationScenario.NEW_YEAR_SET) listOf(current, saved) else listOf(current)
            assertEquals(expected, state.affiliation.profiles)
            assertEquals(2034, state.baseYear)
        }
        val promoted = NittcYearSimulationScenario.NEW_YEAR_SET.initialState(real).affiliation.profiles.last()
        assertEquals(current.copy(academicYear = 2035, grade = 3, classId = "3I"), promoted)
        val graduation = NittcYearSimulationScenario.GRADUATED.initialState(real)
        assertEquals(current, graduation.affiliation.profiles.single())
        assertEquals("GRADUATED", graduation.affiliation.transitions.single().outcome)
    }

    @Test fun neitherMissingAffiliationNorFirstYearClassInventsACourse() {
        val first = current.copy(grade = 1, classId = "1-4")
        val input = nittcAffiliationOverview(listOf(first), today)
        val set = NittcYearSimulationScenario.NEW_YEAR_SET.initialState(input)
        assertEquals(listOf(first), set.affiliation.profiles)
        assertEquals(2035, set.missing())
        val april = today.plusDays(1)
        val noCurrent = nittcAffiliationOverview(listOf(first), april)
        for (scenario in NittcYearSimulationScenario.entries) {
            val state = scenario.initialState(noCurrent)
            assertTrue(state.affiliation.profiles.isEmpty())
            assertEquals(2035, state.baseYear)
        }
    }

    @Test fun onlyDeveloperBuildsExposeSimulation() {
        assertTrue(nittcYearSimulationAvailable("2.0.0-IntDev"))
        assertFalse(nittcYearSimulationAvailable("2.0.0"))
        assertFalse(nittcYearSimulationAvailable("2.0.0-Release"))
        assertFalse(nittcYearSimulationAvailable("2.0.0-RC1"))
        assertFalse(nittcYearSimulationAvailable("2.0.0-Beta1"))
    }
}
