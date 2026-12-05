package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.LessonEntity
import jp.linkserver.nittcsc.data.LessonMode

/** 空の授業行は事前に作成されるため、表示される授業名が入力された行だけを設定済みとして数える。 */
fun LessonEntity.hasConfiguredTimetableContent(): Boolean = when (mode) {
    LessonMode.WEEKLY -> weeklySubject.isNotBlank()
    LessonMode.ALTERNATING -> aSubject.isNotBlank() || bSubject.isNotBlank()
}

/**
 * 年度・学期ごとに独立して時間割の設定状況を判定する。
 * [additionalConfigured] には配信の適用履歴・追加授業・選択授業など、
 * 通常授業行以外から設定済みと分かる学期を渡す。
 */
fun configuredTimetableTerms(
    lessons: Collection<LessonEntity>,
    additionalConfigured: Collection<SchoolTermRef> = emptyList()
): Set<SchoolTermRef> = lessons.asSequence()
    .filter { it.hasConfiguredTimetableContent() }
    .map { SchoolTermRef(it.academicYear, it.timetableTerm) }
    .toSet() + additionalConfigured

/**
 * 時間割未設定の案内を出す学期かどうか。終了済みの学期は案内しない。
 * 前期の設定状況は後期の判定に影響しない。
 */
fun timetableTermNeedsSetup(target: SchoolTermRef, current: SchoolTermRef, configured: Set<SchoolTermRef>): Boolean =
    target >= current && target !in configured
