package jp.linkserver.nittcsc.logic

import kotlin.math.roundToInt

/** 日表示の授業コマ本文（科目名＋課題・予定・メモ）の配置計算結果（px）。 */
internal data class DayLessonBodyLayoutSpec(
    val stackDetails: Boolean,
    val subjectWidthPx: Int,
    val detailsWidthPx: Int
)

/**
 * 科目名と課題・予定・メモ詳細の幅配分および進行中授業時の縦積み判定を行う。
 * `DayScheduleTable` 内のカスタム Layout から呼び出し、`BoxWithConstraints` を使わずに同等の配置を保つ。
 */
internal fun computeDayLessonBodyLayout(
    maxWidthPx: Int,
    contentGapPx: Int,
    subjectMinWidthPx: Int,
    subjectPreferredWidthPx: Int,
    detailsMinWidthPx: Int,
    detailsNarrowFloorPx: Int,
    detailsPreferredWidthPx: Int,
    isOngoing: Boolean
): DayLessonBodyLayoutSpec {
    val safeMaxWidth = maxWidthPx.coerceAtLeast(0)
    val availableWidth = (safeMaxWidth - contentGapPx.coerceAtLeast(0)).coerceAtLeast(0)
    val clampedSubjectPreferred = subjectPreferredWidthPx.coerceAtLeast(subjectMinWidthPx)
    val clampedDetailsPreferred = detailsPreferredWidthPx.coerceAtLeast(detailsMinWidthPx)
    val resolvedDetailsMin = detailsMinWidthPx.coerceAtMost(
        (availableWidth * 0.4f).roundToInt().coerceAtLeast(detailsNarrowFloorPx)
    )
    val stackDetails = isOngoing && availableWidth < subjectMinWidthPx + detailsMinWidthPx
    if (stackDetails) {
        return DayLessonBodyLayoutSpec(
            stackDetails = true,
            subjectWidthPx = safeMaxWidth,
            detailsWidthPx = safeMaxWidth
        )
    }
    val detailsWidth = when {
        clampedSubjectPreferred + clampedDetailsPreferred <= availableWidth -> clampedDetailsPreferred
        clampedSubjectPreferred + resolvedDetailsMin <= availableWidth ->
            (availableWidth - clampedSubjectPreferred).coerceAtLeast(resolvedDetailsMin)
        else -> resolvedDetailsMin
    }.coerceIn(0, safeMaxWidth)
    val subjectWidth = (availableWidth - detailsWidth)
        .coerceAtLeast(subjectMinWidthPx)
        .coerceIn(0, safeMaxWidth)
    return DayLessonBodyLayoutSpec(
        stackDetails = false,
        subjectWidthPx = subjectWidth,
        detailsWidthPx = detailsWidth
    )
}
