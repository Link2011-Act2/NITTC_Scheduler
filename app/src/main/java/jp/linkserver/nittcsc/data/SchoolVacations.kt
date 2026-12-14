package jp.linkserver.nittcsc.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import jp.linkserver.nittcsc.logic.defaultDayType
import jp.linkserver.nittcsc.logic.rebuildDayType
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

// A/B表と旧配信・バックアップの表記を共通に扱う。個人が変更した名称はそのまま使う。
internal fun schoolVacationType(name: String?): String? = when (name) {
    "春季休業", "春期休業", "春休み" -> "spring"
    "学年末休業" -> "year_end"
    "夏季休業", "夏期休業", "夏休み" -> "summer"
    "冬季休業", "冬期休業", "冬休み" -> "winter"
    else -> null
}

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
        val type = schoolVacationType(day.schoolEventName)
        if (type != null && day.dayType == DayType.HOLIDAY && day.holidaySpecialLabel == null &&
            day.overrideLessonDayOfWeek == null && day.overrideLessonDayType == null) {
            val year = academicYearForDate(date)
            val event = when {
                type == "spring" && date.monthValue == 4 ->
                    byId["$year-spring"] ?: byId["${year - 1}-year_end"]
                type == "year_end" && date.monthValue == 4 ->
                    byId["${year - 1}-year_end"] ?: byId["$year-spring"]
                type == "spring" && date.monthValue <= 3 -> byId["$year-year_end"]
                else -> byId["$year-$type"]
            }
            if (event != null && event.local?.let { date in it.start..it.confirmedThrough } != true) {
                days[date] = DayTypeEntity(date, defaultDayType(date))
            }
        }
    }
    fun overlay(from: LocalDate, to: LocalDate) {
        var date = maxOf(start, from)
        val through = minOf(end, to)
        // 旧バックアップの極端に長い期間を全件読み込み時に日数分展開しない。
        if (through.toEpochDay() - date.toEpochDay() > 3660) {
            for (day in days.keys) if (day in date..through) days[day] = rebuildDayType(day, days[day], autoHoliday = true)
            return
        }
        while (date <= through) {
            days[date] = rebuildDayType(date, days[date], autoHoliday = true)
            if (date == through) break
            date = date.plusDays(1)
        }
    }
    for (event in vacations) event.local?.let { overlay(it.start, it.confirmedThrough) }
    for (period in manual) overlay(period.startDate, period.endDate)
    return days.values.sortedBy { it.date }
}

internal suspend fun SchedulerDao.getEffectiveDayTypes(): List<DayTypeEntity> =
    getEffectiveDayTypes(if (getUsageMode()?.mode == SchedulerUsageMode.NITTC.name) getSchoolVacations() else emptyList())

internal suspend fun SchedulerDao.getEffectiveDayTypes(vacations: List<SchoolVacationEntity>): List<DayTypeEntity> =
    getDayTypesOnce().withSchoolVacations(vacations, manual = getLongBreaksOnce())

internal suspend fun SchedulerDao.getEffectiveDayTypesInRange(
    nittc: Boolean, start: LocalDate, end: LocalDate
): List<DayTypeEntity> = getEffectiveDayTypesInRange(if (nittc) getSchoolVacations() else emptyList(), start, end)

internal suspend fun SchedulerDao.getEffectiveDayTypesInRange(
    vacations: List<SchoolVacationEntity>, start: LocalDate, end: LocalDate
): List<DayTypeEntity> = getDayTypesInRange(start, end).withSchoolVacations(vacations, start, end, getLongBreaksOnce())

internal suspend fun SchedulerDao.getEffectiveDayType(date: LocalDate): DayTypeEntity? =
    getEffectiveDayTypesInRange(getUsageMode()?.mode == SchedulerUsageMode.NITTC.name, date, date).singleOrNull()
