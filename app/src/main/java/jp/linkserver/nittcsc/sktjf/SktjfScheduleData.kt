package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.SchedulerDao
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.SktjfExtraLessonEntity
import jp.linkserver.nittcsc.data.SktjfSelectionGroupEntity
import jp.linkserver.nittcsc.data.SktjfSourceStateEntity

/** 同じ読み込みで得たJSONだけを共有する。更新時は新しい入力ごとに作り直す。 */
internal class SktjfScheduleData(
    val states: List<SktjfSourceStateEntity>,
    val extras: List<SktjfExtraLessonEntity>,
    val profiles: List<NittcProfileEntity> = emptyList(),
    val groups: List<SktjfSelectionGroupEntity> = emptyList()
) {
    val installed by lazy { installedSktjfSources(states) }
    private val baselines by lazy {
        val json = states.asSequence().map { it.baselineJson } + extras.asSequence().map { it.contentJson }
        json.associateWith { text -> lazy { SktjfBaselineCodec.decode(text) } }
    }

    fun decode(json: String): SktjfStoredBaseline = baselines.getValue(json).value

    companion object {
        suspend fun load(dao: SchedulerDao, mode: SchedulerUsageMode?): SktjfScheduleData {
            if (mode != SchedulerUsageMode.NITTC) return SktjfScheduleData(emptyList(), emptyList())
            return SktjfScheduleData(dao.getSktjfSourceStates(), dao.getSktjfExtraLessons(),
                dao.getNittcProfilesOnce(), dao.getSktjfSelectionGroups())
        }
    }
}
