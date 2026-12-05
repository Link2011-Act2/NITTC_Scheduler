package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.logic.SktjfTermTimeline.MAX_DOTS_PER_SIDE
import org.junit.Assert.*
import org.junit.Test

class SktjfTermTimelineTest {
    private fun s(year: Int) = SchoolTermRef(year, TimetableTerm.FIRST)
    private fun f(year: Int) = SchoolTermRef(year, TimetableTerm.SECOND)
    private fun years(first: Int, last: Int) = (first..last).flatMap { listOf(s(it), f(it)) }

    /** 仕様の概念図と同じ表記にする。●=点状、▌=縮小、[yyS]=展開（選択中）。年度の区切りは空白2つ。 */
    private fun render(items: List<SchoolTermRef>, anchor: Float, capacity: Int, selected: SchoolTermRef?): String =
        buildString {
            items.forEachIndexed { index, term ->
                val distance = SktjfTermTimeline.distanceOutside(index, anchor, capacity)
                if (SktjfTermTimeline.presence(distance) <= 0f) return@forEachIndexed
                if (isNotEmpty() && SktjfTermTimeline.isYearBoundaryBefore(items, index)) append("  ")
                append(when {
                    SktjfTermTimeline.fullness(distance) < 1f -> "●"
                    term == selected -> "[${term.academicYear % 100}${term.sktjfCode}]"
                    else -> "▌"
                })
            }
        }

    /** 初期表示を組み立てる。推奨学期を初期選択にする。 */
    private fun initial(items: List<SchoolTermRef>, current: SchoolTermRef, capacity: Int = 6): Pair<String, Float> {
        val recommended = SktjfTermTimeline.recommended(items, current, true)
        val start = SktjfTermTimeline.initialWindowStart(items, current.academicYear, items.indexOf(recommended), capacity)
        return render(items, start.toFloat(), capacity, recommended) to start.toFloat()
    }

    @Test fun recommendsCurrentTermWhenNextIsNotPublished() {
        assertEquals(f(2026), SktjfTermTimeline.recommended(years(2024, 2026), f(2026), true))
    }

    @Test fun recommendsAdvanceDistributionOfNextTerm() {
        assertEquals(s(2027), SktjfTermTimeline.recommended(years(2024, 2026) + s(2027), f(2026), true))
        assertEquals(f(2026), SktjfTermTimeline.recommended(years(2024, 2026), s(2026), true))
    }

    @Test fun recommendationDoesNotReturnToThePastOrJumpPastNextTerm() {
        // 次学期より先の配信は推奨しない。現在も次も無い場合は次学期より前で最も新しい配信。
        assertEquals(f(2026), SktjfTermTimeline.recommended(years(2024, 2026) + f(2028), f(2026), true))
        assertEquals(s(2026), SktjfTermTimeline.recommended(years(2024, 2025) + s(2026), f(2026), true))
        assertEquals(f(2028), SktjfTermTimeline.recommended(listOf(f(2028)), f(2026), true))
        assertNull(SktjfTermTimeline.recommended(emptyList(), f(2026), true))
    }

    @Test fun currentAutumnShowsCurrentYearAndDotsForPastYears() {
        assertEquals("●●  ●●  ▌[26F]", initial(years(2024, 2026), f(2026)).first)
    }

    @Test fun advanceDistributionDoesNotSwitchTheActualYear() {
        // 2027年度前期を推奨・初期選択しても、実際はまだ2026年度なので2026年度は点にしない。
        assertEquals("●●  ●●  ▌▌  [27S]", initial(years(2024, 2026) + s(2027), f(2026)).first)
    }

    @Test fun pastYearBecomesDotsAfterTheActualYearChanges() {
        // 2024年度前期・後期は点の上限を超えるため画面外。
        assertEquals("●●  ●●  [27S]", initial(years(2024, 2026) + s(2027), s(2027)).first)
    }

