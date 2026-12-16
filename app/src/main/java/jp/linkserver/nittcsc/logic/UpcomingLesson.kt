package jp.linkserver.nittcsc.logic

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.ceil

enum class UpcomingLessonPhase {
    ONGOING,
    UPCOMING
}

/** UIやウィジェットに依存しない、次の授業を選ぶための候補。 */
data class UpcomingLessonCandidate<T>(
    val date: LocalDate,
    val slotIndex: Int,
    val slotLabel: String,
    val start: LocalTime,
    val end: LocalTime,
    val content: T
) {
    val startsAt: LocalDateTime get() = date.atTime(start)
    val endsAt: LocalDateTime get() = date.atTime(end)
}

data class UpcomingLessonSelection<T>(
    val candidate: UpcomingLessonCandidate<T>,
    val phase: UpcomingLessonPhase
)

internal data class LessonProgress(val remainingFraction: Float, val remainingMinutes: Int)

internal fun UpcomingLessonCandidate<*>.progressAt(now: LocalDateTime): LessonProgress? {
    if (now < startsAt || now >= endsAt) return null
    val duration = Duration.between(startsAt, endsAt).toNanos()
    val remaining = Duration.between(now, endsAt).toNanos()
    return LessonProgress(
        remainingFraction = (remaining.toDouble() / duration).toFloat(),
        remainingMinutes = ceil(remaining.toDouble() / Duration.ofMinutes(1).toNanos()).toInt()
    )
}

/** 授業中ならその授業を、そうでなければ開始時刻が最も近い授業を返す。 */
fun <T> findUpcomingLesson(
    candidates: Iterable<UpcomingLessonCandidate<T>>,
    now: LocalDateTime
): UpcomingLessonSelection<T>? {
    val candidate = candidates
        .asSequence()
        .filter { it.endsAt.isAfter(now) }
        .minWithOrNull(compareBy<UpcomingLessonCandidate<T>> { it.startsAt }.thenBy { it.slotIndex })
        ?: return null

    val phase = if (!now.isBefore(candidate.startsAt) && now.isBefore(candidate.endsAt)) {
        UpcomingLessonPhase.ONGOING
    } else {
        UpcomingLessonPhase.UPCOMING
    }
    return UpcomingLessonSelection(candidate = candidate, phase = phase)
}

/** カード専用。共通の次の授業検索（ウィジェットなど）の検索範囲は変えない。 */
fun <T> findTodaysUpcomingLesson(
    candidates: Iterable<UpcomingLessonCandidate<T>>,
    now: LocalDateTime,
    displayedDate: LocalDate,
    arrivalTime: LocalTime? = null
): UpcomingLessonSelection<T>? {
    if (displayedDate != now.toLocalDate()) return null
    val selection = findUpcomingLesson(candidates.filter { it.date == displayedDate }, now) ?: return null
    // 1限を隠している間に2限が繰り上がって表示されないよう、選択後に判定する。
    if (selection.candidate.slotIndex == 0 && arrivalTime != null && now.toLocalTime() < arrivalTime) return null
    return selection
}
