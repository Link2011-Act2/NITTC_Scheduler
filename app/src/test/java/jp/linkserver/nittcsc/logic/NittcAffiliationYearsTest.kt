package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.NittcYearTransitionEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** 学校と所属の設定の年度分類と、来年度の導線を出す時期。 */
class NittcAffiliationYearsTest {
    private val first = NittcProfileEntity(2026, "UNDERGRADUATE", 1, "1-3", false, false)
    private val second = NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2M", false, false)
    private val older = NittcProfileEntity(2024, "UNDERGRADUATE", 1, "1-1", true, false)

    @Test fun nextYearOpensOnJanuaryFirst() {
        assertFalse(nextYearAffiliationAvailable(LocalDate.of(2026, 12, 31), false, listOf(first)))
        assertTrue(nextYearAffiliationAvailable(LocalDate.of(2027, 1, 1), false, listOf(first)))
        assertTrue(nextYearAffiliationAvailable(LocalDate.of(2027, 3, 31), false, listOf(first)))
        // 4月1日からは新年度。その次の年度はまた1月1日まで待つ。
        assertFalse(nextYearAffiliationAvailable(LocalDate.of(2027, 4, 1), false, listOf(first)))
        assertFalse(nextYearAffiliationAvailable(LocalDate.of(2026, 4, 1), false, listOf(first)))
    }

    @Test fun advanceReleaseOrSavedNextYearOpensEarlier() {
        val december = LocalDate.of(2026, 12, 31)
        assertTrue(nextYearAffiliationAvailable(december, true, listOf(first)))
        assertTrue(nextYearAffiliationAvailable(LocalDate.of(2026, 6, 1), false, listOf(first, second)))
        assertFalse(nextYearAffiliationAvailable(LocalDate.of(9998, 4, 1), true, emptyList()))
    }

    @Test fun overviewFollowsAcademicYearWithoutMovingData() {
        val profiles = listOf(older, first, second)
        val march = nittcAffiliationOverview(profiles, LocalDate.of(2027, 3, 31))
        assertEquals(2026, march.currentYear)
        assertEquals(first, march.current)
        assertEquals(listOf(older), march.past)
        assertEquals(2027, march.nextYear)
        assertEquals(second, march.next)
        // 4月1日で、事前設定した来年度の所属が現在の所属になり、旧年度は過去のクラスへ移る。
        val april = nittcAffiliationOverview(profiles, LocalDate.of(2027, 4, 1))
        assertEquals(2027, april.currentYear)
        assertEquals(second, april.current)
        assertEquals(listOf(first, older), april.past)
        assertNull(april.next)
    }

    @Test fun pastYearChoicesExcludeCurrentFutureAndRegisteredYears() {
        val choices = pastAffiliationYearChoices(2027, setOf(2026, 2024))
        assertEquals(2025, choices.first())
        assertFalse(2027 in choices || 2028 in choices || 2026 in choices || 2024 in choices)
        assertTrue(choices.all { it < 2027 })
        assertEquals(emptyList<Int>(), pastAffiliationYearChoices(1900, emptySet()))
    }

    @Test fun presetNextYearAvoidsTransitionPromptAcrossAprilFirst() {
        val nittc = SchedulerUsageMode.NITTC
        assertNull(missingNittcAffiliation(nittc, listOf(first, second), LocalDate.of(2027, 3, 31), upcomingAnnounced = true))
        assertNull(missingNittcAffiliation(nittc, listOf(first, second), LocalDate.of(2027, 4, 1)))
        // 未設定なら既存の進路確認・所属設定の案内を出す。
        assertEquals(2027, missingNittcAffiliation(nittc, listOf(first), LocalDate.of(2027, 4, 1)))
        assertEquals(2027, missingNittcAffiliation(nittc, listOf(first), LocalDate.of(2027, 3, 31), upcomingAnnounced = true))
    }

    @Test fun yearOfferIsDroppedOnceAffiliationOrGraduationIsSaved() {
        val mode = SchedulerUsageMode.NITTC.name
        assertTrue(nittcYearOfferStillNeeded(2027, mode, listOf(first), emptyList()))
        assertFalse(nittcYearOfferStillNeeded(2027, mode, listOf(first, second), emptyList()))
        assertFalse(nittcYearOfferStillNeeded(2027, mode, listOf(first), listOf(NittcYearTransitionEntity(2027, NittcYearOutcome.GRADUATED.name))))
        assertTrue(nittcYearOfferStillNeeded(2027, mode, listOf(first), listOf(NittcYearTransitionEntity(2027, NittcYearOutcome.DEFERRED.name))))
        assertFalse(nittcYearOfferStillNeeded(2027, SchedulerUsageMode.GENERIC.name, listOf(first), emptyList()))
    }
}
