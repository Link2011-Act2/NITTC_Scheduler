package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.DayType
import jp.linkserver.nittcsc.data.DayTypeEntity
import java.time.LocalDate

internal fun defaultDayType(date: LocalDate): DayType =
    if (date.dayOfWeek.value >= 6 || JapaneseHolidayCalculator.isHoliday(date)) DayType.HOLIDAY else DayType.A

/** 休業は読み出し時だけ重ねる。振替・試験などの指定と行事名を維持する。 */
internal fun rebuildDayType(date: LocalDate, existing: DayTypeEntity?, autoHoliday: Boolean): DayTypeEntity {
    if (existing == null) return DayTypeEntity(date, if (autoHoliday) DayType.HOLIDAY else DayType.A)
    if (!autoHoliday || existing.dayType == DayType.HOLIDAY || existing.overrideLessonDayOfWeek != null ||
        existing.overrideLessonDayType != null || existing.holidaySpecialLabel != null) return existing
    return existing.copy(dayType = DayType.HOLIDAY)
}