    @Test fun selectionIsIndependentFromRecommendation() {
        val items = years(2024, 2026) + s(2027)
        val recommended = SktjfTermTimeline.recommended(items, f(2026), true)
        val (_, anchor) = initial(items, f(2026))
        // 選択を変えても推奨学期は変わらない。
        assertEquals("●●  ●●  [26S]▌  ▌", render(items, anchor, 6, s(2026)))
        assertEquals(s(2027), recommended)
        assertEquals(s(2027), SktjfTermTimeline.recommended(items, f(2026), true))
    }

    @Test fun atMostFourDotsOnEachSide() {
        val items = years(2014, 2027)
        val capacity = 3
        val start = SktjfTermTimeline.initialWindowStart(items, 2026, items.indexOf(f(2026)), capacity)
        val range = SktjfTermTimeline.anchorRange(items.size, start, capacity)
        var anchor = range.start
        while (anchor <= range.endInclusive) {
            val left = items.indices.count { it < anchor && SktjfTermTimeline.presence(SktjfTermTimeline.distanceOutside(it, anchor, capacity)) > 0f }
            val right = items.indices.count { it > anchor + capacity - 1 &&
                SktjfTermTimeline.presence(SktjfTermTimeline.distanceOutside(it, anchor, capacity)) > 0f }
            assertTrue("anchor=$anchor left=$left", left <= MAX_DOTS_PER_SIDE)
            assertTrue("anchor=$anchor right=$right", right <= MAX_DOTS_PER_SIDE)
            anchor += 1f
        }
        // 途中の位置では、消えかけ・出現しかけの1つを含めて片側5個まで。
        val half = range.start + 6.5f
        val left = items.indices.count { it < half && SktjfTermTimeline.presence(SktjfTermTimeline.distanceOutside(it, half, capacity)) > 0f }
        assertTrue(left <= MAX_DOTS_PER_SIDE + 1)
    }

    @Test fun dotsAppearOnBothSidesInTheMiddleOfALongHistory() {
        val items = years(2014, 2026)
        assertEquals("●●  ●●  ▌▌  ▌●  ●●  ●", render(items, 10f, 3, null))
    }

    @Test fun shapeChangesContinuouslyWithScroll() {
        // 窓の外へ半分出た学期は縮小表示と点状表示の中間。境界で急に切り替わらない。
        val distances = (0..20).map { SktjfTermTimeline.distanceOutside(5, 5f - it / 10f, 1) }
        val fullness = distances.map(SktjfTermTimeline::fullness)
        fullness.zipWithNext().forEach { (a, b) -> assertTrue(kotlin.math.abs(a - b) <= 0.1f + 1e-4f) }
        assertEquals(0.5f, SktjfTermTimeline.fullness(0.5f), 1e-6f)
        assertEquals(0.5f, SktjfTermTimeline.presence(MAX_DOTS_PER_SIDE + 0.5f), 1e-6f)
    }

    @Test fun yearBoundariesFollowPublishedTermsWithoutFillingGaps() {
        // 2025年度後期と2026年度全体が欠落していても、架空の学期を作らず年度の区切りだけを置く。
        val items = listOf(s(2024), f(2024), s(2025), s(2027))
        assertFalse(SktjfTermTimeline.isYearBoundaryBefore(items, 1))
        assertTrue(SktjfTermTimeline.isYearBoundaryBefore(items, 2))
        assertTrue(SktjfTermTimeline.isYearBoundaryBefore(items, 3))
        assertFalse(SktjfTermTimeline.isYearBoundaryBefore(items, 0))
        assertEquals("●●  ●  [27S]", initial(items, f(2026)).first)
    }

    @Test fun singleOrNoDistribution() {
        assertEquals("[26F]", initial(listOf(f(2026)), f(2026)).first)
        assertEquals("[25F]", initial(listOf(f(2025)), f(2026)).first)
        assertEquals("", initial(emptyList(), f(2026)).first)
        assertEquals(0f..0f, SktjfTermTimeline.anchorRange(0, 0, 4))
        assertTrue(SktjfTermTimeline.composedRange(0f, 4, 0).isEmpty())
    }

    @Test fun narrowWindowKeepsRecommendationVisible() {
        val items = years(2024, 2026) + s(2027)
        val start = SktjfTermTimeline.initialWindowStart(items, 2026, items.indexOf(s(2027)), 1)
        assertEquals(items.indexOf(s(2027)), start)
    }

