package jp.linkserver.nittcsc.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DayLessonBodyLayoutTest {

    @Test
    fun enoughWidthGivesDetailsPreferredWidthAndRemainderToSubject() {
        val spec = computeDayLessonBodyLayout(
            maxWidthPx = 800,
            contentGapPx = 24,
            subjectMinWidthPx = 180,
            subjectPreferredWidthPx = 240,
            detailsMinWidthPx = 264,
            detailsNarrowFloorPx = 216,
            detailsPreferredWidthPx = 320,
            isOngoing = false
        )

        assertFalse(spec.stackDetails)
        assertEquals(320, spec.detailsWidthPx)
        assertEquals(800 - 24 - 320, spec.subjectWidthPx)
    }

    @Test
    fun mediumWidthShrinksDetailsWhilePreservingSubjectPreferredWidth() {
        val spec = computeDayLessonBodyLayout(
            maxWidthPx = 700,
            contentGapPx = 24,
            subjectMinWidthPx = 180,
            subjectPreferredWidthPx = 380,
            detailsMinWidthPx = 264,
            detailsNarrowFloorPx = 216,
            detailsPreferredWidthPx = 350,
            isOngoing = false
        )

        // available = 676, 380 + 264 = 644 <= 676 なので詳細へ残り 296 を割り当てる。
        assertFalse(spec.stackDetails)
        assertEquals(296, spec.detailsWidthPx)
        assertEquals(380, spec.subjectWidthPx)
    }

    @Test
    fun narrowWidthAppliesFortyPercentCapWithFloorWhenNotOngoing() {
        val spec = computeDayLessonBodyLayout(
            maxWidthPx = 600,
            contentGapPx = 24,
            subjectMinWidthPx = 180,
            subjectPreferredWidthPx = 500,
            detailsMinWidthPx = 264,
            detailsNarrowFloorPx = 216,
            detailsPreferredWidthPx = 400,
            isOngoing = false
        )

        // available = 576, 576 * 0.4 = 230 -> details = 230, subject = 346
        assertFalse(spec.stackDetails)
        assertEquals(230, spec.detailsWidthPx)
        assertEquals(346, spec.subjectWidthPx)
    }

    @Test
    fun veryNarrowWidthRespectsDetailsFloorAndSubjectMinimumWithoutExceedingMaxWidth() {
        val spec = computeDayLessonBodyLayout(
            maxWidthPx = 420,
            contentGapPx = 24,
            subjectMinWidthPx = 180,
            subjectPreferredWidthPx = 400,
            detailsMinWidthPx = 264,
            detailsNarrowFloorPx = 216,
            detailsPreferredWidthPx = 400,
            isOngoing = false
        )

        // available = 396, 396 * 0.4 = 158 -> floor 216, subject = max(396 - 216, 180) = 180
        assertFalse(spec.stackDetails)
        assertEquals(216, spec.detailsWidthPx)
        assertEquals(180, spec.subjectWidthPx)
    }

    @Test
    fun nonOngoingLessonKeepsBothColumnsWithinNarrowWidths() {
        for (width in 0..420) {
            val spec = computeDayLessonBodyLayout(
                maxWidthPx = width,
                contentGapPx = 24,
                subjectMinWidthPx = 180,
                subjectPreferredWidthPx = 400,
                detailsMinWidthPx = 264,
                detailsNarrowFloorPx = 216,
                detailsPreferredWidthPx = 400,
                isOngoing = false
            )

            assertFalse(spec.stackDetails)
            assertEquals("width=$width", (width - 24).coerceAtLeast(0), spec.subjectWidthPx + spec.detailsWidthPx)
            if (width >= 26) assertTrue(spec.subjectWidthPx > 0 && spec.detailsWidthPx > 0)
            if (width >= 324) assertTrue(spec.subjectWidthPx >= 180)
        }
    }

    @Test
    fun ongoingLessonStacksVerticallyWhenAvailableCannotFitSubjectMinAndDetailsMin() {
        val spec = computeDayLessonBodyLayout(
            maxWidthPx = 450,
            contentGapPx = 24,
            subjectMinWidthPx = 180,
            subjectPreferredWidthPx = 220,
            detailsMinWidthPx = 264,
            detailsNarrowFloorPx = 216,
            detailsPreferredWidthPx = 280,
            isOngoing = true
        )

        // available = 426 < 180 + 264 (= 444) -> 進行中のみ縦積み
        assertTrue(spec.stackDetails)
        assertEquals(450, spec.subjectWidthPx)
        assertEquals(450, spec.detailsWidthPx)
    }

    @Test
    fun ongoingLessonStaysSideBySideWhenAvailableFitsMinimums() {
        val spec = computeDayLessonBodyLayout(
            maxWidthPx = 600,
            contentGapPx = 24,
            subjectMinWidthPx = 180,
            subjectPreferredWidthPx = 220,
            detailsMinWidthPx = 264,
            detailsNarrowFloorPx = 216,
            detailsPreferredWidthPx = 280,
            isOngoing = true
        )

        assertFalse(spec.stackDetails)
        assertEquals(280, spec.detailsWidthPx)
        assertEquals(600 - 24 - 280, spec.subjectWidthPx)
    }
}
