package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.SchoolCalendarRevision
import jp.linkserver.nittcsc.data.newerCalendarVersion
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.SktjfSourceStateEntity
import jp.linkserver.nittcsc.data.NittcYearTransitionEntity
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.SchoolTermTarget
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.logic.automaticSchoolTermTargets
import jp.linkserver.nittcsc.logic.nittcGraduatedForYear
import jp.linkserver.nittcsc.logic.timetableTermFromSktjfCode

internal data class SktjfUpdateSnapshot(val mode: SchedulerUsageMode?, val profiles: List<NittcProfileEntity>,
    val sourceStates: List<SktjfSourceStateEntity>, val yearTransitions: List<NittcYearTransitionEntity> = emptyList())
/** [preparation] は現在の学期ではなく、次学期の準備として案内する配信。 */
internal data class SktjfAutomaticOffer(val key: SktjfUpdateKey, val kind: SktjfUpdateKind, val document: SktjfDocument,
    val timed: SktjfV2Candidate? = null, val selections: SktjfV3Candidate? = null, val preparation: Boolean = false)
internal fun SktjfSourceStateEntity.isLocalSktjfSource(): Boolean =
    runCatching { SktjfBaselineCodec.decode(baselineJson).localFile }.getOrDefault(false)
internal fun SktjfSourceStateEntity?.officialSktjfRevision(): String? =
    this?.takeUnless { it.isLocalSktjfSource() }?.revision
internal sealed interface SktjfAutomaticCheckResult {
    val retryCalendar: Boolean get() = this == Failed || this == Stale
    data class Available(val offer: SktjfAutomaticOffer, override val retryCalendar: Boolean = false) : SktjfAutomaticCheckResult
    data class NeedsAffiliation(val year: Int, val revision: String, override val retryCalendar: Boolean = false) : SktjfAutomaticCheckResult
    data object NoUpdate : SktjfAutomaticCheckResult
    data object Failed : SktjfAutomaticCheckResult
    data object Stale : SktjfAutomaticCheckResult
}

/** 自動確認を行うのは、現在の年度か次年度の所属があるときだけ。 */
internal fun sktjfAutomaticCheckRelevant(profiles: List<NittcProfileEntity>, currentYear: Int): Boolean =
    profiles.any { it.academicYear in currentYear..(currentYear + 1) }

/**
 * Never write a timetable or acknowledge an offer while checking the network.
 * 確認対象は現在の学期と次学期の準備だけで、終了済みの学期は扱わない（手動取り込みは別経路）。
 * [declined] は初期設定で自動入力を断った年度・学期・所属で、未適用のままなら案内しない。
 */
