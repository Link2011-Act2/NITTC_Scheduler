package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.SktjfSourceStateBackup
import jp.linkserver.nittcsc.data.SktjfSourceStateEntity

private data class OriginSlot(val year: Int, val term: String, val day: Int, val period: Int, val cycle: SktjfCycle)

/** Only linked, current-class source records can affect notification behavior. */
internal class SktjfNotificationOrigins private constructor(private val origins: Map<OriginSlot, SktjfLessonOrigin>) {
    fun find(year: Int, term: String, day: Int, period: Int, cycle: SktjfCycle): SktjfLessonOrigin? =
        origins[OriginSlot(year, term, day, period, cycle)]

    companion object {
        fun create(mode: SchedulerUsageMode?, profiles: List<NittcProfileEntity>, states: List<SktjfSourceStateEntity>) =
            create(mode, SktjfScheduleData(states, emptyList(), profiles))

        fun create(mode: SchedulerUsageMode?, data: SktjfScheduleData): SktjfNotificationOrigins {
            val profiles = data.profiles
            val states = data.states
            if (mode != SchedulerUsageMode.NITTC) return SktjfNotificationOrigins(emptyMap())
            val classes = profiles.associate { it.academicYear to it.classId }
            val installed = data.installed
            val result = mutableMapOf<OriginSlot, SktjfLessonOrigin>()
            for (state in states) {
                val profileClass = classes[state.academicYear] ?: continue
                val activeClass = installed[state.academicYear to state.term]?.classId ?: profileClass
                if (state.requiresRelinking || activeClass != state.classId) continue
                // Unusable provenance must never suppress a user's manual notification.
                runCatching {
                    val validated = SktjfSourceStateBackup.validated(state, data)
                    val baseline = validated.baseline.lessons.lessons
                    validated.links.map { link ->
                        val source = baseline.getValue(link.sourceLessonId)
                        OriginSlot(state.academicYear, state.term, link.day, link.period, link.cycle) to
                            SktjfLessonOrigin(source.kind, source.subject)
                    }
                }.getOrNull()?.forEach { (slot, origin) -> result[slot] = origin }
            }
            return SktjfNotificationOrigins(result)
        }
    }
}
