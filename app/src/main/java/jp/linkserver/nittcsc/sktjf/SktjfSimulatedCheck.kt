package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.logic.NittcYearSimulationState
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.timetableTermFromSktjfCode
import java.time.Instant

/**
 * 年度切り替えシミュレーションで、通常と同じ [checkSktjfUpdates] を仮想的な配信状況で実行する。
 * 所属保存直後の対象には仮想配信を返す。セッションは結果の表示だけに使う。
 */
internal suspend fun checkSimulatedSktjfUpdates(
    state: NittcYearSimulationState, current: SchoolTermRef, semestersEnabled: Boolean, savedTarget: SktjfUpdateKey? = null
): SktjfAutomaticCheckResult {
    val snapshot = SktjfUpdateSnapshot(state.usageMode, state.affiliation.profiles, emptyList(), state.affiliation.transitions)
    fun revision(year: Int, term: String) = "$year.$term.1"
    return checkSktjfUpdates(
        current.academicYear, current.sktjfCode,
        snapshot = { snapshot },
        acknowledged = { null },
        discover = { year, term ->
            val ref = timetableTermFromSktjfCode(term)?.let { SchoolTermRef(year, it) }
            if (ref != null && ref in state.published) SktjfDiscoveryResult.Found(revision(year, term)) else SktjfDiscoveryResult.NotPublished
        },
        fetch = { revision, classId ->
            if (savedTarget == null) SktjfFetchResult.ClassNotFound else {
                val year = savedTarget.academicYear
                val term = savedTarget.term
                SktjfFetchResult.Success(SktjfManifest(year, term, revision, Instant.EPOCH, emptyList()),
                    SktjfDocument(year, term, state.today, state.today, classId, revision,
                        emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))
            }
        },
        manifest = { value ->
            parseSktjfRevision(value)?.let { SktjfManifest(it.year, it.term, value, Instant.EPOCH, emptyList()) }
        },
        semestersEnabled = semestersEnabled, savedTarget = savedTarget
    )
}
