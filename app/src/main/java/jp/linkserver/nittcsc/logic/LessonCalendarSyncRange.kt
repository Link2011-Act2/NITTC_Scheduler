package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.LongBreakEntity
import java.time.LocalDate

internal fun defaultLessonCalendarSyncRange(
    today: LocalDate,
    termStart: LocalDate,
    termEnd: LocalDate,
    longBreaks: List<LongBreakEntity>
): Pair<LocalDate, LocalDate> {
    val normalizedTermStart = minOf(termStart, termEnd)
    val normalizedTermEnd = maxOf(termStart, termEnd)
    val referenceDate = today.coerceIn(normalizedTermStart, normalizedTermEnd)
    val mergedBreaks = mutableListOf<Pair<LocalDate, LocalDate>>()

    longBreaks
        .mapNotNull { longBreak ->
            val breakStart = maxOf(minOf(longBreak.startDate, longBreak.endDate), normalizedTermStart)
            val breakEnd = minOf(maxOf(longBreak.startDate, longBreak.endDate), normalizedTermEnd)
            (breakStart to breakEnd).takeIf { breakStart <= breakEnd }
        }
        .sortedBy { it.first }
        .forEach { current ->
            val previous = mergedBreaks.lastOrNull()
            if (previous != null && !current.first.isAfter(previous.second.plusDays(1))) {
                mergedBreaks[mergedBreaks.lastIndex] = previous.first to maxOf(previous.second, current.second)
            } else {
                mergedBreaks += current
            }
        }

    val currentBreak = mergedBreaks.firstOrNull { referenceDate in it.first..it.second }
    val start = currentBreak?.second
        ?: mergedBreaks.lastOrNull { it.second.isBefore(referenceDate) }?.second
        ?: normalizedTermStart
    val end = mergedBreaks.firstOrNull {
        it.first.isAfter(currentBreak?.second ?: referenceDate)
    }?.first ?: normalizedTermEnd

    return minOf(start, end) to maxOf(start, end)
}
