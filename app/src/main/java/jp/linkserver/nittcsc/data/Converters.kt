package jp.linkserver.nittcsc.data

import androidx.room.TypeConverter
import jp.linkserver.nittcsc.logic.PeriodLabelStyle
import jp.linkserver.nittcsc.logic.TimetableTerm
import java.time.LocalDate

class Converters {
    @TypeConverter
    fun fromAttachments(value: List<TaskAttachment>): String =
        if (value.isEmpty()) "[]" else value.toAttachmentJson().toString()

    @TypeConverter
    fun toAttachments(value: String): List<TaskAttachment> =
        if (value == "[]") emptyList() else org.json.JSONArray(value).readAttachments()

    @TypeConverter
    fun fromLocalDate(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun toLocalDate(value: String?): LocalDate? {
        if (value == null) return null
        // Roomで頻出する yyyy-MM-dd は中間の日時解析オブジェクトを作らない。
        if (value.length == 10 && value[4] == '-' && value[7] == '-') {
            for (index in value.indices) {
                if (index != 4 && index != 7 && value[index] !in '0'..'9') return LocalDate.parse(value)
            }
            fun pair(index: Int) = (value[index] - '0') * 10 + (value[index + 1] - '0')
            try {
                return LocalDate.of(pair(0) * 100 + pair(2), pair(5), pair(8))
            } catch (_: java.time.DateTimeException) {
                // 不正な日付も従来と同じパーサーで扱う。
            }
        }
        return LocalDate.parse(value)
    }

    @TypeConverter
    fun fromDayType(value: DayType): String = value.name

    @TypeConverter
    fun toDayType(value: String): DayType = DayType.valueOf(value)

    @TypeConverter
    fun fromNullableDayType(value: DayType?): String? = value?.name

    @TypeConverter
    fun toNullableDayType(value: String?): DayType? = value?.let(DayType::valueOf)

    @TypeConverter
    fun fromLessonMode(value: LessonMode): String = value.name

    @TypeConverter
    fun toLessonMode(value: String): LessonMode = LessonMode.valueOf(value)

    @TypeConverter
    fun fromTimetableTerm(value: TimetableTerm): String = value.name

    @TypeConverter
    fun toTimetableTerm(value: String): TimetableTerm =
        runCatching { TimetableTerm.valueOf(value) }.getOrDefault(TimetableTerm.FIRST)

    @TypeConverter
    fun fromLessonStartNotificationChipMode(value: LessonStartNotificationChipMode): String = value.name

    @TypeConverter
    fun toLessonStartNotificationChipMode(value: String): LessonStartNotificationChipMode =
        runCatching { LessonStartNotificationChipMode.valueOf(value) }
            .getOrDefault(LessonStartNotificationChipMode.MINUTE_TEXT)

    @TypeConverter
    fun fromPeriodLabelStyle(value: PeriodLabelStyle): String = value.name

    @TypeConverter
    fun toPeriodLabelStyle(value: String): PeriodLabelStyle =
        runCatching { PeriodLabelStyle.valueOf(value) }
            .getOrDefault(PeriodLabelStyle.PAIR_KOSHI)
}
