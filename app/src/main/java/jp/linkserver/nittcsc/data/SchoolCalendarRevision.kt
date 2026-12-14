package jp.linkserver.nittcsc.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.logic.academicYearForDate
import jp.linkserver.nittcsc.logic.defaultDayType
import jp.linkserver.nittcsc.logic.timetableTermForDate
import jp.linkserver.nittcsc.sktjf.*
import java.time.LocalDate

/** 日程だけを取り込んでも、授業の適用版や学期の設定済み判定を進めない。 */
@Entity(tableName = "school_calendar_revisions", primaryKeys = ["academicYear", "term"])
data class SchoolCalendarRevision(
    val academicYear: Int, val term: String, val classId: String, val revision: String,
    @ColumnInfo(defaultValue = "0") val needsRefresh: Boolean = false,
    /** この配信と授業内容が一致した、適用済み時間割の版。 */
    val equivalentTo: String? = null
)

internal suspend fun SchedulerDao.invalidateSchoolCalendars(dates: Collection<LocalDate>) {
    if (dates.isEmpty()) return
    val settings = getSettings() ?: return invalidateAllSchoolCalendars()
    dates.mapTo(mutableSetOf()) { date ->
        val term = timetableTermForDate(date, true, settings.secondTermStartMonth, settings.secondTermStartDay)
        academicYearForDate(date) to if (term == TimetableTerm.FIRST) "S" else "F"
    }.forEach { (year, term) -> invalidateSchoolCalendar(year, term) }
}

/** 同期・QR の置換対象だけを比較する。削除された日も再取得の対象になる。 */
internal suspend fun SchedulerDao.replaceCalendarDays(
    previous: List<DayTypeEntity>, incoming: List<DayTypeEntity>, range: ClosedRange<LocalDate>? = null
) {
    val old = previous.associateBy { it.date }
    val next = incoming.associateBy { it.date }
    val changed = (old.keys + next.keys).filter { old[it] != next[it] }
    if (changed.isEmpty()) return
    invalidateSchoolCalendars(changed)
    if (range == null) deleteAllDayTypes() else deleteDayTypesInRange(range.start, range.endInclusive)
    upsertDayTypes(next.values.toList())
}

internal fun newerCalendarVersion(existing: String?, revision: String): Boolean {
    val incoming = parseSktjfRevision(revision) ?: return false
    if (existing == null) return true
    val previous = parseSktjfRevision(existing) ?: return false
    return incoming.year == previous.year && incoming.term == previous.term &&
        (if (incoming.beta != previous.beta) !incoming.beta else incoming.number > previous.number)
}

internal fun SchoolCalendarRevision?.shouldFetch(classId: String, incoming: String): Boolean =
    this == null || this.classId != classId || newerCalendarVersion(revision, incoming) ||
        (revision == incoming && needsRefresh)

internal fun SktjfDocument.validCalendarBounds(settings: SettingsEntity): Boolean {
    val tag = parseSktjfRevision(revision) ?: return false
    val expected = if (term == "S") TimetableTerm.FIRST else TimetableTerm.SECOND
    fun inTerm(date: LocalDate) = academicYearForDate(date) == academicYear && timetableTermForDate(date, true,
        settings.secondTermStartMonth, settings.secondTermStartDay) == expected
    return tag.year == academicYear && tag.term == term && isSktjfUndergraduateClass(classId) &&
        start <= end && inTerm(start) && inTerm(end) && calendar.isNotEmpty() &&
        calendar.all { it.date in start..end } && calendar.distinctBy { it.date }.size == calendar.size
}

/** 回次の根拠だけの変更も画面に反映する。端末間同期の対象は実際に書き換えた日程だけ。 */
internal suspend fun SchedulerDao.storeOfficialCalendar(
    document: SktjfDocument, updateBaseline: Boolean, onDaysChanged: suspend () -> Unit
): Boolean {
    val year = document.academicYear
    val term = document.term
    val settings = getSettings() ?: return false
    if (getUsageMode()?.mode != SchedulerUsageMode.NITTC.name || !document.validCalendarBounds(settings) ||
        getNittcProfilesOnce().singleOrNull { it.academicYear == year }?.classId != document.classId) return false
    val applied = getSchoolCalendarRevision(year, term)
    if (!applied.shouldFetch(document.classId, document.revision)) return false
    val source = getSktjfSourceStatesForPartition(year, term).singleOrNull { it.classId == document.classId }
    val old = source?.let { SktjfSourceStateBackup.validated(it).baseline }?.takeUnless { it.localFile }
    val lessonRevision = source?.revision?.takeIf { old != null }
    if (lessonRevision != null && lessonRevision != document.revision && !newerCalendarVersion(lessonRevision, document.revision)) return false

    val baseline = document.calendarBaseline()
    val supported = baseline.days.mapNotNull { (date, content) -> content.project(date) }
    if (supported.isEmpty()) return false
    val current = getDayTypesInRange(document.start, document.end).associateBy { it.date }
    val changed = supported.filterTo(mutableListOf()) { current[it.date] != it }
    // 平日の省略は形式検証で拒否される。週末の振替が消えた場合は旧配信と一致する行だけ戻す。
    for ((date, content) in old?.calendar?.days.orEmpty()) {
        if (date.dayOfWeek.value < 6 || date in baseline.days || date !in document.start..document.end) continue
        val row = current[date] ?: continue
        val ordinary = DayTypeEntity(date, defaultDayType(date))
        if (row != ordinary && row == content.project(date)) changed += ordinary
    }
    if (changed.isNotEmpty()) {
        upsertDayTypes(changed)
        onDaysChanged()
    }
    // 回次の根拠には最新の公式表だけを使う。欠落・未確定の日を旧版の授業日で埋めない。
    // 日程として表現できない日は端末の行を維持し、授業のリンク状態や適用版にも触れない。
    val baselineChanged = updateBaseline && old != null && old.calendar != baseline
    if (baselineChanged) {
        val next = source.copy(baselineJson = SktjfBaselineCodec.encode(old.copy(calendar = baseline)))
        SktjfSourceStateBackup.validate(next)
        upsertSktjfSourceStates(listOf(next))
    }
    upsertSchoolCalendarRevision(SchoolCalendarRevision(year, term, document.classId, document.revision))
    return changed.isNotEmpty() || baselineChanged
}
