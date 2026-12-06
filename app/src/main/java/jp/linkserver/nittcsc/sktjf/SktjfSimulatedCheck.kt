package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.logic.NittcYearSimulationState
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.timetableTermFromSktjfCode
import java.time.Instant

/**
 * 年度切り替えシミュレーションで、通常と同じ [checkSktjfUpdates] を仮想的な配信状況で実行する。
 * 配信の有無だけを返し、時間割の取得は常に「該当クラスなし」とするため、時間割の取得・適用や通信は起きない。
 */
internal suspend fun checkSimulatedSktjfUpdates(
    state: NittcYearSimulationState, current: SchoolTermRef, semestersEnabled: Boolean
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
        fetch = { _, _ -> SktjfFetchResult.ClassNotFound },
        manifest = { value ->
            parseSktjfRevision(value)?.let { SktjfManifest(it.year, it.term, value, Instant.EPOCH, emptyList()) }
        },
        semestersEnabled = semestersEnabled
    )
}
