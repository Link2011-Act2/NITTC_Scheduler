package jp.linkserver.nittcsc.ui

import jp.linkserver.pyrite.screen.PyriteNavigationDirection

internal const val TASK_EDITOR = "taskEditor"

/** 表示中のフラグを画面の重なり順に並べる。先頭を閉じた後に見える画面が戻り先。 */
internal fun schedulerScreens(
    oss: Boolean = false,
    update: Boolean = false,
    about: Boolean = false,
    nearbySync: Boolean = false,
    syncDiscovery: Boolean = false,
    sync: Boolean = false,
    vlm: Boolean = false,
    specialTimetableSettings: Boolean = false,
    settings: Boolean = false,
    lessonChange: Boolean = false,
    examEditor: Boolean = false,
    examPeriods: Boolean = false,
    examFromTimetable: Boolean = false,
    qrShare: Boolean = false,
    lessonSearch: Boolean = false,
    taskPlanCalendar: Boolean = false,
    taskEditor: Boolean = false
): List<String> = buildList {
    if (oss) add("oss")
    if (update) add("update")
    if (about) add("about")
    if (nearbySync) add("nearbySync")
    if (syncDiscovery) add("syncDiscovery")
    if (sync) add("sync")
    if (vlm) add("vlm")
    if (specialTimetableSettings) add("specialTimetableSettings")
    if (settings || about) add("settings")
    if (lessonChange) add("lessonChange")
    if (examEditor) add("examTimetableEditor")
    // 時間割から直接開いた編集画面では closeExamTimetableEditor が期間一覧も閉じる。
    if (examPeriods && !(examEditor && examFromTimetable)) add("examTimetablePeriods")
    if (qrShare) add("qrShare")
    if (lessonSearch) add("lessonSearch")
    if (taskPlanCalendar) add("taskPlanCalendar")
    if (taskEditor) add(TASK_EDITOR)
    add("main")
}

/** 編集画面とメイン画面の間だけは従来の専用モーションを使う。 */
internal fun schedulerNavigationDirection(initial: String, target: String): PyriteNavigationDirection =
    if (schedulerScreenDepth(target) < schedulerScreenDepth(initial)) {
        PyriteNavigationDirection.Backward
    } else {
        PyriteNavigationDirection.Forward
    }

private fun schedulerScreenDepth(screen: String): Int = when (screen) {
    "main", TASK_EDITOR -> 0
    "settings", "lessonChange", "examTimetablePeriods", "qrShare", "lessonSearch", "taskPlanCalendar", "vlm" -> 1
    "about", "sync", "specialTimetableSettings", "examTimetableEditor" -> 2
    "oss", "update", "syncDiscovery" -> 3
    "nearbySync" -> 4
    else -> 1
}
