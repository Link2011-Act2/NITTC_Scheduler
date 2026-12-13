package jp.linkserver.nittcsc.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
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

internal fun List<DayTypeEntity>.withSchoolVacations(
    vacations: List<SchoolVacationEntity>,
    start: LocalDate = LocalDate.MIN,
    end: LocalDate = LocalDate.MAX
): List<DayTypeEntity> {
    val periods = vacations.mapNotNull { it.local }
    if (periods.isEmpty()) return this
    val days = associateByTo(mutableMapOf()) { it.date }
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
    return if (nittc) days.withSchoolVacations(getSchoolVacations()) else days
}

internal suspend fun SchedulerDao.getEffectiveDayTypesInRange(
    nittc: Boolean, start: LocalDate, end: LocalDate
): List<DayTypeEntity> {
    val days = getDayTypesInRange(start, end)
    return if (nittc) days.withSchoolVacations(getSchoolVacationsInRange(start, end), start, end) else days
}

internal suspend fun SchedulerDao.getEffectiveDayType(date: LocalDate): DayTypeEntity? {
    val day = getDayType(date)
    return if (getUsageMode()?.mode == SchedulerUsageMode.NITTC.name && getSchoolVacationsOn(date).isNotEmpty())
        vacationDay(date, day) else day
}
