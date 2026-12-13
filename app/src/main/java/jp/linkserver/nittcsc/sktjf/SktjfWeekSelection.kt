package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.logic.LessonWeekRange
import jp.linkserver.nittcsc.logic.OfficialOpportunitySeries
import jp.linkserver.nittcsc.logic.lessonWeekApplies
import java.time.LocalDate

/** A slot can only be resolved when all relevant week conditions are known. */
internal data class SktjfWeekCandidate<T>(
    val value: T,
    val cycle: SktjfCycle,
    val conditions: SktjfConditions,
    val weeks: LessonWeekRange? = null,
)

internal sealed interface SktjfWeekSelection<out T> {
    data object Empty : SktjfWeekSelection<Nothing>
    data object UnconfirmedWeek : SktjfWeekSelection<Nothing>
    data object Conflict : SktjfWeekSelection<Nothing>
    data class Selected<T>(val value: T) : SktjfWeekSelection<T>
}

internal fun <T> selectSktjfWeekCandidate(
    candidates: List<SktjfWeekCandidate<T>>,
    date: LocalDate,
    cycle: SktjfCycle,
    attributes: Set<String>,
    confirmedWeeks: Map<LocalDate, Int>,
): SktjfWeekSelection<T> = selectSktjfWeekCandidate(candidates, cycle, attributes, confirmedWeeks[date])

internal fun <T> selectSktjfWeekCandidate(
    candidates: List<SktjfWeekCandidate<T>>,
    cycle: SktjfCycle,
    attributes: Set<String>,
    number: Int?,
): SktjfWeekSelection<T> {
    require(cycle != SktjfCycle.WEEKLY)
    var selected: SktjfWeekCandidate<T>? = null
    var conflict = false
    for (candidate in candidates) {
        if (candidate.cycle != SktjfCycle.WEEKLY && candidate.cycle != cycle) continue
        if (!candidate.conditions.matches(attributes)) continue
        if (candidate.weeks != null) {
            val active = lessonWeekApplies(candidate.weeks, number) ?: return SktjfWeekSelection.UnconfirmedWeek
            if (!active) continue
        }
        // 後続に未確定の候補があるときは競合よりも未確定を優先する。
        if (selected != null) conflict = true
        selected = candidate
    }
    return when {
        conflict -> SktjfWeekSelection.Conflict
        selected == null -> SktjfWeekSelection.Empty
        else -> SktjfWeekSelection.Selected(selected.value)
    }
}

/** Resolve one slot using a shared official opportunity series, not subject render counts. */
internal fun <T> selectSktjfOfficialOpportunityCandidate(
    candidates: List<SktjfWeekCandidate<T>>,
    date: LocalDate,
    cycle: SktjfCycle,
    attributes: Set<String>,
    baseline: SktjfCalendarBaseline,
    termStart: LocalDate,
    termEnd: LocalDate,
    series: OfficialOpportunitySeries,
    seriesCycle: SktjfCycle,
    confirmedNonTeachingDates: Set<LocalDate> = emptySet(),
    missingWithOverrides: Set<LocalDate> = emptySet(),
    decide: (LocalDate, SktjfCalendarContent) -> SktjfOpportunityDecision,
): SktjfWeekSelection<T> {
    if (date !in termStart..termEnd) return SktjfWeekSelection.Empty
    val counts = sktjfOfficialOpportunityOrdinals(baseline, termStart, termEnd, series, seriesCycle, confirmedNonTeachingDates, missingWithOverrides, decide)
    if (date !in counts) return SktjfWeekSelection.Empty
    val number = counts[date] ?: return SktjfWeekSelection.UnconfirmedWeek
    return selectSktjfWeekCandidate(candidates, cycle, attributes, number)
}
