package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import jp.linkserver.nittcsc.data.ResolvedLesson

internal data class WeekCellStyles(
    val subject: TextStyle,
    val memo: TextStyle,
    val teacher: TextStyle,
    val room: TextStyle
)

// バッジのない週セルは上下の文字位置が固定。週をまたいで同じ科目・教員・教室の計測結果を使う。
@Composable
internal fun WeekLessonText(
    lesson: ResolvedLesson,
    memo: String?,
    styles: WeekCellStyles,
    measurer: TextMeasurer
) {
    val teacher = lesson.teacher.takeIf { it.isNotBlank() }
    val room = lesson.location?.takeIf { it.isNotBlank() }
    Spacer(
        Modifier.fillMaxSize()
            .semantics {
                this[SemanticsProperties.Text] = listOfNotNull(lesson.subject, memo, teacher, room)
                    .map { AnnotatedString(it) }
            }
            .drawWithCache {
                val width = size.width.toInt()
                val height = size.height.toInt()
                fun measure(text: String, style: TextStyle, lines: Int, available: Int) =
                    measurer.measure(
                        text, style, overflow = TextOverflow.Ellipsis, maxLines = lines,
                        constraints = Constraints(maxWidth = width, maxHeight = available.coerceAtLeast(0)),
                        layoutDirection = layoutDirection
                    )
                val title = measure(lesson.subject, styles.subject, 3, height)
                var remaining = height
                val details = buildList {
                    fun line(text: String?, style: TextStyle, lines: Int) {
                        if (text == null) return
                        val layout = measure(text, style, lines, remaining)
                        add(layout)
                        remaining -= layout.size.height
                    }
                    line(memo, styles.memo, 2)
                    line(teacher, styles.teacher, 1)
                    line(room, styles.room, 1)
                }
                fun start(layout: TextLayoutResult) =
                    if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - layout.size.width
                onDrawBehind {
                    drawText(title, topLeft = Offset(start(title), 0f))
                    var y = remaining.toFloat()
                    for (detail in details) {
                        drawText(detail, topLeft = Offset(start(detail), y))
                        y += detail.size.height
                    }
                }
            }
    )
}
