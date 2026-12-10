package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import jp.linkserver.nittcsc.logic.validSubmissionUrl
import androidx.compose.ui.platform.LocalContext
import jp.linkserver.nittcsc.InternalFeatureFlags
import jp.linkserver.nittcsc.data.AttachmentStore
import jp.linkserver.nittcsc.data.readAttachments
import jp.linkserver.nittcsc.data.toAttachmentJson
import jp.linkserver.nittcsc.logic.sameSubject
import jp.linkserver.nittcsc.logic.subjectContains
import jp.linkserver.nittcsc.logic.subjectIdentityKey

import jp.linkserver.nittcsc.ui.theme.appInsetContainerColor
import jp.linkserver.nittcsc.ui.theme.appCardContainerColor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.TaskEntity
import jp.linkserver.nittcsc.logic.updateTeacherAutoFill
import jp.linkserver.nittcsc.ui.components.AppSwitch
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTaskScreen(
    task: TaskEntity? = null,
    subjectSuggestions: List<String> = emptyList(),
    subjectTeacherCandidates: Map<String, List<String>> = emptyMap(),
    defaultDueHour: Int = 8,
    defaultDueMinute: Int = 40,
    autoResolveInitialSubject: Boolean = true,
    showLessonDateNavigation: Boolean = true,
    showWeekdayOnDates: Boolean = false,
    isPlan: Boolean = false,
    onResolveNextLessonDateTime: suspend (subject: String, teacher: String?, fromDate: LocalDate, fromTime: LocalTime) -> Pair<LocalDate, LocalTime>? = { _, _, _, _ -> null },
    onResolvePreviousLessonDateTime: suspend (subject: String, teacher: String?, fromDate: LocalDate, fromTime: LocalTime) -> Pair<LocalDate, LocalTime>? = { _, _, _, _ -> null },
    onResolveNextLessonDateTimeSkipCurrent: suspend (subject: String, teacher: String?, fromDate: LocalDate, fromTime: LocalTime) -> Pair<LocalDate, LocalTime>? = { _, _, _, _ -> null },
    attachmentSessionId: String? = null,
    saving: Boolean = false,
    onDuplicate: ((TaskEntity) -> Unit)? = null,
    onSave: (TaskEntity) -> Unit,
    onBack: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val editorStateKey = "${if (isPlan) "plan" else "task"}:${task?.id ?: 0L}"

    val context = LocalContext.current
    val attachmentSession = attachmentSessionId ?: rememberSaveable(editorStateKey) { java.util.UUID.randomUUID().toString() }
    var attachmentsJson by rememberSaveable(editorStateKey) {
        mutableStateOf(task?.attachments.orEmpty().toAttachmentJson().toString())
    }
    val attachments = remember(attachmentsJson) { org.json.JSONArray(attachmentsJson).readAttachments() }
    var attachmentsBusy by remember(editorStateKey) { mutableStateOf(false) }
    var previewAttachment by rememberSaveable(editorStateKey) { mutableStateOf<Int?>(null) }

    var title by rememberSaveable(editorStateKey) { mutableStateOf(task?.title ?: "") }
    var description by rememberSaveable(editorStateKey) { mutableStateOf(task?.description ?: "") }
    var subject by rememberSaveable(editorStateKey) { mutableStateOf(task?.subject ?: "") }
    var teacher by rememberSaveable(editorStateKey) { mutableStateOf(task?.teacher ?: "") }
    var autoFilledTeacher by rememberSaveable(editorStateKey) {
        mutableStateOf(task?.teacher?.takeIf { task.id == 0L && it.isNotBlank() })
    }
    var autoFilledSubject by rememberSaveable(editorStateKey) { mutableStateOf(task?.subject?.trim().orEmpty()) }
    // 新規タスクで教科名が事前設定されている場合は自動検索を即座にトリガーする
    var subjectEditedByUser by rememberSaveable(editorStateKey) {
        mutableStateOf(autoResolveInitialSubject && (task?.id ?: 0L) == 0L && task?.subject?.isNotBlank() == true)
    }
    var dueDate by rememberSaveable(editorStateKey, stateSaver = LocalDateSaver) {
        mutableStateOf(task?.dueDate ?: LocalDate.now())
    }
    var dueHour by rememberSaveable(editorStateKey) { mutableStateOf(task?.dueHour ?: defaultDueHour) }
    var dueMinute by rememberSaveable(editorStateKey) { mutableStateOf(task?.dueMinute ?: defaultDueMinute) }
    var dueEditedManually by rememberSaveable(editorStateKey) { mutableStateOf(false) }
    var submissionUrl by rememberSaveable(editorStateKey) { mutableStateOf(task?.submissionUrl.orEmpty()) }
    val normalizedUrl = remember(submissionUrl) { validSubmissionUrl(submissionUrl) }
    val invalidUrl = submissionUrl.isNotBlank() && normalizedUrl == null
    var priority by rememberSaveable(editorStateKey) { mutableStateOf(task?.priority ?: 0) }
    val defaultReminderDateTime = remember(task?.id) {
        val now = LocalDateTime.now()
        val baseDate = if (now.toLocalTime() >= LocalTime.of(20, 0)) now.toLocalDate().plusDays(1) else now.toLocalDate()
        baseDate to LocalTime.of(20, 0)
    }
    var reminderExpanded by rememberSaveable(editorStateKey) { mutableStateOf(task?.reminderEnabled == true) }
    var reminderEnabled by rememberSaveable(editorStateKey) { mutableStateOf(task?.reminderEnabled ?: false) }
    var reminderDate by rememberSaveable(editorStateKey, stateSaver = LocalDateSaver) {
        mutableStateOf(task?.reminderDate ?: defaultReminderDateTime.first)
    }
    var reminderHour by rememberSaveable(editorStateKey) {
        mutableStateOf(if (task?.reminderEnabled == true) task.reminderHour else defaultReminderDateTime.second.hour)
    }
    var reminderMinute by rememberSaveable(editorStateKey) {
        mutableStateOf(if (task?.reminderEnabled == true) task.reminderMinute else defaultReminderDateTime.second.minute)
    }
    var showSubjectSuggestions by remember { mutableStateOf(false) }
    var isAutoResolvingDate by remember { mutableStateOf(false) }
    var showDatePickerDialog by rememberSaveable { mutableStateOf(false) }
    var showTimePickerDialog by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirmDialog by rememberSaveable { mutableStateOf(false) }

    data class EditorSnapshot(
        val title: String,
        val description: String,
        val subject: String,
        val teacher: String,
        val dueDate: LocalDate,
        val dueHour: Int,
        val dueMinute: Int,
        val submissionUrl: String,
        val priority: Int,
        val reminderEnabled: Boolean,
        val reminderDate: LocalDate,
        val reminderHour: Int,
        val reminderMinute: Int
    )

    fun currentSnapshot() = EditorSnapshot(
        title = title,
        description = description,
        subject = subject,
        teacher = teacher,
        dueDate = dueDate,
        dueHour = dueHour,
        dueMinute = dueMinute,
        submissionUrl = submissionUrl,
        priority = priority,
        reminderEnabled = reminderEnabled,
        reminderDate = reminderDate,
        reminderHour = reminderHour,
        reminderMinute = reminderMinute
    )

    val initialSnapshot = remember(task?.id, defaultDueHour, defaultDueMinute) {
        EditorSnapshot(
            title = task?.title ?: "",
            description = task?.description ?: "",
            subject = task?.subject ?: "",
            teacher = task?.teacher ?: "",
            dueDate = task?.dueDate ?: LocalDate.now(),
            dueHour = task?.dueHour ?: defaultDueHour,
            dueMinute = task?.dueMinute ?: defaultDueMinute,
            submissionUrl = task?.submissionUrl.orEmpty(),
            priority = task?.priority ?: 0,
            reminderEnabled = task?.reminderEnabled ?: false,
            reminderDate = task?.reminderDate ?: defaultReminderDateTime.first,
            reminderHour = if (task?.reminderEnabled == true) task.reminderHour else defaultReminderDateTime.second.hour,
            reminderMinute = if (task?.reminderEnabled == true) task.reminderMinute else defaultReminderDateTime.second.minute
        )
    }
    val initialAttachments = remember(editorStateKey) { task?.attachments.orEmpty() }
    val hasUnsavedChanges = currentSnapshot() != initialSnapshot || attachments != initialAttachments

    val teacherCandidatesForSubject = remember(subject, subjectTeacherCandidates) {
        val key = subject.trim()
        if (key.isBlank()) emptyList()
        else subjectTeacherCandidates.entries
            .firstOrNull { sameSubject(it.key, key) }
            ?.value.orEmpty()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val filteredSubjectSuggestions = remember(subject, subjectSuggestions) {
        val query = subject.trim()
        subjectSuggestions
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .filter { query.isBlank() || subjectContains(it, query) }
            .distinctBy(::subjectIdentityKey)
            .sorted()
            .take(8)
            .toList()
    }

    LaunchedEffect(subject.trim(), teacher.trim(), dueEditedManually) {
        if (!showLessonDateNavigation) return@LaunchedEffect
        if (dueEditedManually) return@LaunchedEffect
        val subjectValue = subject.trim()
        if (subjectValue.isBlank()) return@LaunchedEffect
        if (!subjectEditedByUser) return@LaunchedEffect
        isAutoResolvingDate = true
        try {
            val nextDateTime = onResolveNextLessonDateTime(
                subjectValue,
                teacher.trim().takeIf { it.isNotBlank() },
                LocalDate.now(),
                LocalTime.now()
            )
            if (nextDateTime != null && !dueEditedManually) {
                dueDate = nextDateTime.first
                dueHour = nextDateTime.second.hour
                dueMinute = nextDateTime.second.minute
            }
        } finally {
            isAutoResolvingDate = false
        }
    }

    LaunchedEffect(subject.trim(), subjectEditedByUser, subjectTeacherCandidates) {
        if (task?.extraLessonId != null && sameSubject(subject, task.subject)) return@LaunchedEffect
        if (!subjectEditedByUser && autoFilledTeacher == null) return@LaunchedEffect
        // 時間割未登録の教科を授業・試験から引き継いだ場合、その教員を維持する。
        if (sameSubject(subject, autoFilledSubject) &&
            subjectTeacherCandidates.keys.none { sameSubject(it, subject) }
        ) return@LaunchedEffect
        val result = updateTeacherAutoFill(teacher, autoFilledTeacher, teacherCandidatesForSubject)
        teacher = result.teacher
        autoFilledTeacher = result.autoFilledTeacher
        autoFilledSubject = subject.trim()
    }

    val canSave = !saving && !attachmentsBusy && !invalidUrl && title.isNotBlank() && (isPlan || subject.isNotBlank())

    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
    )

    fun saveTask(duplicate: Boolean = false) {
        if (!canSave) return
        val action = if (duplicate) onDuplicate ?: return else onSave
        action(
            TaskEntity(
                id = task?.id ?: 0,
                lessonId = task?.lessonId?.takeIf { sameSubject(subject, task.subject) },
                extraLessonId = task?.extraLessonId?.takeIf { sameSubject(subject, task.subject) && teacher.trim() == task.teacher.orEmpty().trim() },
                subject = subject.trim(),
                teacher = teacher.trim().takeIf { it.isNotEmpty() },
                title = title.trim(),
                description = description.trim().takeIf { it.isNotEmpty() },
                dueDate = dueDate,
                dueHour = dueHour,
                dueMinute = dueMinute,
                isCompleted = task?.isCompleted ?: false,
                completedDate = task?.completedDate,
                createdDate = task?.createdDate ?: LocalDate.now(),
                submissionUrl = normalizedUrl,
                attachments = attachments,
                priority = priority,
                useTeacherMatching = if (duplicate) task?.useTeacherMatching ?: true else true,
                calendarEventId = task?.calendarEventId,
                reminderEnabled = reminderEnabled,
                reminderDate = reminderDate.takeIf { reminderEnabled },
                reminderHour = reminderHour,
                reminderMinute = reminderMinute,
                reminderCalendarEventId = task?.reminderCalendarEventId
            )
        )
    }

    fun discardDraft() {
        if (InternalFeatureFlags.TASK_ATTACHMENTS) {
            coroutineScope.launch {
                val store = AttachmentStore(context)
                store.discard(attachmentSession)
                store.collectGarbage(jp.linkserver.nittcsc.data.AppDatabase.getInstance(context))
                onBack()
            }
        } else onBack()
    }

    fun handleBackRequest() {
        if (attachmentsBusy || saving) return
        if (hasUnsavedChanges) {
            showDiscardConfirmDialog = true
        } else {
            discardDraft()
        }
    }

    BackHandler { handleBackRequest() }
    previewAttachment?.let { index ->
        attachments.getOrNull(index)?.let { ref -> AttachmentViewer(ref) { previewAttachment = null } }
    }

    if (showDiscardConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirmDialog = false },
            title = { Text(stringResource(R.string.dialog_unsaved_task_changes_title)) },
            text = { Text(stringResource(R.string.dialog_unsaved_task_changes_message)) },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                showDiscardConfirmDialog = false
                                discardDraft()
                            }
                        ) {
                            Text(stringResource(R.string.btn_discard_changes))
                        }
                        Button(
                            onClick = {
                                saveTask()
                            },
                            enabled = canSave
                        ) {
                            Text(stringResource(R.string.btn_save_and_back))
                        }
                    }
                    TextButton(onClick = { showDiscardConfirmDialog = false }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            },
            dismissButton = {}
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (task != null) stringResource(if (isPlan) R.string.title_edit_plan else R.string.title_edit_task)
                               else stringResource(if (isPlan) R.string.title_add_plan else R.string.title_add_task),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = ::handleBackRequest) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                actions = {
                    if ((task?.id ?: 0L) > 0 && onDuplicate != null) {
                        TextButton(onClick = { saveTask(duplicate = true) }, enabled = canSave) {
                            Text(stringResource(R.string.task_duplicate))
                        }
                    }
                    Button(
                        onClick = { saveTask() },
                        enabled = canSave,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text(stringResource(R.string.btn_save))
                    }
                }
            )
        }
    ) { padding ->
        AdaptiveContentPane(
            modifier = Modifier.padding(padding),
            maxWidth = FormContentMaxWidth
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {

            if (InternalFeatureFlags.TASK_ATTACHMENTS) {
                AttachmentSection(attachments, attachmentSession,
                    onChange = { attachmentsJson = it.toAttachmentJson().toString() },
                    onBusy = { attachmentsBusy = it },
                    onView = { previewAttachment = attachments.indexOf(it) })
            }

            // ── 基本情報 ──────────────────────────────────────────
            SectionLabel(stringResource(R.string.section_task_basic))
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        stringResource(if (isPlan) R.string.label_plan_title else R.string.label_task_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextField(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = { Text(stringResource(if (isPlan) R.string.placeholder_plan_title else R.string.placeholder_task_title)) },
                        textStyle = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = fieldColors
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        stringResource(R.string.label_task_description),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextField(
                        value = description,
                        onValueChange = { description = it },
                        placeholder = { Text(stringResource(R.string.placeholder_task_description)) },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4,
                        colors = fieldColors
                    )
                }
            }

            // ── 教科・担当教員 ──────────────────────────────────────────
            SectionLabel(stringResource(R.string.section_task_subject))
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        stringResource(R.string.label_task_subject),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextField(
                                value = subject,
                                onValueChange = {
                                    subject = it
                                    subjectEditedByUser = true
                                    showSubjectSuggestions = false
                                },
                                placeholder = { Text(stringResource(R.string.placeholder_not_set)) },
                                textStyle = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                colors = fieldColors
                            )
                            if (filteredSubjectSuggestions.isNotEmpty()) {
                                IconButton(onClick = { showSubjectSuggestions = true }) {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = stringResource(R.string.label_task_subject),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        DropdownMenu(
                            expanded = showSubjectSuggestions && filteredSubjectSuggestions.isNotEmpty(),
                            onDismissRequest = { showSubjectSuggestions = false },
                            modifier = Modifier.fillMaxWidth(0.95f)
                        ) {
                            filteredSubjectSuggestions.forEach { candidate ->
                                DropdownMenuItem(
                                    text = { Text(candidate) },
                                    onClick = {
                                        subject = candidate
                                        subjectEditedByUser = true
                                        showSubjectSuggestions = false
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        stringResource(R.string.label_task_teacher),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextField(
                        value = teacher,
                        onValueChange = { teacher = it; autoFilledTeacher = null },
                        placeholder = { Text(stringResource(R.string.placeholder_teacher)) },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = fieldColors
                    )
                    if (teacherCandidatesForSubject.size > 1) {
                        Text(
                            text = stringResource(R.string.label_task_teacher_candidates),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            teacherCandidatesForSubject.forEach { candidate ->
                                AssistChip(
                                    onClick = { teacher = candidate; autoFilledTeacher = null },
                                    label = { Text(candidate) }
                                )
                            }
                        }
                    }
                }
            }

            // ── 期限 ──────────────────────────────────────────
            SectionLabel(
                if (isAutoResolvingDate) stringResource(R.string.label_task_due_autofill_searching)
                else stringResource(R.string.section_task_due)
            )
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (showDatePickerDialog) {
                        val datePickerState = rememberDatePickerState(
                            initialSelectedDateMillis = dueDate.toEpochDay() * 86400000L
                        )
                        DatePickerDialog(
                            onDismissRequest = { showDatePickerDialog = false },
                            confirmButton = {
                                TextButton(onClick = {
                                    datePickerState.selectedDateMillis?.let { millis ->
                                        val selectedDate = LocalDate.ofEpochDay(millis / 86400000L)
                                        if (selectedDate != dueDate) dueEditedManually = true
                                        dueDate = selectedDate
                                    }
                                    showDatePickerDialog = false
                                }) { Text(stringResource(R.string.btn_save)) }
                            },
                            dismissButton = {
                                TextButton(onClick = { showDatePickerDialog = false }) { Text(stringResource(R.string.btn_cancel)) }
                            }
                        ) { DatePicker(state = datePickerState) }
                    }
                    if (showTimePickerDialog) {
                        val timePickerState = rememberTimePickerState(
                            initialHour = dueHour,
                            initialMinute = dueMinute,
                            is24Hour = true
                        )
                        var lastHour by remember(timePickerState) { mutableStateOf(timePickerState.hour) }
                        var lastMinute by remember(timePickerState) { mutableStateOf(timePickerState.minute) }
                        LaunchedEffect(timePickerState.hour, timePickerState.minute) {
                            if (timePickerState.hour != lastHour || timePickerState.minute != lastMinute) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                lastHour = timePickerState.hour
                                lastMinute = timePickerState.minute
                            }
                        }
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { showTimePickerDialog = false },
                            confirmButton = {
                                TextButton(onClick = {
                                    if (timePickerState.hour != dueHour || timePickerState.minute != dueMinute) {
                                        dueEditedManually = true
                                    }
                                    dueHour = timePickerState.hour
                                    dueMinute = timePickerState.minute
                                    showTimePickerDialog = false
                                }) { Text(stringResource(R.string.btn_save)) }
                            },
                            dismissButton = {
                                TextButton(onClick = { showTimePickerDialog = false }) { Text(stringResource(R.string.btn_cancel)) }
                            },
                            text = { TimePicker(state = timePickerState) }
                        )
                    }
                    // Date row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDatePickerDialog = true }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.label_due_date),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            formatDateForDisplay(dueDate, showWeekdayOnDates),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    HorizontalDivider()
                    // Time row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                showTimePickerDialog = true
                            }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.label_due_time),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            String.format("%02d:%02d", dueHour, dueMinute),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    if (showLessonDateNavigation) {
                        // Navigation buttons
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (subject.isNotBlank()) {
                                        dueEditedManually = true
                                        isAutoResolvingDate = true
                                        coroutineScope.launch {
                                            try {
                                                val prevDateTime = onResolvePreviousLessonDateTime(
                                                    subject.trim(),
                                                    teacher.trim().takeIf { it.isNotBlank() },
                                                    dueDate,
                                                    LocalTime.of(dueHour, dueMinute)
                                                )
                                                if (prevDateTime != null) {
                                                    dueDate = prevDateTime.first
                                                    dueHour = prevDateTime.second.hour
                                                    dueMinute = prevDateTime.second.minute
                                                }
                                            } finally {
                                                isAutoResolvingDate = false
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                enabled = subject.isNotBlank()
                            ) {
                                Text(stringResource(R.string.btn_prev_lesson))
                            }
                            OutlinedButton(
                                onClick = {
                                    if (subject.isNotBlank()) {
                                        dueEditedManually = true
                                        isAutoResolvingDate = true
                                        coroutineScope.launch {
                                            try {
                                                val nextDateTime = onResolveNextLessonDateTimeSkipCurrent(
                                                    subject.trim(),
                                                    teacher.trim().takeIf { it.isNotBlank() },
                                                    dueDate,
                                                    LocalTime.of(dueHour, dueMinute)
                                                )
                                                if (nextDateTime != null) {
                                                    dueDate = nextDateTime.first
                                                    dueHour = nextDateTime.second.hour
                                                    dueMinute = nextDateTime.second.minute
                                                }
                                            } finally {
                                                isAutoResolvingDate = false
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                enabled = subject.isNotBlank()
                            ) {
                                Text(stringResource(R.string.btn_next_lesson))
                            }
                        }
                    }
                }
            }

            SectionLabel(stringResource(R.string.section_task_reminder))
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { reminderExpanded = !reminderExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.label_task_reminder_enable),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.desc_task_reminder_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (reminderExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null
                        )
                    }
                    if (reminderExpanded) {
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.label_task_reminder_toggle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            AppSwitch(
                                checked = reminderEnabled,
                                onCheckedChange = { reminderEnabled = it }
                            )
                        }
                        if (reminderEnabled) {
                            ReminderDatePickerRow(
                                label = stringResource(R.string.label_task_reminder_date),
                                date = reminderDate,
                                showWeekdayOnDates = showWeekdayOnDates,
                                onDateChange = { reminderDate = it }
                            )
                            ReminderTimePickerRow(
                                label = stringResource(R.string.label_task_reminder_time),
                                hour = reminderHour,
                                minute = reminderMinute,
                                onTimeChange = { h, m ->
                                    reminderHour = h
                                    reminderMinute = m
                                }
                            )
                        }
                    }
                }
            }

            TextField(
                value = submissionUrl,
                onValueChange = { submissionUrl = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.submission_url)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                isError = invalidUrl,
                supportingText = if (invalidUrl) {{ Text(stringResource(R.string.submission_url_invalid)) }} else null
            )

            // ── 優先度 ──────────────────────────────────────────
            SectionLabel(stringResource(R.string.label_task_priority))
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        1 to stringResource(R.string.label_task_priority_high),
                        0 to stringResource(R.string.label_task_priority_normal),
                        -1 to stringResource(R.string.label_task_priority_low)
                    ).forEach { (value, label) ->
                        val selected = priority == value
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { priority = value },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else appInsetContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                RadioButton(selected = selected, onClick = { priority = value })
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // bottom spacer for scroll
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(bottom = 8.dp))
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderDatePickerRow(
    label: String,
    date: LocalDate,
    showWeekdayOnDates: Boolean,
    onDateChange: (LocalDate) -> Unit
) {
    var showPicker by rememberSaveable(date) { mutableStateOf(false) }
    if (showPicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.toEpochDay() * 86400000L
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        onDateChange(LocalDate.ofEpochDay(millis / 86400000L))
                    }
                    showPicker = false
                }) { Text(stringResource(R.string.btn_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.btn_cancel)) }
            }
        ) { DatePicker(state = datePickerState) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showPicker = true }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = formatDateForDisplay(date, showWeekdayOnDates),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderTimePickerRow(
    label: String,
    hour: Int,
    minute: Int,
    onTimeChange: (Int, Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var showPicker by rememberSaveable(hour, minute) { mutableStateOf(false) }
    if (showPicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = hour,
            initialMinute = minute,
            is24Hour = true
        )
        var lastHour by remember(timePickerState) { mutableStateOf(timePickerState.hour) }
        var lastMinute by remember(timePickerState) { mutableStateOf(timePickerState.minute) }
        LaunchedEffect(timePickerState.hour, timePickerState.minute) {
            if (timePickerState.hour != lastHour || timePickerState.minute != lastMinute) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                lastHour = timePickerState.hour
                lastMinute = timePickerState.minute
            }
        }
        AlertDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    onTimeChange(timePickerState.hour, timePickerState.minute)
                    showPicker = false
                }) { Text(stringResource(R.string.btn_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.btn_cancel)) }
            },
            text = { TimePicker(state = timePickerState) }
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                showPicker = true
            }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = String.format("%02d:%02d", hour, minute),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
