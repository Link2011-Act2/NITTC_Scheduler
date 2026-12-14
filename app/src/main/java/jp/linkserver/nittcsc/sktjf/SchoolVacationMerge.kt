package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.data.isValid
import jp.linkserver.nittcsc.data.SchoolVacationEntity
import jp.linkserver.nittcsc.data.SchoolVacationPeriod
import org.json.JSONArray
import org.json.JSONObject

/** 同じ版の再取得では端末の編集と削除（local == null）も保持する。 */
internal fun updatedSchoolVacations(
    revision: String, periods: List<SktjfVacation>, existing: List<SchoolVacationEntity>
): List<SchoolVacationEntity> {
    val release = requireNotNull(parseSktjfRevision(revision))
    require(periods.isNotEmpty() && periods.distinctBy { it.id }.size == periods.size)
    val byId = existing.associateBy { it.id }
    return periods.mapNotNull { period ->
        val year = period.id.take(4).toInt()
        require(year == release.year || (period.type == "year_end" && year == release.year - 1))
        val previous = byId[period.id]
        if (previous != null && compareVacationRevisions(revision, previous.revision) <= 0) return@mapNotNull null
        val dates = SchoolVacationPeriod(period.name, period.start, period.end, period.confirmedThrough, period.estimatedEndMonth)
        require(dates.isValid())
        val sources = JSONArray(period.sources.map { source ->
            JSONObject().put("name", source.name).put("url", source.url ?: JSONObject.NULL)
                .put("sha256", source.sha256).put("page", source.page)
        }).toString()
        require(sources.length <= 48_000)
        SchoolVacationEntity(period.id, revision, sources, dates, dates)
    }
}

private fun compareVacationRevisions(left: String, right: String): Int {
    val a = requireNotNull(parseSktjfRevision(left))
    val b = requireNotNull(parseSktjfRevision(right))
    return compareValuesBy(a, b, { it.year }, { !it.beta }, { it.term == "F" }, { it.number })
}
