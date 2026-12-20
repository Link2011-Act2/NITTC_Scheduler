package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.logic.teacherSummaryCandidates

/**
 * 担当教員を表示する。全員の名前が [maxLines] 行に収まらないときだけ、
 * 収まる人数まで表示して残りを「他N名」にまとめる。
 */
@Composable
fun TeacherSummaryText(
    teacher: String,
    maxLines: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null
) {
    val othersFormat = stringResource(R.string.teacher_summary_others)
    val candidates = remember(teacher, othersFormat) {
        teacherSummaryCandidates(teacher) { shown, hidden -> othersFormat.format(shown, hidden) }
    }
    if (candidates.size <= 1) {
        Text(
            text = candidates.firstOrNull().orEmpty(),
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
            modifier = modifier
        )
        return
    }
    val measurer = rememberTextMeasurer(cacheSize = 8)
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val label = remember(candidates, width, style, maxLines) {
            if (width == Constraints.Infinity) candidates.first()
            else candidates.firstOrNull { candidate ->
                !measurer.measure(
                    candidate,
                    style = style,
                    maxLines = maxLines,
                    overflow = TextOverflow.Clip,
                    constraints = Constraints(maxWidth = width)
                ).hasVisualOverflow
            } ?: candidates.last()
        }
        Text(
            text = label,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
