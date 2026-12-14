package jp.linkserver.nittcsc.data

import androidx.room.Entity
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.logic.academicYearForDate
import jp.linkserver.nittcsc.logic.timetableTermForDate
import jp.linkserver.nittcsc.sktjf.*

/** 日程だけを取り込んでも、授業の適用版や学期の設定済み判定を進めない。 */
@Entity(tableName = "school_calendar_revisions", primaryKeys = ["academicYear", "term"])
data class SchoolCalendarRevision(
    val academicYear: Int, val term: String, val classId: String, val revision: String
)

internal fun newerCalendarVersion(existing: String?, revision: String): Boolean {
    val incoming = parseSktjfRevision(revision) ?: return false
    if (existing == null) return true
    val previous = parseSktjfRevision(existing) ?: return false
    return incoming.year == previous.year && incoming.term == previous.term &&
        (if (incoming.beta != previous.beta) !incoming.beta else incoming.number > previous.number)
}

internal fun SktjfDocument.validCalendarBounds(settings: SettingsEntity): Boolean {
    val tag = parseSktjfRevision(revision) ?: return false
    val expected = if (term == "S") TimetableTerm.FIRST else TimetableTerm.SECOND
    fun inTerm(date: java.time.LocalDate) = timetableTermForDate(date, true,
        settings.secondTermStartMonth, settings.secondTermStartDay) == expected
    return tag.year == academicYear && tag.term == term && isSktjfUndergraduateClass(classId) &&
        start <= end && inTerm(start) && inTerm(end) && calendar.isNotEmpty() &&
        calendar.all { it.date in start..end && academicYearForDate(it.date) == academicYear }
}

/** 呼び出し側のトランザクション内で日程とその版を一緒に更新する。 */
internal suspend fun SchedulerDao.storeOfficialCalendar(document: SktjfDocument, updateBaseline: Boolean): Boolean {
    val year = document.academicYear
    val term = document.term
    val settings = getSettings() ?: return false
    if (getUsageMode()?.mode != SchedulerUsageMode.NITTC.name || !document.validCalendarBounds(settings) ||
        getNittcProfilesOnce().singleOrNull { it.academicYear == year }?.classId != document.classId) return false
    val applied = getSchoolCalendarRevision(year, term)
    if (applied?.classId == document.classId && applied.revision != document.revision && !newerCalendarVersion(applied.revision, document.revision)) return false
    val source = getSktjfSourceStatesForPartition(year, term).singleOrNull { it.classId == document.classId }
    val lessonRevision = source.officialSktjfRevision()
    if (lessonRevision != null && lessonRevision != document.revision && !newerCalendarVersion(lessonRevision, document.revision)) return false

    val supported = document.calendar.mapNotNull { day ->
        (projectSktjfCalendarDay(day) as? SktjfCalendarProjection.Supported)
    }
    if (supported.isEmpty()) return false
    val current = getDayTypesInRange(document.start, document.end).associateBy { it.date }
    val changed = supported.map { it.day }.filter { current[it.date] != it }
    if (changed.isNotEmpty()) upsertDayTypes(changed)
    if (updateBaseline && source != null && lessonRevision != null && !source.requiresRelinking) {
        // 週数条件の計算も新しい日程に合わせ、授業・選択情報とその版は維持する。
        val old = SktjfSourceStateBackup.validated(source).baseline
        val days = old.calendar.days + supported.associate { it.original.date to it.original.content() }
        if (old.calendar.days != days) {
            val next = source.copy(baselineJson = SktjfBaselineCodec.encode(old.copy(calendar = old.calendar.copy(days = days))))
            SktjfSourceStateBackup.validate(next)
            upsertSktjfSourceStates(listOf(next))
        }
    }
    upsertSchoolCalendarRevision(SchoolCalendarRevision(year, term, document.classId, document.revision))
    return changed.isNotEmpty()
}
