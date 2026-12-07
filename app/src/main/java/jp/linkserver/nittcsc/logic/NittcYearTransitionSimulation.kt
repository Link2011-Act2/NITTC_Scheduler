package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcProgram
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.NittcYearTransitionEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.update.isIntDevBuild
import java.time.LocalDate

/** シミュレーションの基準年度。2026年度から2027年度への切り替えを再現する。 */
internal const val NITTC_YEAR_SIMULATION_BASE_YEAR = 2026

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

    fun initialState(): NittcYearSimulationState {
        val base = NITTC_YEAR_SIMULATION_BASE_YEAR
        val next = base + 1
        val student = simulationProfile(base, 1, "1-3")
        val baseTerms = setOf(SchoolTermRef(base, TimetableTerm.FIRST), SchoolTermRef(base, TimetableTerm.SECOND))
        val nextFirst = SchoolTermRef(next, TimetableTerm.FIRST)
        val march = LocalDate.of(next, 3, 10)
        val april = LocalDate.of(next, 4, 1)
        return when (this) {
            ADVANCE_RELEASE -> state(march, listOf(student), emptyList(), baseTerms + nextFirst)
            NEW_YEAR_UNSET -> state(april, listOf(simulationProfile(base, 5, "5B")), emptyList(), baseTerms + nextFirst)
            NEW_YEAR_SET -> state(april, listOf(student, simulationProfile(next, 2, "2M")), emptyList(), baseTerms + nextFirst)
            NEXT_YEAR_PRESET -> state(LocalDate.of(next, 1, 1), listOf(student), emptyList(), baseTerms)
            GRADUATED -> state(april, listOf(simulationProfile(base, 5, "5M")),
                listOf(NittcYearTransitionEntity(next, NittcYearOutcome.GRADUATED.name)), baseTerms + nextFirst)
            DEFERRED -> state(march, listOf(simulationProfile(base, 2, "2E")),
                listOf(NittcYearTransitionEntity(next, NittcYearOutcome.DEFERRED.name)), baseTerms + nextFirst)
        }
    }

    private fun state(today: LocalDate, profiles: List<NittcProfileEntity>, transitions: List<NittcYearTransitionEntity>,
        published: Set<SchoolTermRef>) = NittcYearSimulationState(this, today,
        NittcAffiliationState(UsageModeEntity(mode = SchedulerUsageMode.NITTC.name), profiles, transitions), published)
}

private fun simulationProfile(year: Int, grade: Int, classId: String) =
    NittcProfileEntity(year, NittcProgram.UNDERGRADUATE.name, grade, classId, isDd = false, isInternational = false)

/** シミュレーション内だけの状態。永続化せず、端末の日付や実際の所属・時間割・履歴は変更しない。 */
internal data class NittcYearSimulationState(
    val scenario: NittcYearSimulationScenario,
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
internal fun nittcYearSimulationJumpDates(): List<LocalDate> {
    val base = NITTC_YEAR_SIMULATION_BASE_YEAR
    return listOf(LocalDate.of(base, 12, 31), LocalDate.of(base + 1, 1, 1), LocalDate.of(base + 1, 3, 31), LocalDate.of(base + 1, 4, 1))
}

/** 開発者向けビルド（IntDev）だけで使える。正式版などのリリースでは設定項目ごと表示しない。 */
internal fun nittcYearSimulationAvailable(versionName: String): Boolean = isIntDevBuild(versionName)
