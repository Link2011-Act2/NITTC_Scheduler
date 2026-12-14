package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.logic.MergeSlot
import jp.linkserver.nittcsc.sktjf.SktjfConflictChoice
import jp.linkserver.nittcsc.sktjf.SktjfLessonReviewStatus as Status

@Composable
internal fun MergeGrid(
    slots: List<MergeSlot>, periods: Int, active: MergeSlot?,
    choices: Map<String, SktjfConflictChoice>, enabled: Boolean, onSelect: (MergeSlot) -> Unit
) {
    val weekdays = stringArrayResource(R.array.sktjf_weekdays)
    val bySlot = remember(slots) { slots.associateBy { it.day to it.period } }
    val days = 1..maxOf(5, slots.maxOf { it.day })
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    val statuses = slots.map { it.marker(choices) }.toSet()
    val neutral = if (colors.surfaceContainerLow == colors.surface) colors.surfaceContainer else colors.surfaceContainerLow
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Spacer(Modifier.width(30.dp))
            for (day in days) {
                Text(weekdays[day - 1], Modifier.weight(1f).background(colors.surfaceContainer, shape)
                    .padding(vertical = 5.dp), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }
        for (period in 1..maxOf(periods, slots.maxOf { it.period })) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(30.dp).fillMaxHeight().background(colors.surfaceContainer, shape),
                    contentAlignment = Alignment.Center) {
                    Text(period.toString(), style = MaterialTheme.typography.labelLarge)
                }
                for (day in days) {
                    val slot = bySlot[day to period]
                    val cell = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    if (slot == null) {
                        Spacer(cell.background(neutral, shape))
                    } else {
                        val selected = slot == active
                        val status = slot.marker(choices)
                        val summary = if (slot.adopts(choices)) slot.incomingSummary else slot.currentSummary
                        val name = summary.ifBlank { stringResource(R.string.label_no_class_short) }
                        val label = stringResource(R.string.sktjf_merge_slot, weekdays[day - 1], period)
                        val state = stringResource(status.label())
                        val background = when {
                            selected -> colors.primaryContainer
                            status != Status.UNCHANGED -> colors.secondaryContainer.copy(alpha = 0.48f)
                            else -> neutral
                        }
                        Box(cell.clip(shape).background(background)
                            .then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                            .clickable(enabled = enabled, role = Role.Button) { onSelect(slot) }
                            .semantics {
                                this.selected = selected
                                contentDescription = label
                                stateDescription = state
                            }.testTag("sktjf-merge-$day-$period"), contentAlignment = Alignment.Center) {
                            if (status != Status.UNCHANGED) {
                                Marker(status, Modifier.align(Alignment.TopCenter).padding(top = 4.dp))
                            }
                            Text(name, Modifier.padding(horizontal = 2.dp, vertical = 10.dp),
                                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    FlowRow(Modifier.padding(top = 10.dp, start = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        for (status in listOf(Status.AUTOMATIC, Status.CONFLICT, Status.PROTECTED)) {
            if (status in statuses) Row(verticalAlignment = Alignment.CenterVertically) {
                Marker(status)
                Text(stringResource(status.label()), Modifier.padding(start = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

private fun Status.label() = when (this) {
    Status.AUTOMATIC -> R.string.sktjf_merge_automatic
    Status.CONFLICT -> R.string.sktjf_merge_conflict
    Status.PROTECTED -> R.string.sktjf_merge_protected
    Status.UNCHANGED -> R.string.sktjf_merge_unchanged
}

@Composable
private fun Marker(status: Status, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    when (status) {
        Status.AUTOMATIC -> Spacer(modifier.size(6.dp).background(colors.primary, CircleShape))
        Status.CONFLICT -> Spacer(modifier.size(7.dp).background(colors.tertiary, RoundedCornerShape(1.dp)))
        Status.PROTECTED -> Spacer(modifier.size(7.dp).border(1.5.dp, colors.secondary, CircleShape))
        Status.UNCHANGED -> Unit
    }
}