internal suspend fun checkSktjfUpdates(
    year: Int, preferredTerm: String,
    snapshot: suspend () -> SktjfUpdateSnapshot,
    acknowledged: (SktjfUpdateKey) -> String?,
    discover: suspend (Int, String) -> SktjfDiscoveryResult,
    fetch: suspend (String, String) -> SktjfFetchResult,
    manifest: suspend (String) -> SktjfManifest? = { null },
    semestersEnabled: Boolean = true,
    savedTarget: SktjfUpdateKey? = null,
    declined: (SktjfUpdateKey) -> Boolean = { false },
    calendarRevision: suspend (Int, String) -> SchoolCalendarRevision? = { _, _ -> null },
    calendarOnly: suspend (String, SktjfFetchResult.Success) -> Boolean? = { _, _ -> false }
): SktjfAutomaticCheckResult {
    require(year in 1900..9997 && preferredTerm in setOf("S", "F"))
    val before = snapshot()
    if (before.mode != SchedulerUsageMode.NITTC) return SktjfAutomaticCheckResult.NoUpdate
    val current = SchoolTermRef(year, requireNotNull(timetableTermFromSktjfCode(preferredTerm)))
    val targets = if (savedTarget == null) automaticSchoolTermTargets(current, semestersEnabled) else {
        val term = if (savedTarget.academicYear == year) current else SchoolTermRef(year + 1, TimetableTerm.FIRST)
        if (savedTarget.academicYear != term.academicYear || savedTarget.term != term.sktjfCode ||
            before.profiles.none { it.academicYear == term.academicYear && it.classId == savedTarget.classId })
            return SktjfAutomaticCheckResult.Stale
        listOf(SchoolTermTarget(term, preparation = term != current))
    }
    for (target in targets) {
        val targetYear = target.ref.academicYear
        val term = target.ref.sktjfCode
        if (nittcGraduatedForYear(targetYear, before.profiles, before.yearTransitions)) continue
        val profile = before.profiles.singleOrNull { it.academicYear == targetYear }
        if (profile == null) {
            if (before.yearTransitions.any { it.academicYear == targetYear && it.outcome == NittcYearOutcome.DEFERRED.name }) continue
            if (targetYear == year + 1 && before.profiles.any { it.academicYear == year }) {
                when (val found = discover(targetYear, "S")) {
                    is SktjfDiscoveryResult.Found -> {
                        val value = manifest(found.revision) ?: return SktjfAutomaticCheckResult.Failed
                        if (value.academicYear != targetYear || value.term != "S" || value.revision != found.revision)
                            return SktjfAutomaticCheckResult.Failed
                        if (snapshot() != before) return SktjfAutomaticCheckResult.Stale
                        return SktjfAutomaticCheckResult.NeedsAffiliation(targetYear, found.revision)
                    }
                    SktjfDiscoveryResult.NotPublished -> Unit
                    else -> return SktjfAutomaticCheckResult.Failed
                }
            }
            continue
        }
        if (!isSktjfUndergraduateClass(profile.classId)) continue
        val key = SktjfUpdateKey(targetYear, term, profile.classId)
        val source = before.sourceStates.singleOrNull { it.academicYear == targetYear && it.term == term && it.classId == profile.classId }
        if (source == null && declined(key)) continue
        val discovery = discover(targetYear, term)
        if (discovery == SktjfDiscoveryResult.NotPublished) continue
        val revision = (discovery as? SktjfDiscoveryResult.Found)?.revision ?: return SktjfAutomaticCheckResult.Failed
        val previous = source.officialSktjfRevision()
        val decision = sktjfNoticeDecision(key, revision, previous, acknowledged(key))
        if (decision == SktjfNoticeDecision.Invalid) return SktjfAutomaticCheckResult.Failed
        if (decision !is SktjfNoticeDecision.Offer) continue
        val calendar = calendarRevision(targetYear, term)?.takeIf { it.classId == key.classId }
        if (calendar != null) {
            if (calendar.revision != revision && !newerCalendarVersion(calendar.revision, revision)) continue
            if (!calendar.needsRefresh && calendar.revision == revision && previous != null &&
                calendar.equivalentTo == previous) continue
        }
        val result = fetch(revision, profile.classId)
        if (result == SktjfFetchResult.ClassNotFound) continue
        val success = result as? SktjfFetchResult.Success ?: return SktjfAutomaticCheckResult.Failed
        val doc = success.document
        if (doc.academicYear != key.academicYear || doc.term != key.term || doc.classId != key.classId || doc.revision != revision)
            return SktjfAutomaticCheckResult.Failed
        if (decision.kind == SktjfUpdateKind.REVISION && previous != null) {
            when (calendarOnly(previous, success)) {
                true -> continue
                null -> return SktjfAutomaticCheckResult.Failed
                false -> Unit
            }
        }
        if (snapshot() != before) return SktjfAutomaticCheckResult.Stale
        return SktjfAutomaticCheckResult.Available(
            SktjfAutomaticOffer(key, decision.kind, doc, success.timed, success.selections, target.preparation))
    }
    return if (snapshot() == before) SktjfAutomaticCheckResult.NoUpdate else SktjfAutomaticCheckResult.Stale
}
