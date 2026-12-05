package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.SettingsEntity
import java.time.LocalDate

/** 年度と学期の組。前後期を分けない場合は [TimetableTerm.FIRST] が年度全体を表す。 */
data class SchoolTermRef(val academicYear: Int, val term: TimetableTerm) : Comparable<SchoolTermRef> {
    val sktjfCode: String get() = term.sktjfCode

    override fun compareTo(other: SchoolTermRef): Int =
        compareValuesBy(this, other, { it.academicYear }, { it.term.ordinal })
}

val TimetableTerm.sktjfCode: String get() = if (this == TimetableTerm.FIRST) "S" else "F"

fun timetableTermFromSktjfCode(code: String): TimetableTerm? = when (code) {
    "S" -> TimetableTerm.FIRST
    "F" -> TimetableTerm.SECOND
    else -> null
}

/** 後期開始日設定と前後期の有無を考慮して、日付が属する年度・学期を返す。 */
fun schoolTermForDate(
    date: LocalDate,
    semesterTimetablesEnabled: Boolean,
    secondTermStartMonth: Int = 10,
    secondTermStartDay: Int = 1
): SchoolTermRef = SchoolTermRef(
    academicYearForDate(date),
    timetableTermForDate(date, semesterTimetablesEnabled, secondTermStartMonth, secondTermStartDay)
)

fun SettingsEntity.schoolTermForDate(date: LocalDate): SchoolTermRef =
    schoolTermForDate(date, enableSemesterTimetables, secondTermStartMonth, secondTermStartDay)

/** 設定の読み込み前は学校標準（前後期あり・10月1日）として扱う。 */
fun currentSchoolTerm(settings: SettingsEntity?, today: LocalDate = LocalDate.now()): SchoolTermRef =
    settings?.schoolTermForDate(today) ?: schoolTermForDate(today, true)

/**
 * 配信の自動確認対象。[preparation] は現在の時間割ではなく次学期の準備として案内する対象。
 * 終了済みの学期は含めない。
 */
data class SchoolTermTarget(val ref: SchoolTermRef, val preparation: Boolean)

fun automaticSchoolTermTargets(current: SchoolTermRef, semesterTimetablesEnabled: Boolean): List<SchoolTermTarget> {
    val nextYearFirst = SchoolTermRef(current.academicYear + 1, TimetableTerm.FIRST)
    val next = when {
        !semesterTimetablesEnabled -> nextYearFirst
        current.term == TimetableTerm.FIRST -> SchoolTermRef(current.academicYear, TimetableTerm.SECOND)
        else -> nextYearFirst
    }
    return listOf(SchoolTermTarget(current, false), SchoolTermTarget(next, true))
}
