package jp.linkserver.nittcsc.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import jp.linkserver.nittcsc.logic.JapaneseHolidayCalculator
import jp.linkserver.nittcsc.logic.academicYearForDate
import java.time.LocalDate

data class SchoolVacationPeriod(
    val name: String,
    val start: LocalDate,
    val end: LocalDate?,
    val confirmedThrough: LocalDate,
    val estimatedEndMonth: Int?
)

@Entity(tableName = "school_vacations")
data class SchoolVacationEntity(
    @PrimaryKey val id: String,
    val revision: String,
    val sources: String,
    @Embedded(prefix = "base_") val base: SchoolVacationPeriod,
    @Embedded(prefix = "local_") val local: SchoolVacationPeriod?
)

// Keep the underlying calendar rows intact so shortening a vacation restores A/B information.
private fun vacationDay(date: LocalDate, existing: DayTypeEntity?): DayTypeEntity {
    if (existing?.overrideLessonDayOfWeek != null || existing?.overrideLessonDayType != null || existing?.holidaySpecialLabel != null) return existing
    return existing?.copy(dayType = DayType.HOLIDAY) ?: DayTypeEntity(date, DayType.HOLIDAY)
}

// A/B表の同名の休業だけが残っている日は、通常の日付の既定値に戻す。
private val vacationTypes = mapOf("春季休業" to "spring", "夏季休業" to "summer",
    "冬季休業" to "winter", "学年末休業" to "year_end")

internal fun List<DayTypeEntity>.withSchoolVacations(
    vacations: List<SchoolVacationEntity>,
    start: LocalDate = LocalDate.MIN,
    end: LocalDate = LocalDate.MAX,
    manual: List<LongBreakEntity> = emptyList()
): List<DayTypeEntity> {
    if (vacations.isEmpty() && manual.isEmpty()) return this
    val byId = vacations.associateBy { it.id }
    val days = associateByTo(mutableMapOf()) { it.date }
    for (day in this) {
        val date = day.date
        val type = vacationTypes[day.schoolEventName]
        if (type != null && day.dayType == DayType.HOLIDAY && day.holidaySpecialLabel == null &&
            day.overrideLessonDayOfWeek == null && day.overrideLessonDayType == null) {
            val event = byId["${academicYearForDate(date)}-$type"]
            if (event != null && event.local?.let { date in it.start..it.confirmedThrough } != true) {
                val holiday = date.dayOfWeek.value >= 6 || JapaneseHolidayCalculator.isHoliday(date)
                days[date] = DayTypeEntity(date, if (holiday) DayType.HOLIDAY else DayType.A)
            }
        }
        if (manual.any { date in it.startDate..it.endDate }) days[date] = vacationDay(date, days[date])
    }
    val periods = vacations.mapNotNull { it.local }
    for (period in periods) {
        var date = maxOf(start, period.start)
        val through = minOf(end, period.confirmedThrough)
        while (date <= through) {
            days[date] = vacationDay(date, days[date])
            if (date == through) break
            date = date.plusDays(1)
        }
    }
    return days.values.sortedBy { it.date }
}

internal suspend fun SchedulerDao.getEffectiveDayTypes(): List<DayTypeEntity> =
    getEffectiveDayTypes(getUsageMode()?.mode == SchedulerUsageMode.NITTC.name)

internal suspend fun SchedulerDao.getEffectiveDayTypes(nittc: Boolean): List<DayTypeEntity> {
    val days = getDayTypesOnce()
    return if (nittc) days.withSchoolVacations(getSchoolVacations(), manual = getLongBreaksOnce()) else days
}

internal suspend fun SchedulerDao.getEffectiveDayTypesInRange(
    nittc: Boolean, start: LocalDate, end: LocalDate
): List<DayTypeEntity> {
    val days = getDayTypesInRange(start, end)
    return if (nittc) days.withSchoolVacations(getSchoolVacations(), start, end, getLongBreaksOnce()) else days
}

internal suspend fun SchedulerDao.getEffectiveDayType(date: LocalDate): DayTypeEntity? =
    getEffectiveDayTypesInRange(getUsageMode()?.mode == SchedulerUsageMode.NITTC.name, date, date).singleOrNull()
