package jp.linkserver.nittcsc.logic

import java.time.LocalDate

/** Each input is a confirmed classification of one period within a single teaching series. */
internal enum class TeachingOpportunityStatus { INCLUDED, EXCLUDED, UNKNOWN }
internal data class TeachingOpportunity(val date: LocalDate, val status: TeachingOpportunityStatus)

/**
 * Count teaching opportunities, not UI renders or adjacent periods. Inputs must already
 * incorporate the school's calendar and any confirmed cancellation or substitution policy.
 * A day is counted once even if a lesson spans multiple periods. An unknown day makes
 * the later ordinal unknown; this function does not guess how school weeks are defined.
 */
internal fun teachingOpportunityOrdinals(events: List<TeachingOpportunity>): Map<LocalDate, Int?> {
    val counter = TeachingOpportunityCounter()
    for ((date, rows) in events.groupBy { it.date }.toSortedMap()) {
        // Conflicting classifications for adjacent periods cannot establish an ordinal.
        val first = rows.first().status
        counter.add(date, if (rows.all { it.status == first }) first else TeachingOpportunityStatus.UNKNOWN)
    }
    return counter.ordinals
}

/** 同一系列について、時限を集約した日付を昇順で1回ずつ渡す。 */
internal class TeachingOpportunityCounter {
    private val result = linkedMapOf<LocalDate, Int?>()
    private var count: Int? = 0
    val ordinals: Map<LocalDate, Int?> get() = result

    fun add(date: LocalDate, status: TeachingOpportunityStatus) {
        count = when (status) {
            TeachingOpportunityStatus.EXCLUDED -> return
            TeachingOpportunityStatus.INCLUDED -> count?.plus(1)
            TeachingOpportunityStatus.UNKNOWN -> null
        }
        result[date] = count
    }
}
