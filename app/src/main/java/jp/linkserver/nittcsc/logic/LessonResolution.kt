package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.ChangedLessonEntity
import jp.linkserver.nittcsc.data.DayType
import jp.linkserver.nittcsc.data.LessonEntity
import jp.linkserver.nittcsc.data.LessonMode
import jp.linkserver.nittcsc.sktjf.SktjfCycle
import jp.linkserver.nittcsc.sktjf.SktjfElectiveSchedule
import jp.linkserver.nittcsc.sktjf.SktjfElectiveSlotResult
import jp.linkserver.nittcsc.sktjf.SktjfTimedSchedule
import jp.linkserver.nittcsc.sktjf.SktjfTimedSlotResult
import jp.linkserver.nittcsc.sktjf.SktjfWeekSelection
import jp.linkserver.nittcsc.sktjf.resolvedLesson
import jp.linkserver.nittcsc.sktjf.selectedLesson
import java.time.LocalDate
import jp.linkserver.nittcsc.data.ResolvedLesson

private val NO_LESSON_STYLE_SUBJECTS = setOf("補講", "延長枠")

fun applyChangedLesson(
    baseLesson: ResolvedLesson?,
    changedLesson: ChangedLessonEntity?
): ResolvedLesson? {
    return changedLesson?.let {
        ResolvedLesson(
            subject = it.subject,
            teacher = it.teacher,
            location = it.location
        )
    } ?: baseLesson
}

fun ResolvedLesson?.usesNoLessonAppearance(): Boolean {
    return this == null || subject.trim() in NO_LESSON_STYLE_SUBJECTS
}

/** 枠の所属が未確定でも、配信が枠を管理している場合は通常授業へ戻さない。 */
internal fun resolveTimetableSlot(
    date: LocalDate,
    key: LessonKey,
    dayType: DayType,
    ordinary: LessonEntity?,
    timedSchedule: SktjfTimedSchedule?,
    electiveSchedule: SktjfElectiveSchedule?,
    includeOrdinaryLessonId: Boolean = false
): ResolvedLesson? {
    val cycle = if (dayType == DayType.B) SktjfCycle.B else SktjfCycle.A
    val period = key.slotIndex + 1
    when (val elective = electiveSchedule?.resolve(key.academicYear, key.timetableTerm, key.dayOfWeek, period, date, cycle)) {
        SktjfElectiveSlotResult.Unconfirmed -> return null
        is SktjfElectiveSlotResult.Managed -> return elective.selectedLesson()
        null, SktjfElectiveSlotResult.Unmanaged -> Unit
    }
    return when (val timed = timedSchedule?.resolve(key.academicYear, key.timetableTerm, key.dayOfWeek, period, date, cycle)) {
        is SktjfTimedSlotResult.Managed -> (timed.selection as? SktjfWeekSelection.Selected)?.value?.resolvedLesson()
        null, SktjfTimedSlotResult.Unmanaged -> ordinary?.let { resolveOrdinaryLesson(it, dayType, includeOrdinaryLessonId) }
    }
}

internal fun resolveOrdinaryLesson(row: LessonEntity, dayType: DayType, includeLessonId: Boolean = false): ResolvedLesson? {
    val id = row.id.takeIf { includeLessonId && it > 0 }
    val lesson = when (row.mode) {
        LessonMode.WEEKLY -> ResolvedLesson(row.weeklySubject, row.weeklyTeacher, row.weeklyLocation, lessonId = id)
        LessonMode.ALTERNATING -> when (dayType) {
            DayType.A -> ResolvedLesson(row.aSubject, row.aTeacher, row.aLocation, lessonId = id)
            DayType.B -> ResolvedLesson(row.bSubject, row.bTeacher, row.bLocation, lessonId = id)
            DayType.HOLIDAY -> return null
        }
    }
    return lesson.takeIf { it.subject.isNotBlank() }
}
