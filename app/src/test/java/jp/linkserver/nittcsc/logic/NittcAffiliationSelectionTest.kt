package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.validateProfile
import org.junit.Assert.*
import org.junit.Test

class NittcAffiliationSelectionTest {
    @Test fun firstYearUsesGroupsAndOtherGradesUseCourses() {
        assertEquals(listOf("1", "2", "3", "4"), NittcAffiliationSelection(grade = 1).classOptions)
        (2..5).forEach { assertEquals(listOf("M", "E", "I", "B"), NittcAffiliationSelection(grade = it).classOptions) }
        assertEquals("1-3", NittcAffiliationSelection(1, firstYearClass = 3).classId)
        assertEquals("3I", NittcAffiliationSelection(3, course = NittcCourse.I).classId)
    }

    @Test fun switchingGradesRestoresGroupAndCourseSeparately() {
        val start = NittcAffiliationSelection(1).withClassIndex(2)
        assertEquals("1-3", start.classId)
        val third = start.withGrade(3)
        assertNull(third.classId)
        val course = third.withClassIndex(3)
        assertEquals("3B", course.classId)
        assertEquals("1-3", course.withGrade(1).classId)
        assertEquals("5B", course.withGrade(1).withGrade(5).classId)
        assertEquals(2, course.withGrade(1).selectedClassIndex)
        assertEquals(3, course.withGrade(4).selectedClassIndex)
    }

    @Test fun invalidInputsNeverProduceInvalidClassIds() {
        val base = NittcAffiliationSelection(2, course = NittcCourse.E)
        assertSame(base, base.withGrade(0))
        assertSame(base, base.withGrade(6))
        assertSame(base, base.withClassIndex(-1))
        assertSame(base, base.withClassIndex(4))
        for (grade in 1..5) for (index in -2..6) for (firstYear in listOf(null, 1, 4)) for (course in listOf(null) + NittcCourse.entries) {
            val id = NittcAffiliationSelection(grade, firstYear, course).withClassIndex(index).classId ?: continue
            NittcProfileEntity(2026, "UNDERGRADUATE", grade, id, false, false).validateProfile()
        }
    }

    @Test fun savedProfilesRoundTripAndMismatchesBecomeUnselected() {
        listOf(1 to "1-1", 1 to "1-4", 2 to "2M", 5 to "5B").forEach { (grade, id) ->
            assertEquals(id, NittcAffiliationSelection.fromProfile(grade, id).classId)
        }
        assertNull(NittcAffiliationSelection.fromProfile(3, "2M").classId)
        assertNull(NittcAffiliationSelection.fromProfile(2, "1-1").classId)
        assertNull(NittcAffiliationSelection.fromProfile(1, "1-5").classId)
        assertNull(NittcAffiliationSelection.fromProfile(2, "AC-X").classId)
        assertEquals(1, NittcAffiliationSelection.fromProfile(9, "9M").grade)
        assertEquals(NittcAffiliationSelection(1), NittcAffiliationSelection.fromProfile(null, null))
    }

    @Test fun flingSnapsToNearestItemWithinBounds() {
        assertEquals(2, wheelSnapIndex(1.6f, 0f, 4))
        assertEquals(3, wheelSnapIndex(1f, 12f, 4))
        assertEquals(0, wheelSnapIndex(1f, -12f, 4))
        assertEquals(1, wheelSnapIndex(1.2f, Float.NaN, 4))
        assertEquals(0, wheelSnapIndex(Float.NaN, 1f, 4))
        assertEquals(0, wheelSnapIndex(3f, 1f, 0))
    }

    @Test fun settleVelocityDropsOutwardMomentumAtEdgesAndIsCapped() {
        assertEquals(0f, wheelSettleVelocity(-20f, 0, 5), 0f)
        assertEquals(0f, wheelSettleVelocity(20f, 4, 5), 0f)
        assertEquals(3f, wheelSettleVelocity(3f, 0, 5), 0f)
        assertEquals(8f, wheelSettleVelocity(50f, 2, 5), 0f)
        assertEquals(-8f, wheelSettleVelocity(-50f, 2, 5), 0f)
        assertEquals(0f, wheelSettleVelocity(Float.NaN, 2, 5), 0f)
        assertEquals(0f, wheelSettleVelocity(1f, 0, 0), 0f)
    }
}
