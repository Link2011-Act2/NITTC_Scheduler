package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.data.isValid
import jp.linkserver.nittcsc.data.SchoolVacationEntity
import jp.linkserver.nittcsc.data.SchoolVacationPeriod
import org.json.JSONArray
import org.json.JSONObject

private fun SktjfVacation.toPeriod() = SchoolVacationPeriod(name, start, end, confirmedThrough, estimatedEndMonth)

/** 再取得した版のうち、今回の配信で期間を確認できた保存済みの休業だけを照合する。 */
internal fun reconfirmedSchoolVacations(
    revision: String, periods: List<SktjfVacation>, existing: List<SchoolVacationEntity>
): List<SchoolVacationEntity> {
    val byId = periods.associateBy { it.id }
    return existing.filter { event ->
        if (event.revision != revision) return@filter false
        val period = byId[event.id]
        if (period?.toPeriod() == event.base) return@filter true
        // 旧配信で翌年度の spring が前年度の year_end に統合済みの場合。
        if (!event.id.endsWith("-year_end")) return@filter false
        val spring = byId["${event.id.take(4).toInt() + 1}-spring"] ?: return@filter false
        val start = period?.start ?: event.base.start
        start < spring.start && spring.toPeriod().copy(name = "春休み", start = start) == event.base
    }
}

/** 同じ版の再取得では端末の編集と削除（local == null）も保持する。 */
internal fun updatedSchoolVacations(
    revision: String, periods: List<SktjfVacation>, existing: List<SchoolVacationEntity>
): List<SchoolVacationEntity> {
    val release = requireNotNull(parseSktjfRevision(revision))
    require(periods.isNotEmpty() && periods.distinctBy { it.id }.size == periods.size)
    val byId = existing.associateBy { it.id }
    val updates = periods.mapNotNull { period ->
        val year = period.id.take(4).toInt()
        require(year == release.year || (period.type == "year_end" && year == release.year - 1))
        val previous = byId[period.id]
        if (previous != null && compareVacationRevisions(revision, previous.revision) <= 0) return@mapNotNull null
        val dates = period.toPeriod()
        require(dates.isValid())
        val sources = JSONArray(period.sources.map { source ->
            JSONObject().put("name", source.name).put("url", source.url ?: JSONObject.NULL)
                .put("sha256", source.sha256).put("page", source.page)
        }).toString()
        require(sources.length <= 48_000)
        SchoolVacationEntity(period.id, revision, sources, dates, dates)
    }.associateByTo(mutableMapOf()) { it.id }

    // 旧配信の春季休業も、同じ休みの学年末IDに集約する。端末で編集した期間は使わない。
    val springId = "${release.year}-spring"
    val previousId = "${release.year - 1}-year_end"
    val spring = updates[springId]
    val previous = updates[previousId] ?: byId[previousId]
    if (spring != null && previous != null && spring.base.start <= previous.base.confirmedThrough.plusDays(1)) {
        updates.remove(springId)
        if (previousId in updates || compareVacationRevisions(revision, previous.revision) > 0) {
            val dates = spring.base.copy(name = "春休み", start = previous.base.start)
            require(dates.isValid())
            val sources = listOf(previous, spring).flatMap { event ->
                val array = JSONArray(event.sources)
                List(array.length()) { array.getJSONObject(it) }
            }.distinctBy { listOf(it.optString("name"), it.optString("url"), it.optString("sha256"), it.optString("page")) }
            val encoded = JSONArray(sources).toString()
            require(sources.size <= 32 && encoded.length <= 96_000)
            updates[previousId] = SchoolVacationEntity(previousId, revision, encoded, dates, dates)
        }
    }
    return updates.values.toList()
}

/** 新版で前年度の一件に置き換わった旧IDだけを、更新と同じトランザクションで取り除く。 */
internal fun supersededSpringIds(
    updates: List<SchoolVacationEntity>, existing: List<SchoolVacationEntity>
): List<String> = updates.mapNotNull { update ->
    if (!update.id.endsWith("-year_end")) return@mapNotNull null
    val year = update.id.take(4).toInt() + 1
    if (parseSktjfRevision(update.revision)?.year != year) return@mapNotNull null
    val spring = existing.find { it.id == "$year-spring" } ?: return@mapNotNull null
    spring.id.takeIf {
        updates.none { it.id == spring.id } && compareVacationRevisions(update.revision, spring.revision) > 0 &&
            spring.base.start <= update.base.confirmedThrough.plusDays(1)
    }
}

private fun compareVacationRevisions(left: String, right: String): Int {
    val a = requireNotNull(parseSktjfRevision(left))
    val b = requireNotNull(parseSktjfRevision(right))
    return compareValuesBy(a, b, { it.year }, { !it.beta }, { it.term == "F" }, { it.number })
}
