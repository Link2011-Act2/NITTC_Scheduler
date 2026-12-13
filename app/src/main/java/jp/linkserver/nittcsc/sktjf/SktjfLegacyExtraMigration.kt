package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.data.SktjfExtraLessonBackup
import jp.linkserver.nittcsc.data.SktjfExtraLessonEntity
import jp.linkserver.nittcsc.data.SktjfSourceStateBackup
import jp.linkserver.nittcsc.data.SktjfSourceStateEntity

/** Prepare removal only when every old extra is an unedited, unreferenced distribution record. */
internal fun prepareLegacyExtraMigration(
    state: SktjfSourceStateEntity?, extras: List<SktjfExtraLessonEntity>, referencedIds: Set<String>
): SktjfSourceStateEntity? = runCatching {
    require(state != null && extras.isNotEmpty())
    val baseline = SktjfSourceStateBackup.validated(state).baseline
    val data = SktjfScheduleData(emptyList(), extras)
    SktjfExtraLessonBackup.validateList(extras, data)
    val removedSources = extras.map { extra ->
        require(extra.academicYear == state.academicYear && extra.term == state.term && extra.classId == state.classId)
        require(extra.id !in referencedIds)
        val source = requireNotNull(extra.sourceLessonId)
        val content = data.decode(extra.contentJson).lessons.lessons.getValue(extra.id)
        require(baseline.lessons.lessons[source] == content)
        source
    }.toSet()
    val links = SktjfSourceLinks.decode(state.linksJson)
    require(links.none { it.sourceLessonId in removedSources })
    val updated = baseline.copy(lessons = baseline.lessons.copy(lessons = baseline.lessons.lessons - removedSources))
    state.copy(baselineJson = SktjfBaselineCodec.encode(updated))
}.getOrNull()
