package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.data.SchedulerRepository
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.shouldFetch
import jp.linkserver.nittcsc.logic.nittcGraduatedForYear
import kotlinx.coroutines.CancellationException

/** 出典と日程を除いた授業内容を比較する。端末側の選択や編集は比較に使わない。 */
internal fun SktjfFetchResult.Success.sameTimetableAs(other: SktjfFetchResult.Success): Boolean {
    fun SktjfDocument.content() = copy(revision = "", sources = emptyList(), calendar = emptyList(),
        lessons = lessons.map { it.copy(sources = emptyList()) }.sortedBy { it.id },
        slotCoverage = slotCoverage.map { it.copy(sources = emptyList()) }.sortedWith(compareBy({ it.dayOfWeek }, { it.period })))
    fun SktjfFetchResult.Success.groups() = selections?.selectionGroups?.map { it.copy(sources = emptyList()) }
    fun SktjfFetchResult.Success.schedule() = timed ?: selections?.timetable
    val left = schedule()
    val right = other.schedule()
    return document.content() == other.document.content() && groups() == other.groups() &&
        left?.ranges == right?.ranges && left?.weekEvidenceComplete == right?.weekEvidenceComplete &&
        left?.weeks?.mapValues { it.value.number } == right?.weeks?.mapValues { it.value.number } &&
        left?.series?.map { it.copy(sources = emptyList()) } == right?.series?.map { it.copy(sources = emptyList()) }
}

/** 休業・日程を先に保存し、その後のスナップショットで授業の案内を判定する。 */
internal suspend fun checkSchoolData(
    repository: SchedulerRepository, distribution: SktjfDistributionClient,
    year: Int, term: String, semestersEnabled: Boolean, savedTarget: SktjfUpdateKey?,
    acknowledged: (SktjfUpdateKey) -> String?, declined: (SktjfUpdateKey) -> Boolean,
    checkLessons: Boolean, onCalendarChanged: () -> Unit
): SktjfAutomaticCheckResult {
    require(year in 1900..9997 && term in setOf("S", "F"))
    val before = repository.sktjfUpdateSnapshot()
    if (before.mode != SchedulerUsageMode.NITTC) return SktjfAutomaticCheckResult.NoUpdate
    val client = distribution.forUpdateCheck()
    val files = mutableMapOf<Pair<String, String>, SktjfFetchResult>()
    suspend fun fetch(revision: String, classId: String) =
        files.getOrPut(revision to classId) { client.fetch(revision, classId) }

    var failed = false
    var changed = false
    fun unavailable(): Boolean {
        failed = true
        return false
    }
    suspend fun refresh(block: suspend () -> Boolean) {
        try {
            if (block()) changed = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    try {
        // 翌年度分には前年度の学年末休業の確定が含まれる。所属や時間割は不要。
        for (target in year..(year + 1)) refresh {
            val found = client.discoverVacations(target)
            if (found == SktjfDiscoveryResult.NotPublished) return@refresh false
            val tag = (found as? SktjfDiscoveryResult.Found)?.revision ?: return@refresh unavailable()
            val data = client.fetchVacations(tag) as? SktjfVacationFetchResult.Success ?: return@refresh unavailable()
            require(data.revision == tag.removePrefix(VACATION_TAG_PREFIX))
            repository.applySchoolVacations(data.revision, data.periods)
        }
        for (profile in before.profiles) {
            val target = profile.academicYear
            if (target !in year..(year + 1) || !isSktjfUndergraduateClass(profile.classId) ||
                nittcGraduatedForYear(target, before.profiles, before.yearTransitions)) continue
            for (code in listOf("S", "F")) refresh {
                val found = client.discover(target, code)
                if (found == SktjfDiscoveryResult.NotPublished) return@refresh false
                val revision = (found as? SktjfDiscoveryResult.Found)?.revision ?: return@refresh unavailable()
                val applied = repository.schoolCalendarRevision(target, code)
                if (!applied.shouldFetch(profile.classId, revision)) return@refresh false
                val result = fetch(revision, profile.classId)
                if (result == SktjfFetchResult.ClassNotFound) return@refresh false
                val doc = (result as? SktjfFetchResult.Success)?.document ?: return@refresh unavailable()
                require(doc.academicYear == target && doc.term == code && doc.classId == profile.classId && doc.revision == revision)
                repository.applySchoolCalendar(doc)
            }
        }
    } finally {
        if (changed) onCalendarChanged()
    }
    val result = if (!checkLessons) SktjfAutomaticCheckResult.NoUpdate else checkSktjfUpdates(
        year, term, repository::sktjfUpdateSnapshot, acknowledged, client::discover, ::fetch,
        client::verifiedManifest, semestersEnabled, savedTarget, declined, repository::schoolCalendarRevision
    ) { previous, current ->
        when (val old = fetch(previous, current.document.classId)) {
            is SktjfFetchResult.Success -> {
                val same = current.sameTimetableAs(old)
                if (same) repository.recordCalendarComparison(current.document, previous)
                same
            }
            // 旧版が撤去済みなら検証した新版を通常の確認対象に残す。通信・検証失敗は再試行する。
            SktjfFetchResult.ReleaseNotFound, SktjfFetchResult.ClassNotFound -> false
            else -> null
        }
    }
    if (!failed) return result
    // 一部の日程取得が失敗しても授業の案内は返し、日程だけは短い間隔で再確認する。
    return when (result) {
        is SktjfAutomaticCheckResult.Available -> result.copy(retryCalendar = true)
        is SktjfAutomaticCheckResult.NeedsAffiliation -> result.copy(retryCalendar = true)
        SktjfAutomaticCheckResult.NoUpdate -> SktjfAutomaticCheckResult.Failed
        else -> result
    }
}
