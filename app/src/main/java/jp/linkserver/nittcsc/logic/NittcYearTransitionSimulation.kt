package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.NittcYearTransitionEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.update.isIntDevBuild
import java.time.LocalDate

/**
 * 開発者向けの年度切り替えシミュレーションの状況。日付・所属・進路の記録・配信状況だけを用意し、
 * 進路確認や案内を出すかは通常の判定（[missingNittcAffiliation]、配信の自動確認、[NittcAffiliationPlanner]）に任せる。
 */
internal enum class NittcYearSimulationScenario {
    /** 年度切り替え前（3月）に次年度前期の時間割が先行配信された。 */
    ADVANCE_RELEASE,
    /** 4月1日以降、新年度の所属が未設定。 */
    NEW_YEAR_UNSET,
    /** 4月1日以降、新年度の所属を設定済み（来年度の所属を事前設定していた場合を含む）。 */
    NEW_YEAR_SET,
    /** 1月1日。配信はまだなく、来年度の所属を事前設定できる。 */
    NEXT_YEAR_PRESET,
    /** 前年度末に卒業を選んだ後の新年度。 */
    GRADUATED,
    /** 先行配信を受けて進路を保留している。 */
    DEFERRED;

    fun initialState(real: NittcAffiliationOverview): NittcYearSimulationState {
        val base = real.currentYear
        val next = base + 1
        val baseTerms = setOf(SchoolTermRef(base, TimetableTerm.FIRST), SchoolTermRef(base, TimetableTerm.SECOND))
        val today = when (this) {
            ADVANCE_RELEASE, DEFERRED -> LocalDate.of(next, 3, 10)
            NEXT_YEAR_PRESET -> LocalDate.of(next, 1, 1)
            else -> LocalDate.of(next, 4, 1)
        }
        val nextProfile = if (this == NEW_YEAR_SET) {
            real.next ?: yearAffiliationDraft(next, null, real.current).toProfile(next, real.current)
        } else null
        val outcome = when (this) {
            GRADUATED -> NittcYearOutcome.GRADUATED
            DEFERRED -> NittcYearOutcome.DEFERRED
            else -> null
        }
        val affiliation = NittcAffiliationState(UsageModeEntity(mode = SchedulerUsageMode.NITTC.name),
            listOfNotNull(real.current, nextProfile), listOfNotNull(outcome?.let { NittcYearTransitionEntity(next, it.name) }))
        val published = if (this == NEXT_YEAR_PRESET) baseTerms else baseTerms + SchoolTermRef(next, TimetableTerm.FIRST)
        return NittcYearSimulationState(this, base, today, affiliation, published)
    }
}

/** シミュレーション内だけの状態。永続化せず、端末の日付や実際の所属・時間割・履歴は変更しない。 */
internal data class NittcYearSimulationState(
    val scenario: NittcYearSimulationScenario,
    val baseYear: Int,
    val today: LocalDate,
    val affiliation: NittcAffiliationState,
    val published: Set<SchoolTermRef>
) {
    val usageMode: SchedulerUsageMode? get() = affiliation.mode?.mode?.let { name -> SchedulerUsageMode.entries.firstOrNull { it.name == name } }

    fun withDate(date: LocalDate): NittcYearSimulationState =
        copy(today = date.coerceIn(LocalDate.of(1900, 4, 1), LocalDate.of(9997, 3, 31)))

    fun togglePublished(term: SchoolTermRef): NittcYearSimulationState =
        copy(published = if (term in published) published - term else published + term)

    /** 保存の判定で競合した場合（null）は変更しない。 */
    fun applying(change: NittcAffiliationChange?): NittcYearSimulationState =
        change?.let { copy(affiliation = affiliation.applying(it)) } ?: this
}

/** 年度の切り替えで確認しやすい日付。基準年度の年末・年始と年度末・年度始め。 */
internal fun nittcYearSimulationJumpDates(base: Int): List<LocalDate> {
    return listOf(LocalDate.of(base, 12, 31), LocalDate.of(base + 1, 1, 1), LocalDate.of(base + 1, 3, 31), LocalDate.of(base + 1, 4, 1))
}

/** 開発者向けビルド（IntDev）だけで使える。正式版などのリリースでは設定項目ごと表示しない。 */
internal fun nittcYearSimulationAvailable(versionName: String): Boolean = isIntDevBuild(versionName)
