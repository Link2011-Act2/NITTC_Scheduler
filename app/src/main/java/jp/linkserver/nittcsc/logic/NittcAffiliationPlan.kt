package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcProgram
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.NittcYearTransitionEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.data.validateProfile

/** 利用モード・年度別の所属・年度の進路の保存済み状態。 */
internal data class NittcAffiliationState(
    val mode: UsageModeEntity?,
    val profiles: List<NittcProfileEntity>,
    val transitions: List<NittcYearTransitionEntity>
)

/** 保存時に書き込む内容。削除するのは保留の記録だけで、所属は削除しない。 */
internal data class NittcAffiliationChange(
    val mode: UsageModeEntity? = null,
    val profiles: List<NittcProfileEntity> = emptyList(),
    val transitions: List<NittcYearTransitionEntity> = emptyList(),
    val deletedTransitionYears: Set<Int> = emptySet()
)

internal fun NittcAffiliationState.applying(change: NittcAffiliationChange): NittcAffiliationState {
    val years = change.profiles.map { it.academicYear }.toSet()
    val transitionYears = change.transitions.map { it.academicYear }.toSet()
    return NittcAffiliationState(
        mode = change.mode ?: mode,
        profiles = (profiles.filter { it.academicYear !in years } + change.profiles).sortedBy { it.academicYear },
        transitions = (transitions.filter { it.academicYear !in transitionYears && it.academicYear !in change.deletedTransitionYears } +
            change.transitions).sortedBy { it.academicYear }
    )
}

/**
 * 学校と所属・年度の進路を保存できるかの判定と、書き込む内容の決定。
 * データベースへの保存と開発者向けの年度切り替えシミュレーションの両方がこの判定を使う。
 * 画面を開いた時点の値（expected）と現在の値が違えば、ほかの操作と競合したものとして保存しない（null）。
 */
internal object NittcAffiliationPlanner {
    /**
     * 利用モードと複数年度の所属をまとめて保存する。[expectedProfiles] には保存する各年度の、画面を開いた時点の所属を入れる。
     * 所属を保存した年度に保留の記録があれば取り消す。
     */
    fun configuration(
        state: NittcAffiliationState, expectedMode: UsageModeEntity?, expectedProfiles: Map<Int, NittcProfileEntity?>,
        mode: SchedulerUsageMode, profiles: List<NittcProfileEntity>
    ): NittcAffiliationChange? {
        require(mode == SchedulerUsageMode.NITTC || profiles.isEmpty())
        require(profiles.map { it.academicYear }.distinct().size == profiles.size)
        profiles.forEach { it.validateProfile(); require(expectedProfiles.containsKey(it.academicYear)) }
        if (state.mode != expectedMode) return null
        if (profiles.any { profile -> state.profiles.singleOrNull { it.academicYear == profile.academicYear } != expectedProfiles[profile.academicYear] })
            return null
        val deferred = profiles.map { it.academicYear }.filter { year ->
            state.transitions.any { it.academicYear == year && it.outcome == NittcYearOutcome.DEFERRED.name }
        }.toSet()
        return NittcAffiliationChange(
            mode = UsageModeEntity(mode = mode.name, migratedFromLegacy = state.mode?.migratedFromLegacy ?: false),
            profiles = profiles, deletedTransitionYears = deferred)
    }

    /** 卒業・保留のように、所属を設定せずに進路だけを記録する。 */
    fun record(
        state: NittcAffiliationState, year: Int, expectedMode: UsageModeEntity?, expectedProfile: NittcProfileEntity?,
        expectedTransition: NittcYearTransitionEntity?, outcome: NittcYearOutcome
    ): NittcAffiliationChange? {
        require(year in 1900..9998 && outcome in setOf(NittcYearOutcome.GRADUATED, NittcYearOutcome.DEFERRED))
        if (expectedMode?.mode != SchedulerUsageMode.NITTC.name || state.mode != expectedMode ||
            state.profiles.singleOrNull { it.academicYear == year } != expectedProfile ||
            state.transitions.singleOrNull { it.academicYear == year } != expectedTransition || expectedProfile != null) return null
        if (outcome == NittcYearOutcome.GRADUATED) {
            val previous = state.profiles.singleOrNull { it.academicYear == year - 1 }
            if (previous.validUndergraduateFor(year - 1)?.grade != 5) return null
        }
        return NittcAffiliationChange(transitions = listOf(NittcYearTransitionEntity(year, outcome.name)))
    }

    /** 初期表示後に直前年度の所属が変更されていた場合も競合として扱う。 */
    fun saveYearAffiliation(
        state: NittcAffiliationState, year: Int, expectedMode: UsageModeEntity?, expectedProfile: NittcProfileEntity?,
        expectedTransition: NittcYearTransitionEntity?, expectedPrevious: NittcProfileEntity?, profile: NittcProfileEntity
    ): NittcAffiliationChange? {
        if (state.profiles.singleOrNull { it.academicYear == year - 1 } != expectedPrevious) return null
        return complete(state, year, expectedMode, expectedProfile, expectedTransition, inferYearOutcome(expectedPrevious, profile), profile)
    }

    /** 判定できた進路と所属を一緒に保存する。進路が不明な場合も、その年度の保留は解除する。 */
    fun complete(
        state: NittcAffiliationState, year: Int, expectedMode: UsageModeEntity?, expectedProfile: NittcProfileEntity?,
        expectedTransition: NittcYearTransitionEntity?, outcome: NittcYearOutcome?, profile: NittcProfileEntity
    ): NittcAffiliationChange? {
        require(outcome == null || outcome in setOf(NittcYearOutcome.PROMOTED, NittcYearOutcome.REPEATED, NittcYearOutcome.TRANSFERRED, NittcYearOutcome.ADVANCED))
        require(profile.academicYear == year && (outcome != NittcYearOutcome.ADVANCED || profile.program == NittcProgram.ADVANCED.name))
        profile.validateProfile()
        if (expectedMode?.mode != SchedulerUsageMode.NITTC.name || state.mode != expectedMode ||
            state.profiles.singleOrNull { it.academicYear == year } != expectedProfile ||
            state.transitions.singleOrNull { it.academicYear == year } != expectedTransition) return null
        return NittcAffiliationChange(profiles = listOf(profile),
            transitions = if (outcome == null) emptyList() else listOf(NittcYearTransitionEntity(year, outcome.name)),
            deletedTransitionYears = if (outcome == null && expectedTransition?.outcome == NittcYearOutcome.DEFERRED.name) setOf(year) else emptySet())
    }
}

internal fun inferYearOutcome(previous: NittcProfileEntity?, profile: NittcProfileEntity): NittcYearOutcome? {
    val prior = previous.validUndergraduateFor(profile.academicYear - 1) ?: return null
    if (profile.validUndergraduateFor(profile.academicYear) == null || profile.grade !in prior.grade..prior.grade + 1) return null
    val before = NittcAffiliationSelection.fromProfile(prior.grade, prior.classId)
    val after = NittcAffiliationSelection.fromProfile(profile.grade, profile.classId)
    return when {
        before.course != null && before.course != after.course -> NittcYearOutcome.TRANSFERRED
        after.grade == before.grade -> NittcYearOutcome.REPEATED
        else -> NittcYearOutcome.PROMOTED
    }
}
