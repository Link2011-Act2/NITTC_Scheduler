package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.SchedulerDao
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.SchoolVacationEntity
import jp.linkserver.nittcsc.data.SktjfExtraLessonEntity
import jp.linkserver.nittcsc.data.SktjfSelectionGroupEntity
import jp.linkserver.nittcsc.data.SktjfSourceStateEntity

/** 同じ読み込みで得たJSONだけを共有する。更新時は新しい入力ごとに作り直す。 */
internal class SktjfScheduleData(
    val states: List<SktjfSourceStateEntity>,
    val extras: List<SktjfExtraLessonEntity>,
    val profiles: List<NittcProfileEntity> = emptyList(),
    val groups: List<SktjfSelectionGroupEntity> = emptyList(),
    val vacations: List<SchoolVacationEntity> = emptyList()
) {
    val installed by lazy { installedSktjfSources(states) }
    private val baselines by lazy {
        val json = states.asSequence().map { it.baselineJson } + extras.asSequence().map { it.contentJson }
        json.associateWith { text -> lazy { SktjfBaselineCodec.decode(text).forCounting() } }
    }

    fun decode(json: String): SktjfStoredBaseline = baselines.getValue(json).value

    // 回次は配信時点の確定範囲で数える。個人の休み・編集・削除では後続の回次をずらさない。
    // 保存した原本は変更しないため、休業短縮時には元の授業日が再び計算に使われる。
    private fun SktjfStoredBaseline.forCounting(): SktjfStoredBaseline {
        if (localFile || vacations.isEmpty() || series.none { it.countingPolicy != null }) return this
        val days = calendar.days.mapValues { (date, day) ->
            if (day.dayType != null && day.dayType != SktjfDayType.HOLIDAY &&
                day.overrideDayOfWeek == null && day.overrideDayType == null &&
                vacations.any { date in it.base.start..it.base.confirmedThrough })
                day.copy(dayType = SktjfDayType.HOLIDAY)
            else day
        }
        return copy(calendar = calendar.copy(days = days))
    }

    companion object {
        suspend fun load(dao: SchedulerDao, mode: SchedulerUsageMode?): SktjfScheduleData {
            if (mode != SchedulerUsageMode.NITTC) return SktjfScheduleData(emptyList(), emptyList())
            return SktjfScheduleData(dao.getSktjfSourceStates(), dao.getSktjfExtraLessons(),
                dao.getNittcProfilesOnce(), dao.getSktjfSelectionGroups(), dao.getSchoolVacations())
        }
    }
}
