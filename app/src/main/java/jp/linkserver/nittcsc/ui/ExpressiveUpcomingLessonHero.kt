package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.ResolvedLesson
import jp.linkserver.nittcsc.logic.UpcomingLessonPhase
import jp.linkserver.nittcsc.logic.UpcomingLessonCandidate
import jp.linkserver.nittcsc.logic.findTodaysUpcomingLesson
import jp.linkserver.nittcsc.logic.progressAt
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.ceil

internal class OngoingLesson(
    candidate: UpcomingLessonCandidate<ResolvedLesson>,
    clock: State<LocalDateTime>
) {
    val slotIndex = candidate.slotIndex
    val progress = derivedStateOf { candidate.progressAt(clock.value) }
}

@Composable
internal fun TimetableDayPage(
    date: LocalDate,
    candidates: List<UpcomingLessonCandidate<ResolvedLesson>>,
    showUpcoming: Boolean,
    arrivalTime: LocalTime?,
    clock: State<LocalDateTime>?,
    modifier: Modifier = Modifier,
    content: @Composable (OngoingLesson?) -> Unit
) {
    // ページが読むのは授業とその区分だけ。分ごとの変化は表示中のカード内で読む。
    val selection = if (showUpcoming && clock != null && candidates.isNotEmpty()) {
        remember(date, candidates, arrivalTime, clock) {
            derivedStateOf(structuralEqualityPolicy()) {
                findTodaysUpcomingLesson(candidates, clock.value, date, arrivalTime)
            }
        }.value
    } else null
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (selection?.phase == UpcomingLessonPhase.UPCOMING && clock != null) {
            ExpressiveUpcomingLessonHero(selection.candidate, clock)
        }
        val ongoing = if (selection?.phase == UpcomingLessonPhase.ONGOING && clock != null) {
            remember(selection, clock) { OngoingLesson(selection.candidate, clock) }
        } else null
        content(ongoing)
    }
}

/** 今日のPagerページと一緒に移動する。固定高さを設けず、文字拡大時は縦に伸びる。 */
@Composable
internal fun ExpressiveUpcomingLessonHero(
    candidate: UpcomingLessonCandidate<ResolvedLesson>,
    clock: State<LocalDateTime>
) {
    val colors = MaterialTheme.colorScheme
    val minutes = ceil(Duration.between(clock.value, candidate.startsAt)
        .seconds / 60.0).toLong().coerceAtLeast(1)
    val duration = if (minutes >= 60) stringResource(R.string.m3e_duration_hours_minutes, minutes / 60, minutes % 60)
        else stringResource(R.string.m3e_duration_minutes, minutes)
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("upcoming-lesson-card"),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 8.dp, bottomEnd = 24.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.m3e_lesson_next),
                    style = MaterialTheme.typography.labelMedium)
                Text(stringResource(R.string.m3e_lesson_starts_in, duration),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
            Text(candidate.content.subject, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
