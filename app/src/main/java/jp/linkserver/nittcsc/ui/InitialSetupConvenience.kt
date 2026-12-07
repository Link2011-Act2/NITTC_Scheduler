package jp.linkserver.nittcsc.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.LessonStartNotificationChipMode
import jp.linkserver.nittcsc.logic.SetupConvenienceDraft
import jp.linkserver.nittcsc.logic.defaultLessonCalendarSyncRange
import jp.linkserver.nittcsc.ui.components.AppSettingsGroup
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import java.time.LocalDate

internal val SetupConvenienceSaver = listSaver<SetupConvenienceDraft, Any>(
    save = { draft ->
        listOf(draft.lessonNotifications, draft.notificationMinutes, draft.liveUpdates,
            draft.progressCountsDown, draft.liveUpdateEarlyMinutes, draft.chipMode.name, draft.taskCalendar) +
            draft.lessonCalendarRange?.let { listOf(it.first.toEpochDay(), it.second.toEpochDay()) }.orEmpty()
    },
    restore = { values ->
        SetupConvenienceDraft(
            lessonNotifications = values[0] as Boolean,
            notificationMinutes = values[1] as Int,
            liveUpdates = values[2] as Boolean,
            progressCountsDown = values[3] as Boolean,
            liveUpdateEarlyMinutes = values[4] as Int,
            chipMode = LessonStartNotificationChipMode.valueOf(values[5] as String),
            taskCalendar = values[6] as Boolean,
            lessonCalendarRange = (values.getOrNull(7) as? Long)?.let {
                LocalDate.ofEpochDay(it) to LocalDate.ofEpochDay(values[8] as Long)
            }
        )
    }
)

private enum class SetupCalendarOption { LESSONS, TASKS }

internal class SetupConvenienceActions(
    val requestPending: Boolean,
    val message: Int?,
    val toggleNotifications: (Boolean) -> Unit,
    val toggleLessonCalendar: (Boolean) -> Unit,
    val toggleTaskCalendar: (Boolean) -> Unit
)

@Composable
internal fun rememberSetupConvenienceActions(
    draft: SetupConvenienceDraft,
    state: SchedulerUiState,
    today: LocalDate,
    onNotificationPermissionRequested: () -> Unit,
    update: ((SetupConvenienceDraft) -> SetupConvenienceDraft) -> Unit
): SetupConvenienceActions {
    val context = LocalContext.current
    val (notificationsAllowed) = rememberNotificationPermissions(draft.lessonNotifications, supportsLiveUpdates = false)
    var notificationRequested by rememberSaveable { mutableStateOf(false) }
    var notificationPending by rememberSaveable { mutableStateOf(false) }
    var calendarRequested by rememberSaveable { mutableStateOf(false) }
    var calendarPending by rememberSaveable { mutableStateOf<SetupCalendarOption?>(null) }
    var pendingLessonRange by rememberSaveable { mutableStateOf<LongArray?>(null) }
    var showRange by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<Int?>(null) }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationPending = false
        update { it.copy(lessonNotifications = granted) }
        message = if (granted) null else R.string.warning_notifications_disabled
    }

    fun enableCalendar(option: SetupCalendarOption, range: Pair<LocalDate, LocalDate>?) {
        update { current ->
            when (option) {
                SetupCalendarOption.LESSONS -> current.copy(lessonCalendarRange = requireNotNull(range))
                SetupCalendarOption.TASKS -> current.copy(taskCalendar = true)
            }
        }
    }

    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val option = calendarPending
        val range = pendingLessonRange?.let { LocalDate.ofEpochDay(it[0]) to LocalDate.ofEpochDay(it[1]) }
        calendarPending = null
        pendingLessonRange = null
        if (option != null && grants[Manifest.permission.READ_CALENDAR] == true &&
            grants[Manifest.permission.WRITE_CALENDAR] == true) {
            enableCalendar(option, range)
        } else if (option != null) {
            message = R.string.msg_task_calendar_auto_disabled
        }
    }

    fun requestCalendar(option: SetupCalendarOption, range: Pair<LocalDate, LocalDate>? = null) {
        message = null
        when {
            hasCalendarPermission(context) -> enableCalendar(option, range)
            calendarRequested -> message = R.string.msg_task_calendar_auto_disabled
            else -> {
                calendarRequested = true
                calendarPending = option
                pendingLessonRange = range?.let { longArrayOf(it.first.toEpochDay(), it.second.toEpochDay()) }
                calendarLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
            }
        }
    }

    if (showRange) {
        val (start, end) = defaultLessonCalendarSyncRange(
            today, state.settings?.termStart ?: today, state.settings?.termEnd ?: today, state.longBreaks
        )
        LessonCalendarSyncWizard(start, end, onConfirm = { first, last ->
            showRange = false
            requestCalendar(SetupCalendarOption.LESSONS, first to last)
        }, onDismiss = { showRange = false })
    }

    return SetupConvenienceActions(
        requestPending = notificationPending || calendarPending != null,
        message = message,
        toggleNotifications = { enabled ->
            if (!notificationPending) {
                message = null
                val canRequest = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                val granted = if (canRequest) {
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                } else notificationsAllowed
                when {
                    !enabled || granted -> update { it.copy(lessonNotifications = enabled) }
                    canRequest && !notificationRequested -> {
                        notificationRequested = true
                        notificationPending = true
                        onNotificationPermissionRequested()
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    else -> message = R.string.warning_notifications_disabled
                }
            }
        },
        toggleLessonCalendar = { enabled ->
            if (calendarPending == null) {
                message = null
                if (enabled) showRange = true else update { it.copy(lessonCalendarRange = null) }
            }
        },
        toggleTaskCalendar = { enabled ->
            if (calendarPending == null) {
                message = null
                if (enabled) requestCalendar(SetupCalendarOption.TASKS) else update { it.copy(taskCalendar = false) }
            }
        }
    )
}

@Composable
internal fun SetupConvenientFeatures(
    draft: SetupConvenienceDraft,
    actions: SetupConvenienceActions,
    onOpenNotificationDetails: () -> Unit
) {
    Text(stringResource(R.string.setup_convenient_features_description))
    LessonStartNotificationSettingsEntry(draft.lessonNotifications, onOpenNotificationDetails, actions.toggleNotifications)
    AppSettingsGroup {
        item("lesson-calendar") {
            SettingsSwitchRow(stringResource(R.string.label_sync_lessons_to_calendar),
                stringResource(R.string.desc_sync_lessons_to_calendar),
                draft.lessonCalendarRange != null, onCheckedChange = actions.toggleLessonCalendar)
        }
        item("task-calendar") {
            SettingsSwitchRow(stringResource(R.string.label_add_tasks_to_calendar),
                stringResource(R.string.desc_add_tasks_to_calendar),
                draft.taskCalendar, onCheckedChange = actions.toggleTaskCalendar)
        }
    }
    actions.message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
}
