package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jp.linkserver.nittcsc.R

private val LessonStripWidth = 12.dp
private val LessonFadeWidth = 6.dp

@Composable
internal fun DayLessonCardContent(
    ongoing: OngoingLesson?,
    containerColor: Color,
    minimumHeight: Dp,
    showExamEntry: Boolean,
    badges: @Composable () -> Unit,
    teacher: @Composable () -> Unit,
    body: @Composable (Modifier) -> Unit
) {
    if (ongoing == null) {
        Box(Modifier.fillMaxSize().padding(10.dp)) {
            if (showExamEntry) ExamTimetableEntryIcon(Modifier.align(Alignment.TopEnd).size(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    badges()
                }
                teacher()
            }
            body(Modifier.align(Alignment.BottomStart))
        }
        return
    }

    // Cardのクリップ内で背景を描き、文字の拡大や折り返しには高さで対応する。
    val startPadding = LessonStripWidth + 6.dp
    val endPadding = 10.dp
    BoxWithConstraints(
        Modifier.fillMaxWidth().heightIn(min = minimumHeight).testTag("ongoing-lesson-card"),
        propagateMinConstraints = true
    ) {
        LessonProgressStrip(ongoing, containerColor,
            Modifier.matchParentSize().wrapContentWidth(Alignment.Start).width(LessonStripWidth + LessonFadeWidth))
        val contentWidth = (maxWidth - startPadding - endPadding).coerceAtLeast(0.dp)
        val compact = contentWidth < 200.dp * LocalDensity.current.fontScale
        val teacherWidth = contentWidth * 0.38f
        Column(
            Modifier.fillMaxWidth().padding(start = startPadding, top = 10.dp, end = endPadding, bottom = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(Modifier.fillMaxWidth()) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) { badges() }
                if (!compact) Box(Modifier.widthIn(max = teacherWidth)) { teacher() }
            }
            Spacer(Modifier.height(4.dp))
            body(Modifier)
            if (compact) Box(Modifier.align(Alignment.End)) { teacher() }
        }
    }
}

@Composable
private fun LessonProgressStrip(ongoing: OngoingLesson, containerColor: Color, modifier: Modifier) {
    val progress = ongoing.progress.value ?: return
    val label = stringResource(R.string.m3e_lesson_remaining_minutes, progress.remainingMinutes)
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelSmall.copy(
        fontWeight = FontWeight.Normal, fontSize = 10.sp, lineHeight = 12.sp
    )
    val measurer = rememberTextMeasurer()
    Spacer(modifier.semantics { text = AnnotatedString(label) }.drawWithCache {
        val solidWidth = LessonStripWidth.toPx()
        val brush = Brush.horizontalGradient(listOf(colors.primary, containerColor),
            startX = solidWidth, endX = size.width)
        val layout = measurer.measure(label, style, maxLines = 1, softWrap = false)
        val inset = 10.dp.toPx()
        // 回転後の字面を中央揃えの位置から右へ2px寄せる。
        val centerX = solidWidth / 2f + 0.67.dp.toPx() + 2f
        val scale = minOf(1.22f * minOf(1f, solidWidth / layout.size.height), (size.height - 2 * inset) / layout.size.width)
        val boundary = size.height * (1f - progress.remainingFraction)
        fun DrawScope.drawLabel(color: Color) {
            withTransform({
                translate(centerX, size.height - inset)
                rotate(90f, Offset.Zero)
                scale(scale, scale, Offset.Zero)
            }) {
                drawText(layout, color = color, topLeft = Offset(-layout.size.width.toFloat(), -layout.size.height / 2f))
            }
        }
        onDrawBehind {
            drawRect(brush, Offset(0f, boundary), Size(size.width, size.height - boundary))
            // 文字の途中に境界が来ても、背景に応じて同じ位置で塗り分ける。
            clipRect(bottom = boundary) { drawLabel(colors.onSurface.copy(alpha = 0.64f)) }
            clipRect(top = boundary) { drawLabel(colors.onPrimary.copy(alpha = 0.74f)) }
        }
    })
}

@Composable
internal fun LessonSubjectAndDetails(stacked: Boolean, content: @Composable () -> Unit) {
    if (stacked) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom) { content() }
    }
}