    @Test fun scrollRangeAndRevealDoNotMoveTheSelection() {
        val items = years(2016, 2026)
        val start = SktjfTermTimeline.initialWindowStart(items, 2026, items.indexOf(f(2026)), 4)
        val range = SktjfTermTimeline.anchorRange(items.size, start, 4)
        assertEquals(0f, range.start)
        assertEquals(start.toFloat(), range.endInclusive)
        assertEquals(3f, SktjfTermTimeline.anchorToReveal(3, 10f, 4, range))
        assertEquals(10f, SktjfTermTimeline.anchorToReveal(12, 10f, 4, range))
        assertEquals(18f, SktjfTermTimeline.anchorToReveal(items.lastIndex, 0f, 4, range))
        assertEquals(4f, SktjfTermTimeline.snap(4.4f, range))
        assertEquals(range.endInclusive, SktjfTermTimeline.snap(99f, range))
    }

    @Test fun composedRangeIsBoundedForLongHistories() {
        val range = SktjfTermTimeline.composedRange(30f, 5, 200)
        assertTrue(range.count() <= 5 + 2 * (MAX_DOTS_PER_SIDE + 1) + 1)
        assertTrue(30 in range && 34 in range)
    }

    @Test fun capacityFitsExpandedItemAndDots() {
        assertEquals(1, SktjfTermTimeline.capacity(100f, 96f, 20f, 8f, 4f, 10f, 14f))
        val wide = SktjfTermTimeline.capacity(400f, 96f, 20f, 8f, 4f, 10f, 14f)
        assertTrue(wide in 2..SktjfTermTimeline.MAX_CAPACITY)
        assertEquals(SktjfTermTimeline.MAX_CAPACITY, SktjfTermTimeline.capacity(5000f, 96f, 20f, 8f, 4f, 10f, 14f))
    }

    @Test fun capacityKeepsSpecExampleOnPhoneDialogWidth() {
        // スマートフォンのダイアログ幅（約272dp）で「●●  ●●  ▌▌  [27年前期]」の窓（3学期）が入る。
        assertEquals(3, SktjfTermTimeline.capacity(272f, 93f, 20f, 8f, 4f, 10f, 14f))
    }

    @Test fun simulationIsUsedOnlyWhenEnabledOnDeveloperBuild() {
        val actual = f(2026)
        val actualList = listOf(s(2026), f(2026))
        val simulation = SktjfTimelineSimulation(true, 2027, TimetableTerm.FIRST, setOf(s(2027), f(2025)))
        val simulated = resolveSktjfTimelineInput(simulation, true, actual, actualList)
        assertTrue(simulated.simulated)
        assertEquals(s(2027), simulated.actualCurrent)
        assertEquals(listOf(f(2025), s(2027)), simulated.published)
        // 開発者向けビルドでない場合や無効化した場合は、実際の現在と実際の配信一覧をそのまま使う。
        listOf(resolveSktjfTimelineInput(simulation, false, actual, actualList),
            resolveSktjfTimelineInput(simulation.copy(enabled = false), true, actual, actualList),
            resolveSktjfTimelineInput(null, true, actual, actualList)).forEach {
            assertFalse(it.simulated)
            assertEquals(actual, it.actualCurrent)
            assertEquals(actualList, it.published)
        }
        assertNull(resolveSktjfTimelineInput(null, true, actual, null).published)
    }

    @Test fun simulationPublishedTermsRoundTrip() {
        val terms = setOf(s(2024), f(2024), s(2027))
        val encoded = SktjfTimelineSimulation.encodePublished(terms)
        assertEquals("2024S,2024F,2027S", encoded)
        assertEquals(terms, SktjfTimelineSimulation.decodePublished(encoded))
        assertEquals(setOf(s(2024)), SktjfTimelineSimulation.decodePublished("2024S,bad,20X5F,,"))
        assertTrue(SktjfTimelineSimulation.decodePublished(null).isEmpty())
    }
}
