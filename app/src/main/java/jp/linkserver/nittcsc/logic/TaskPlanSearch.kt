package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.PlanEntity
import jp.linkserver.nittcsc.data.TaskEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReferenceArray

/** 画面で検索中の一覧だけを保持する。入力開始前の準備中でも現在の条件で検索できる。 */
internal class TaskPlanSearchIndex<T>(private val items: List<T>, private val text: (T) -> SearchText) {
    private val normalized = AtomicReferenceArray<SearchText>(items.size)

    private fun textAt(index: Int): SearchText =
        normalized[index] ?: text(items[index]).also { normalized.set(index, it) }

    suspend fun prepare() {
        val context = currentCoroutineContext()
        for (index in items.indices) {
            context.ensureActive()
            textAt(index)
        }
    }

    fun search(tokens: List<SearchTerm>): List<T> =
        if (tokens.isEmpty()) items else items.filterIndexed { index, _ -> textAt(index).matches(tokens) }
}

internal fun TaskEntity.matchesTaskPlanSearch(tokens: List<SearchTerm>): Boolean = searchText().matches(tokens)
internal fun PlanEntity.matchesTaskPlanSearch(tokens: List<SearchTerm>): Boolean = searchText().matches(tokens)

internal fun TaskEntity.searchText(): SearchText {
    return taskPlanSearchText(
        type = "課題",
        title = title,
        subject = subject,
        teacher = teacher,
        description = description,
        dueDate = dueDate,
        hour = dueHour,
        minute = dueMinute
    )
}

internal fun PlanEntity.searchText(): SearchText {
    return taskPlanSearchText(
        type = "予定",
        title = title,
        subject = subject,
        teacher = teacher,
        description = description,
        dueDate = dueDate,
        hour = dueHour,
        minute = dueMinute
    )
}

private fun taskPlanSearchText(
    type: String,
    title: String,
    subject: String,
    teacher: String?,
    description: String?,
    dueDate: LocalDate,
    hour: Int,
    minute: Int
): SearchText = SearchText(
    subject, type, title, teacher.orEmpty(), description.orEmpty(),
    dueDate.toString(), *daySearchFields(dueDate.dayOfWeek),
    "%02d:%02d".format(hour, minute), "${hour}時${minute}分"
)
