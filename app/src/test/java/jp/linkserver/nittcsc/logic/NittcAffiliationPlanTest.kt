package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.NittcYearTransitionEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UsageModeEntity
import org.junit.Assert.*
import org.junit.Test

/** 所属の保存と進路の記録の判定。データベースとシミュレーションの両方がこの判定を使う。 */
class NittcAffiliationPlanTest {
    private val mode = UsageModeEntity(mode = SchedulerUsageMode.NITTC.name)
    private val current = NittcProfileEntity(2026, "UNDERGRADUATE", 1, "1-3", false, false, "[\"extra\"]")
    private val state = NittcAffiliationState(mode, listOf(current), emptyList())

    private fun NittcAffiliationState.save(vararg profiles: NittcProfileEntity) =
        NittcAffiliationPlanner.configuration(this, mode, profiles.associate { p -> p.academicYear to this.profiles.singleOrNull { it.academicYear == p.academicYear } },
            SchedulerUsageMode.NITTC, profiles.toList())

    @Test fun nextYearProfileIsSavedWithoutTouchingCurrent() {
        val next = NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2M", false, false)
        val saved = state.applying(requireNotNull(state.save(next)))
        assertEquals(listOf(current, next), saved.profiles)
        // 来年度を編集し直しても現在の所属は同じまま。
        val edited = next.copy(classId = "2E", isDd = true)
        val again = saved.applying(requireNotNull(saved.save(edited)))
        assertEquals(listOf(current, edited), again.profiles)
    }

    @Test fun pastProfilesCanBeAddedAndEditedOncePerYear() {
        val past = NittcProfileEntity(2025, "UNDERGRADUATE", 1, "1-1", false, false)
        val added = state.applying(requireNotNull(state.save(past)))
        assertEquals(listOf(past, current), added.profiles)
        val edited = past.copy(classId = "1-2", isInternational = true)
        val updated = added.applying(requireNotNull(added.save(edited)))
        assertEquals(listOf(edited, current), updated.profiles)
        // 同じ年度を二重に登録しない。
        assertThrows(IllegalArgumentException::class.java) {
            NittcAffiliationPlanner.configuration(updated, mode, mapOf(2025 to edited), SchedulerUsageMode.NITTC, listOf(edited, edited))
        }
        // 開いた後にほかで変わった年度は上書きしない。
        assertNull(NittcAffiliationPlanner.configuration(updated, mode, mapOf(2025 to past), SchedulerUsageMode.NITTC, listOf(past.copy(classId = "1-4"))))
    }

