package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.ChangedLessonEntity
import jp.linkserver.nittcsc.data.ResolvedLesson
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.LocalDate

internal data class LessonSearchResult(
    val date: LocalDate,
    val slot: ClassSlot,
    val lesson: ResolvedLesson,
    val isChanged: Boolean
) {
    private val text = SearchText(
        lesson.subject, lesson.teacher, lesson.location.orEmpty(), slot.label, date.toString(),
        *daySearchFields(date.dayOfWeek)
    )

    fun matches(tokens: List<SearchTerm>): Boolean = tokens.isNotEmpty() && text.matches(tokens)
}

/** 検索画面で表示中の時間割を対象に、従来と同じ日付・時限順で候補を作る。 */
internal suspend fun collectSearchableLessons(
    start: LocalDate,
    end: LocalDate,
    slots: List<ClassSlot>,
    isCancelled: (LocalDate, Int) -> Boolean,
    resolve: (LocalDate, Int) -> ResolvedLesson?,
    change: (LocalDate, Int) -> ChangedLessonEntity?
): List<LessonSearchResult> {
    val context = currentCoroutineContext()
    return buildList {
        var date = start
        var scanned = 0
        while (date <= end && scanned < 730) {
            context.ensureActive()
            for (slot in slots) {
                if (isCancelled(date, slot.index)) continue
                val lesson = resolve(date, slot.index) ?: continue
                if (lesson.subject.isBlank()) continue
                add(LessonSearchResult(date, slot, lesson, change(date, slot.index) != null))
            }
            if (date == end) break
            date = date.plusDays(1)
            scanned++
        }
    }
}
