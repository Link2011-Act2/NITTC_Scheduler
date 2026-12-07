package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.ui.components.ValuePreferenceRow
import jp.linkserver.nittcsc.ui.theme.LocalUiDesignMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LessonCalendarSyncWizard(
    initialStart: LocalDate,
    initialEnd: LocalDate,
    onConfirm: (LocalDate, LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    var startEpoch by rememberSaveable { mutableLongStateOf(initialStart.toEpochDay()) }
    var endEpoch by rememberSaveable { mutableLongStateOf(initialEnd.toEpochDay()) }
    var pickingStart by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val start = LocalDate.ofEpochDay(startEpoch)
    val end = LocalDate.ofEpochDay(endEpoch)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_lesson_calendar_sync_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.dialog_lesson_calendar_sync_message),
                    style = MaterialTheme.typography.bodyMedium)
                LessonCalendarSyncDateRow(stringResource(R.string.label_lesson_calendar_sync_start), start) {
                    pickingStart = true
                }
                LessonCalendarSyncDateRow(stringResource(R.string.label_lesson_calendar_sync_end), end) {
                    pickingStart = false
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(start, end) }) { Text(stringResource(R.string.btn_enable_sync)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } }
    )

    pickingStart?.let { isStart ->
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = (if (isStart) startEpoch else endEpoch) * 86_400_000L
        )
        DatePickerDialog(
            onDismissRequest = { pickingStart = null },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { millis ->
                        val day = millis / 86_400_000L
                        if (isStart) {
                            startEpoch = day
                            endEpoch = maxOf(endEpoch, day)
                        } else {
                            startEpoch = minOf(startEpoch, day)
                            endEpoch = day
                        }
                    }
                    pickingStart = null
                }) { Text(stringResource(R.string.btn_save)) }
            },
            dismissButton = {
                TextButton(onClick = { pickingStart = null }) { Text(stringResource(R.string.btn_cancel)) }
            }
        ) { DatePicker(state = picker) }
    }
}

@Composable
internal fun LessonCalendarSyncDateRow(label: String, date: LocalDate, onClick: () -> Unit) {
    val formatted = date.format(DateTimeFormatter.ofPattern("yyyy/MM/dd"))
    if (LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE) {
        ValuePreferenceRow(label, formatted, onClick)
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onClick) { Text(formatted) }
        }
    }
}
