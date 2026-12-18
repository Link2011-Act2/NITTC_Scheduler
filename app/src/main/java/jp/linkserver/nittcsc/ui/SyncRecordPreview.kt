package jp.linkserver.nittcsc.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.sync.SyncChoice
import jp.linkserver.nittcsc.sync.SyncConflict
import jp.linkserver.nittcsc.sync.SyncRecordSummary

@Composable
internal fun SyncRecordPreview(conflicts: List<SyncConflict>, choices: Map<String, SyncChoice>) {
    if (conflicts.none { it.isRecord }) return
    Text(stringResource(R.string.sync_record_review))
    var added = 0
    var deleted = 0
    var updated = 0
    var kept = 0
    for (conflict in conflicts) {
        if (!conflict.isRecord) continue
        when (choices[conflict.datasetKey]) {
            null -> continue
            SyncChoice.LOCAL -> if (conflict.localRecord != null) kept++
            SyncChoice.REMOTE -> when {
                conflict.localRecord == null -> added++
                conflict.remoteRecord == null -> deleted++
                else -> updated++
            }
        }
    }
    Text(stringResource(R.string.sync_record_choices, added, updated, deleted, kept))
}

@Composable
internal fun SyncRecordDetails(conflict: SyncConflict) {
    conflict.categoryCounts?.let { (here, there) ->
        Text(stringResource(R.string.sync_category_counts, conflict.localDeviceName, here, conflict.remoteDeviceName, there))
    }
    if (!conflict.isRecord) return
    val a = conflict.localRecord
    val b = conflict.remoteRecord
    if (a != null && b != null) {
        if (a.files != b.files) Text(stringResource(R.string.sync_different_files))
        if (a.extra != b.extra) Text(stringResource(R.string.sync_different_extra))
    }
    RecordSide(conflict.localDeviceName, a)
    RecordSide(conflict.remoteDeviceName, b)
}

@Composable
private fun RecordSide(device: String, record: SyncRecordSummary?) {
    val description = if (record == null) stringResource(R.string.sync_record_delete) else {
        val status = stringResource(if (record.completed) R.string.sync_record_done else R.string.sync_record_open)
        val reminder = record.reminder?.let { stringResource(R.string.sync_record_reminder, it) }
        val priority = when {
            record.priority > 0 -> stringResource(R.string.label_task_priority_high)
            record.priority < 0 -> stringResource(R.string.label_task_priority_low)
            else -> null
        }
        val lesson = record.lesson?.let { stringResource(R.string.sync_record_slot, java.time.DayOfWeek.of(it.first)
            .getDisplayName(java.time.format.TextStyle.SHORT, LocalConfiguration.current.locales[0]), it.second) }
        val matching = if (record.teacherMatching) stringResource(R.string.sync_record_teacher) else null
        listOfNotNull(record.text, status, priority, lesson, matching, reminder).joinToString(" · ")
    }
    Text(stringResource(R.string.sync_record_side, device, description))
}