    @Test fun changedProfilesKeepsUnchangedYearsAndExtraAttributes() {
        val drafts = mapOf(
            2026 to NittcAffiliationDraft.of(current),
            2027 to NittcAffiliationDraft(NittcAffiliationSelection.fromProfile(2, "2I")),
            2025 to NittcAffiliationDraft() // 未完成は保存しない
        )
        val changed = changedNittcProfiles(drafts, listOf(current))
        assertEquals(listOf(NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2I", false, false)), changed)
        val edited = changedNittcProfiles(mapOf(2026 to NittcAffiliationDraft.of(current).copy(dd = true)), listOf(current))
        assertEquals(listOf(current.copy(isDd = true)), edited)
    }

    @Test fun savingProfileClearsDeferralForThatYearOnly() {
        val deferred = NittcAffiliationState(mode, listOf(current),
            listOf(NittcYearTransitionEntity(2027, "DEFERRED"), NittcYearTransitionEntity(2025, "PROMOTED")))
        val next = NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2M", false, false)
        val saved = deferred.applying(requireNotNull(deferred.save(next)))
        assertEquals(listOf(NittcYearTransitionEntity(2025, "PROMOTED")), saved.transitions)
    }

    @Test fun promotionRepeatAndTransferRecordProfileAndOutcome() {
        listOf(
            NittcYearOutcome.PROMOTED to NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2M", false, false),
            NittcYearOutcome.REPEATED to NittcProfileEntity(2027, "UNDERGRADUATE", 1, "1-2", false, false),
            NittcYearOutcome.TRANSFERRED to NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2E", false, false)
        ).forEach { (outcome, profile) ->
            val change = requireNotNull(NittcAffiliationPlanner.complete(state, 2027, mode, null, null, outcome, profile))
            val next = state.applying(change)
            assertEquals(listOf(current, profile), next.profiles)
            assertEquals(listOf(NittcYearTransitionEntity(2027, outcome.name)), next.transitions)
            assertEquals(mode, next.mode)
        }
        assertThrows(IllegalArgumentException::class.java) {
            NittcAffiliationPlanner.complete(state, 2027, mode, null, null, NittcYearOutcome.ADVANCED,
                NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2M", false, false))
        }
    }

    @Test fun graduationAndDeferralRecordOnlyOutcome() {
        assertNull(NittcAffiliationPlanner.record(state, 2027, mode, null, null, NittcYearOutcome.GRADUATED))
        val fifth = state.copy(profiles = listOf(current.copy(grade = 5, classId = "5M")))
        val graduated = fifth.applying(requireNotNull(NittcAffiliationPlanner.record(fifth, 2027, mode, null, null, NittcYearOutcome.GRADUATED)))
        assertEquals(fifth.profiles, graduated.profiles)
        assertTrue(nittcGraduatedForYear(2027, graduated.profiles, graduated.transitions))
        val deferred = state.applying(requireNotNull(NittcAffiliationPlanner.record(state, 2027, mode, null, null, NittcYearOutcome.DEFERRED)))
        assertEquals(listOf(NittcYearTransitionEntity(2027, "DEFERRED")), deferred.transitions)
        // 保留の後に進級を選ぶときは、保留の記録を前提に保存する。
        val profile = NittcProfileEntity(2027, "UNDERGRADUATE", 2, "2M", false, false)
        assertNull(NittcAffiliationPlanner.complete(deferred, 2027, mode, null, null, NittcYearOutcome.PROMOTED, profile))
        val resumed = NittcAffiliationPlanner.complete(deferred, 2027, mode, null, deferred.transitions.single(), NittcYearOutcome.PROMOTED, profile)
        assertEquals("PROMOTED", deferred.applying(requireNotNull(resumed)).transitions.single().outcome)
        // 所属が設定済みの年度には卒業・保留を記録しない。
        assertNull(NittcAffiliationPlanner.record(state, 2026, mode, null, null, NittcYearOutcome.GRADUATED))
        assertNull(NittcAffiliationPlanner.record(state, 2027, UsageModeEntity(mode = "GENERIC"), null, null, NittcYearOutcome.DEFERRED))
    }

    @Test fun yearDraftUsesOnlyTheAdjacentUndergraduateProfile() {
        for (group in 1..4) {
            val first = current.copy(classId = "1-$group", isDd = true, isInternational = true)
            val draft = yearAffiliationDraft(2027, null, first)
            assertEquals(2, draft.selection.grade)
            assertNull(draft.selection.course)
            assertNull(draft.toProfile(2027, null))
            assertTrue(draft.dd)
            assertTrue(draft.international)
        }
        for (grade in 2..5) for (course in NittcCourse.entries) {
            val prior = current.copy(grade = grade, classId = "$grade$course", isInternational = true)
            val nextGrade = if (grade == 5) 5 else grade + 1
            val next = yearAffiliationDraft(2027, null, prior).toProfile(2027, null)!!
            assertEquals(nextGrade, next.grade)
            assertEquals("$nextGrade$course", next.classId)
            assertTrue(next.isInternational)
            assertFalse(next.isDd)
        }
        val stored = current.copy(academicYear = 2027, classId = "1-2")
        assertEquals(stored, yearAffiliationDraft(2027, stored, current).toProfile(2027, stored))
        listOf(null, current.copy(academicYear = 2025), current.copy(grade = 3),
            current.copy(program = "ADVANCED"), current.copy(additionalAttributesJson = "invalid")).forEach { prior ->
            assertEquals(NittcAffiliationDraft(), yearAffiliationDraft(2027, null, prior))
        }
    }

    @Test fun finalGradeAndCourseDetermineOutcomeIndependentlyOfAttributes() {
        fun check(prior: NittcProfileEntity, grade: Int, classId: String, expected: NittcYearOutcome?) {
            val profile = current.copy(academicYear = 2027, grade = grade, classId = classId, isDd = true)
            val before = state.copy(profiles = listOf(prior))
            val change = requireNotNull(NittcAffiliationPlanner.saveYearAffiliation(before, 2027, mode, null, null, prior, profile))
            assertEquals(listOf(profile), change.profiles)
            assertEquals(expected?.name, change.transitions.singleOrNull()?.outcome)
        }
        val second = current.copy(grade = 2, classId = "2E")
        check(current.copy(classId = "1-4"), 2, "2E", NittcYearOutcome.PROMOTED)
        check(current, 1, "1-2", NittcYearOutcome.REPEATED)
        check(second, 3, "3E", NittcYearOutcome.PROMOTED)
        check(second, 2, "2E", NittcYearOutcome.REPEATED)
        check(second, 3, "3I", NittcYearOutcome.TRANSFERRED)
        check(second, 2, "2I", NittcYearOutcome.TRANSFERRED)
        check(second, 4, "4I", null)
        check(second, 1, "1-2", null)
        check(second.copy(grade = 5, classId = "5E"), 5, "5E", NittcYearOutcome.REPEATED)
    }

    @Test fun unclassifiedAffiliationClearsOnlyDeferralAndStillChecksForConflicts() {
        val next = current.copy(academicYear = 2027, grade = 3, classId = "3E")
        val deferred = NittcYearTransitionEntity(2027, "DEFERRED")
        val old = NittcYearTransitionEntity(2025, "PROMOTED")
        val before = state.copy(profiles = emptyList(), transitions = listOf(old, deferred))
        val change = requireNotNull(NittcAffiliationPlanner.saveYearAffiliation(before, 2027, mode, null, deferred, null, next))
        assertEquals(listOf(next), before.applying(change).profiles)
        assertEquals(listOf(old), before.applying(change).transitions)
        val previousRecord = NittcYearTransitionEntity(2027, "ADVANCED")
        val historical = before.copy(transitions = listOf(previousRecord))
        val edit = requireNotNull(NittcAffiliationPlanner.saveYearAffiliation(historical, 2027, mode, null, previousRecord, null, next))
        assertEquals(listOf(previousRecord), historical.applying(edit).transitions)
        assertNull(NittcAffiliationPlanner.saveYearAffiliation(before, 2027, mode, null, null, null, next))
        assertNull(NittcAffiliationPlanner.saveYearAffiliation(before, 2027, mode, null, deferred, current, next))
        assertNull(NittcAffiliationPlanner.saveYearAffiliation(before.applying(change), 2027, mode, null, null, null, next))
    }

    @Test fun genericModeSavesNoProfilesAndKeepsExistingOnes() {
        val change = requireNotNull(NittcAffiliationPlanner.configuration(state, mode, emptyMap(), SchedulerUsageMode.GENERIC, emptyList()))
        val generic = state.applying(change)
        assertEquals("GENERIC", generic.mode?.mode)
        assertEquals(listOf(current), generic.profiles)
        assertThrows(IllegalArgumentException::class.java) {
            NittcAffiliationPlanner.configuration(state, mode, mapOf(2026 to current), SchedulerUsageMode.GENERIC, listOf(current))
        }
    }
}
