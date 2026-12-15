package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.DayType
import jp.linkserver.nittcsc.data.LongBreakEntity
import jp.linkserver.nittcsc.data.SchoolVacationEntity
import jp.linkserver.nittcsc.data.schoolVacationType
import java.time.LocalDate

private data class BreakKey(val type: String, val first: LocalDate, val last: LocalDate)

// 比較時だけ両端の土日祝を除く。振替授業など端末の日種別は参照しない。
private fun breakKey(name: String, start: LocalDate, end: LocalDate): BreakKey? {
    val type = when (val type = schoolVacationType(name.trim())) {
        null -> return null
        "year_end" -> "spring"
        else -> type
    }
    if (start > end) return null
    var first = start
    var last = end
    while (defaultDayType(first) == DayType.HOLIDAY) {
        if (first == last) return null
        first = first.plusDays(1)
    }
    while (last > first && defaultDayType(last) == DayType.HOLIDAY) last = last.minusDays(1)
    return BreakKey(type, first, last)
}

internal fun duplicateLongBreaks(
    manual: List<LongBreakEntity>, official: List<SchoolVacationEntity>
): List<LongBreakEntity> {
    if (manual.isEmpty()) return emptyList()
    val keys = official.mapNotNullTo(mutableSetOf()) { event ->
        val period = event.base
        if (event.local != period || period.end == null) return@mapNotNullTo null
        breakKey(period.name, period.start, period.end)
    }
    if (keys.isEmpty()) return emptyList()
    return manual.filter { breakKey(it.name, it.startDate, it.endDate) in keys }
}
