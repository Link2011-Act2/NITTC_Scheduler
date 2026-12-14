package jp.linkserver.nittcsc.ui

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.logic.MergeLesson
import jp.linkserver.nittcsc.logic.MergeSlot
import jp.linkserver.nittcsc.sktjf.SktjfConflictChoice
import jp.linkserver.nittcsc.sktjf.SktjfCycle
import jp.linkserver.nittcsc.sktjf.SktjfLessonReviewStatus

@Composable
internal fun MergeComparison(
    slot: MergeSlot, adopt: Boolean, enabled: Boolean, modifier: Modifier,
    onNext: (() -> Unit)?, onChoice: (SktjfConflictChoice) -> Unit
) {
    val day = stringArrayResource(R.array.sktjf_weekdays)[slot.day - 1]
    val cycle = (slot.current + slot.incoming).map { it.content.cycle }.distinct().singleOrNull()
    Column(modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f).padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.sktjf_merge_slot, day, slot.period),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (cycle != null) Text(LocalResources.current.cycleLabel(cycle),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onNext != null) TextButton(onClick = onNext, enabled = enabled) {
                Text(stringResource(R.string.sktjf_merge_next))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
        }
        if (slot.ids.isEmpty()) {
            Text(stringResource(if (slot.status == SktjfLessonReviewStatus.PROTECTED)
                R.string.sktjf_merge_protected else R.string.sktjf_merge_unchanged),
                Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
            LessonList(slot.current, cycle == null, Modifier.padding(4.dp))
        } else {
            for (incoming in listOf(false, true)) {
                val chosen = incoming == adopt
                val lessons = if (incoming) slot.incoming else slot.current
                val choice = if (incoming) SktjfConflictChoice.APPLY_INCOMING else SktjfConflictChoice.KEEP_LOCAL
                val colors = MaterialTheme.colorScheme
                val shape = MaterialTheme.shapes.medium
                Row(Modifier.fillMaxWidth().clip(shape)
                    .then(if (chosen) Modifier.background(colors.primaryContainer.copy(alpha = 0.65f)) else Modifier)
                    .selectable(chosen, enabled = enabled, role = Role.RadioButton) { onChoice(choice) }
                    .testTag(if (incoming) "merge-incoming" else "merge-current")
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = chosen, enabled = enabled, onClick = null)
                    Text(stringResource(if (incoming) R.string.sktjf_merge_incoming else R.string.sktjf_merge_current),
                        style = MaterialTheme.typography.labelLarge, color = if (chosen) colors.primary else colors.onSurfaceVariant)
                    if (lessons.isEmpty()) {
                        Text(stringResource(if (incoming) R.string.sktjf_merge_deleted else R.string.label_no_class_short),
                            fontWeight = FontWeight.Bold)
                    } else {
                        LessonList(lessons, cycle == null, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun LessonList(lessons: List<MergeLesson>, showCycle: Boolean, modifier: Modifier) {
    val resources = LocalResources.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lessons.forEach { lesson ->
            val value = lesson.content
            val other = lesson.counterpart
            val details = resources.lessonFields(lesson, showCycle)
            Column {
                val title = lessonSubjectWithRange(resources, value)
                val subject = value.subject.ifBlank { stringResource(R.string.sktjf_none) }
                Text(buildAnnotatedString {
                    field(title.removeSuffix(subject), value.weekRange?.range != other?.weekRange?.range)
                    field(subject, value.subject != other?.subject)
                }, style = MaterialTheme.typography.bodyLarge)
                if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun Resources.cycleLabel(cycle: SktjfCycle) = if (cycle == SktjfCycle.WEEKLY)
    getString(R.string.sktjf_weekly) else getString(R.string.sktjf_merge_cycle, cycle.name)

private fun Resources.attributesLabel(values: Set<String>) = values.sorted().joinToString("、") {
    when (it) {
        "DD" -> getString(R.string.nittc_dd)
        "INTERNATIONAL" -> getString(R.string.nittc_international)
        else -> it
    }
}

private fun AnnotatedString.Builder.field(text: String, changed: Boolean) {
    if (changed) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text) } else append(text)
}

private fun Resources.lessonFields(lesson: MergeLesson, showCycle: Boolean) = buildAnnotatedString {
    val value = lesson.content
    val other = lesson.counterpart
    fun part(text: String, changed: Boolean) {
        if (text.isEmpty()) return
        if (length > 0) append(" ・ ")
        field(text, changed)
    }
    if (showCycle) part(cycleLabel(value.cycle), value.cycle != other?.cycle)
    part(value.teachers.joinToString("、"), value.teachers != other?.teachers)
    part(value.rooms.joinToString("、"), value.rooms != other?.rooms)
    value.remote?.let { part(getString(if (it) R.string.sktjf_remote else R.string.sktjf_merge_in_person), it != other?.remote) }
    val conditions = value.conditions
    if (conditions.all.isNotEmpty()) part(getString(R.string.sktjf_condition_required, attributesLabel(conditions.all)),
        conditions.all != other?.conditions?.all)
    if (conditions.none.isNotEmpty()) part(getString(R.string.sktjf_condition_excluded, attributesLabel(conditions.none)),
        conditions.none != other?.conditions?.none)
    lesson.elective?.let { part(getString(if (it) R.string.sktjf_merge_enrolled else R.string.sktjf_merge_elective), it) }
}
