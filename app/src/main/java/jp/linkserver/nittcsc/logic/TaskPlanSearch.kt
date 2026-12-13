package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.PlanEntity
import jp.linkserver.nittcsc.data.TaskEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicReferenceArray

private val searchDateFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd")
private val searchSeparators = Regex("""[\s　,，、・/／\-ー_:.：]+""")
private val querySeparators = Regex("""[\s　]+""")

fun tokenizeSearchQuery(query: String): List<String> {
    return query
        .trim()
        .split(querySeparators)
        .map(::normalizeSearchText)
        .filter { it.isNotBlank() }
}

fun normalizeSearchText(value: String): String {
    return Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase()
        .replace(searchSeparators, "")
}

fun japaneseDayOfWeekSearchText(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
    DayOfWeek.MONDAY -> "月曜日 月曜 月"
    DayOfWeek.TUESDAY -> "火曜日 火曜 火"
    DayOfWeek.WEDNESDAY -> "水曜日 水曜 水"
    DayOfWeek.THURSDAY -> "木曜日 木曜 木"
    DayOfWeek.FRIDAY -> "金曜日 金曜 金"
    DayOfWeek.SATURDAY -> "土曜日 土曜 土"
    DayOfWeek.SUNDAY -> "日曜日 日曜 日"
}

/** 画面で検索中の一覧だけを保持する。入力開始前の準備中でも現在の条件で検索できる。 */
internal class TaskPlanSearchIndex<T>(private val items: List<T>, private val text: (T) -> String) {
    private val normalized = AtomicReferenceArray<String>(items.size)

    private fun textAt(index: Int): String =
        normalized[index] ?: text(items[index]).also { normalized.set(index, it) }

    suspend fun prepare() {
        val context = currentCoroutineContext()
        for (index in items.indices) {
            context.ensureActive()
            textAt(index)
        }
    }

    fun search(tokens: List<String>): List<T> =
        if (tokens.isEmpty()) items else items.filterIndexed { index, _ -> tokens.all(textAt(index)::contains) }
}

fun TaskEntity.matchesTaskPlanSearch(tokens: List<String>): Boolean = tokens.all(searchText()::contains)
fun PlanEntity.matchesTaskPlanSearch(tokens: List<String>): Boolean = tokens.all(searchText()::contains)

internal fun TaskEntity.searchText(): String {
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

internal fun PlanEntity.searchText(): String {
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
): String {
    val timeText = "%02d:%02d %d時%d分".format(hour, minute, hour, minute)
    return normalizeSearchText(
        listOf(
            type,
            title,
            subject,
            teacher.orEmpty(),
            description.orEmpty(),
            dueDate.toString(),
            dueDate.format(searchDateFormatter),
            japaneseDayOfWeekSearchText(dueDate.dayOfWeek),
            timeText
        ).joinToString(" ")
    )
}
