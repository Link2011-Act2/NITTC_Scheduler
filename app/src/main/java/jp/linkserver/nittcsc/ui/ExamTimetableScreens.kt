package jp.linkserver.nittcsc.ui

import jp.linkserver.nittcsc.logic.sameSubject

import jp.linkserver.nittcsc.ui.theme.appInsetContainerColor
import jp.linkserver.nittcsc.ui.theme.appCardContainerColor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.InternalFeatureFlags
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.DayType
import jp.linkserver.nittcsc.data.DayTypeEntity
import jp.linkserver.nittcsc.data.ExamDayScheduleEntity
import jp.linkserver.nittcsc.data.ExamLessonEntity
import jp.linkserver.nittcsc.data.HolidaySpecialLabel
import jp.linkserver.nittcsc.data.SettingsEntity
import jp.linkserver.nittcsc.logic.adaptiveEditorColumnCount
import jp.linkserver.nittcsc.logic.canBridgeExamDays
import jp.linkserver.nittcsc.logic.generateClassSlots
import jp.linkserver.nittcsc.logic.formatExamPeriodLabel
import jp.linkserver.nittcsc.logic.forExamTimetable
import jp.linkserver.nittcsc.logic.updateTeacherAutoFill
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class ExamPeriod(
    val label: HolidaySpecialLabel,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val dates: List<LocalDate>
)

/** 期間内の通常の休日を、試験日として誤って選択しない。 */
internal fun examPeriodContainingDate(periods: List<ExamPeriod>, date: LocalDate): ExamPeriod? =
    periods.firstOrNull { date in it.dates }

fun buildExamPeriods(dayTypes: Collection<DayTypeEntity>): List<ExamPeriod> {
    val holidays = dayTypes.filter { it.dayType == DayType.HOLIDAY }.mapTo(mutableSetOf()) { it.date }
    val examDays = dayTypes
        .filter { it.holidaySpecialLabel?.usesExamTimetable == true }
        .sortedBy { it.date }
    if (examDays.isEmpty()) return emptyList()

    val result = mutableListOf<ExamPeriod>()
    var currentLabel = examDays.first().holidaySpecialLabel!!
    var currentDates = mutableListOf(examDays.first().date)
    examDays.drop(1).forEach { day ->
        val label = day.holidaySpecialLabel!!
        val continuesCurrent = label == currentLabel &&
            canBridgeExamDays(currentDates.last(), day.date, holidays)
        if (continuesCurrent) {
            currentDates += day.date
        } else {
            result += ExamPeriod(currentLabel, currentDates.first(), currentDates.last(), currentDates.toList())
            currentLabel = label
            currentDates = mutableListOf(day.date)
        }
    }
    result += ExamPeriod(currentLabel, currentDates.first(), currentDates.last(), currentDates.toList())
    return result
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamTimetablePeriodListScreen(
    periods: List<ExamPeriod>,
    configuredDates: Set<LocalDate>,
    examNames: Map<LocalDate, String> = emptyMap(),
    onBack: () -> Unit,
    onOpenPeriod: (ExamPeriod) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_exam_timetable_periods)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                }
            )
        }
    ) { padding ->
        AdaptiveContentPane(
            modifier = Modifier.padding(padding),
            maxWidth = ListContentMaxWidth
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            item {
                Text(
                    text = stringResource(R.string.desc_exam_timetable_periods),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (periods.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.msg_exam_timetable_no_periods),
                            modifier = Modifier.padding(20.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(periods, key = { "${it.label}-${it.startDate}" }) { period ->
                    val configuredCount = period.dates.count(configuredDates::contains)
                    val examName = period.dates
                        .firstNotNullOfOrNull { date -> examNames[date]?.trim()?.takeIf { it.isNotBlank() } }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPeriod(period) },
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = examName ?: stringResource(examPeriodTitleRes(period.label)),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(
                                        R.string.label_exam_period_range,
                                        period.startDate.format(examDateFormatter),
                                        period.endDate.format(examDateFormatter)
                                    ),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = stringResource(
                                        R.string.label_exam_period_progress,
                                        configuredCount,
                                        period.dates.size
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (configuredCount == period.dates.size) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
            }
        }
    }
}

internal data class ExamSlotDraft(
    val slotIndex: Int,
    val start: LocalTime,
    val end: LocalTime,
    val subject: String,
    val teacher: String,
    val location: String,
    val memo: String
)

internal fun mergeExamDrafts(
    initial: Map<LocalDate, List<ExamSlotDraft>>,
    edits: Map<LocalDate, List<ExamSlotDraft>>,
    bases: Map<LocalDate, List<ExamSlotDraft>> = emptyMap()
) = initial.mapValues { (date, slots) ->
    val merged = slots.associateBy { it.slotIndex }.toMutableMap()
    for (edit in edits[date].orEmpty()) {
        val current = merged[edit.slotIndex]
        val base = bases[date]?.firstOrNull { it.slotIndex == edit.slotIndex }
        // 入力していない項目（時刻や遅れて読み込まれたメモ等）は最新値を使う。
        merged[edit.slotIndex] = if (current == null || base == null) edit else current.copy(
            subject = if (edit.subject == base.subject) current.subject else edit.subject,
            teacher = if (edit.teacher == base.teacher) current.teacher else edit.teacher,
            location = if (edit.location == base.location) current.location else edit.location,
            memo = if (edit.memo == base.memo) current.memo else edit.memo
        )
    }
    merged.values.sortedBy { it.slotIndex }
}

private val ExamDraftsSaver = listSaver<Map<LocalDate, List<ExamSlotDraft>>, Any>(
    save = { draftsByDate ->
        draftsByDate
            .toSortedMap()
            .flatMap { (date, drafts) ->
                drafts.sortedBy(ExamSlotDraft::slotIndex).flatMap { draft ->
                    listOf(
                        date.toEpochDay(),
                        draft.slotIndex,
                        draft.start.hour,
                        draft.start.minute,
                        draft.end.hour,
                        draft.end.minute,
                        draft.subject,
                        draft.teacher,
                        draft.location,
                        draft.memo
                    )
                }
            }
    },
    restore = { saved ->
        saved.chunked(10)
            .mapNotNull { values ->
                if (values.size != 10) return@mapNotNull null
                val date = LocalDate.ofEpochDay((values[0] as Number).toLong())
                date to ExamSlotDraft(
                    slotIndex = (values[1] as Number).toInt(),
                    start = LocalTime.of(
                        (values[2] as Number).toInt(),
                        (values[3] as Number).toInt()
                    ),
                    end = LocalTime.of(
                        (values[4] as Number).toInt(),
                        (values[5] as Number).toInt()
                    ),
                    subject = values[6] as String,
                    teacher = values[7] as String,
                    location = values[8] as String,
                    memo = values[9] as String
                )
            }
            .groupBy(keySelector = { it.first }, valueTransform = { it.second })
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamTimetableEditorScreen(
    period: ExamPeriod,
    settings: SettingsEntity,
    existingSchedules: Map<LocalDate, ExamDayScheduleEntity>,
    existingLessons: Map<Pair<LocalDate, Int>, ExamLessonEntity>,
    subjectSuggestions: List<String> = emptyList(),
    subjectTeacherCandidates: Map<String, List<String>> = emptyMap(),
    onBackBlockedChange: ((Boolean) -> Unit)? = null,
    onBack: () -> Unit,
    onSave: (List<ExamDayScheduleEntity>, List<ExamLessonEntity>) -> Unit
) = androidx.compose.runtime.key(period.label.name, period.startDate.toEpochDay()) {
    val defaultExamName = stringResource(examPeriodTitleRes(period.label))
    val initialExamName = remember(period, existingSchedules) {
        period.dates.firstNotNullOfOrNull { date ->
            existingSchedules[date]?.examName?.trim()?.takeIf { it.isNotBlank() }
        }.orEmpty()
    }
    var editedName by rememberSaveable { mutableStateOf<String?>(null) }
    val examName = editedName ?: initialExamName
    var showExamNameDialog by rememberSaveable { mutableStateOf(false) }
    var examNameDraft by rememberSaveable { mutableStateOf("") }
    val initialDrafts = remember(period, settings, existingSchedules, existingLessons) {
        period.dates.associateWith { date ->
            val saved = existingLessons.values
                .filter { it.date == date }
                .sortedBy { it.slotIndex }
            if (saved.isNotEmpty()) {
                saved.map { lesson ->
                    ExamSlotDraft(
                        slotIndex = lesson.slotIndex,
                        start = LocalTime.of(lesson.startHour, lesson.startMinute),
                        end = LocalTime.of(lesson.endHour, lesson.endMinute),
                        subject = lesson.subject,
                        teacher = lesson.teacher,
                        location = lesson.location,
                        memo = lesson.memo
                    )
                }
            } else {
                generateClassSlots(
                    periodsPerDay = settings.examPeriodsPerDay.coerceAtLeast(1),
                    periodDurationMin = settings.examPeriodDurationMin,
                    breakBetweenPeriodsMin = settings.examBreakBetweenPeriodsMin,
                    lunchBreakMin = settings.examLunchBreakMin,
                    firstPeriodStartHour = settings.examFirstPeriodStartHour,
                    firstPeriodStartMinute = settings.examFirstPeriodStartMinute,
                    periodLabelStyle = settings.periodLabelStyle.forExamTimetable(),
                    lunchAfterPeriod = settings.examLunchAfterPeriod
                ).map { slot ->
                    ExamSlotDraft(slot.index, slot.start, slot.end, "", "", "", "")
                }
            }
        }
    }
    // 復元するのは入力したコマだけ。日付と未編集のコマは常に現在の期間から補う。
    var edits by rememberSaveable(stateSaver = ExamDraftsSaver) {
        mutableStateOf(emptyMap<LocalDate, List<ExamSlotDraft>>())
    }
    var bases by rememberSaveable(stateSaver = ExamDraftsSaver) {
        mutableStateOf(emptyMap<LocalDate, List<ExamSlotDraft>>())
    }
    val draftsByDate = remember(initialDrafts, edits, bases) {
        mergeExamDrafts(initialDrafts, edits, bases)
    }
    var showDiscardConfirmDialog by rememberSaveable(period.startDate) { mutableStateOf(false) }
    var selectedDateEpochDay by rememberSaveable(period.startDate) {
        mutableStateOf(period.startDate.toEpochDay())
    }
    val selectedDate = LocalDate.ofEpochDay(selectedDateEpochDay).takeIf(period.dates::contains)
        ?: period.startDate
    val selectedDrafts = draftsByDate.getValue(selectedDate)
    val hasUnsavedChanges = examName != initialExamName || draftsByDate != initialDrafts
    fun updateDraft(slotIndex: Int, transform: (ExamSlotDraft) -> ExamSlotDraft) {
        val updated = transform(selectedDrafts.first { it.slotIndex == slotIndex })
        val others = edits[selectedDate].orEmpty().filterNot { it.slotIndex == slotIndex }
        val initial = initialDrafts.getValue(selectedDate).firstOrNull { it.slotIndex == slotIndex }
        if (initial != null) {
            bases = bases + (selectedDate to (bases[selectedDate].orEmpty().filterNot { it.slotIndex == slotIndex } + initial))
        }
        edits = edits + (selectedDate to if (updated == initial) others else others + updated)
    }

    fun saveAll() {
        if (period.dates.any { draftsByDate[it].isNullOrEmpty() }) return
        val now = System.currentTimeMillis()
        val schedules = period.dates.map { date ->
            val existing = existingSchedules[date]
            ExamDayScheduleEntity(
                date = date,
                arrivalHour = existing?.arrivalHour ?: settings.examArrivalHour,
                arrivalMinute = existing?.arrivalMinute ?: settings.examArrivalMinute,
                examName = examName.trim(),
                updatedAt = now
            )
        }
        val lessons = draftsByDate.flatMap { (date, drafts) ->
            drafts.map { draft ->
                ExamLessonEntity(
                    date = date,
                    slotIndex = draft.slotIndex,
                    startHour = draft.start.hour,
                    startMinute = draft.start.minute,
                    endHour = draft.end.hour,
                    endMinute = draft.end.minute,
                    subject = draft.subject.trim(),
                    teacher = draft.teacher.trim(),
                    location = draft.location.trim(),
                    memo = draft.memo.trim(),
                    updatedAt = now
                )
            }
        }
        onSave(schedules, lessons)
    }

    fun handleBackRequest() {
        if (hasUnsavedChanges) {
            showDiscardConfirmDialog = true
        } else {
            onBack()
        }
    }

    SideEffect { onBackBlockedChange?.invoke(hasUnsavedChanges) }
    BackHandler(enabled = onBackBlockedChange == null || hasUnsavedChanges) { handleBackRequest() }

    if (showExamNameDialog) {
        AlertDialog(
            onDismissRequest = { showExamNameDialog = false },
            title = { Text(stringResource(R.string.dialog_edit_exam_name_title)) },
            text = {
                OutlinedTextField(
                    value = examNameDraft,
                    onValueChange = { examNameDraft = it },
                    label = { Text(stringResource(R.string.label_exam_name)) },
                    placeholder = { Text(defaultExamName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        editedName = examNameDraft.trim().takeUnless { it == initialExamName }
                        showExamNameDialog = false
                    }
                ) {
                    Text(stringResource(R.string.btn_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExamNameDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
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
                                onBack()
                            }
                        ) {
                            Text(stringResource(R.string.btn_discard_changes))
                        }
                        Button(onClick = ::saveAll) {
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = examName.trim().ifBlank { defaultExamName },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        IconButton(
                            onClick = {
                                examNameDraft = examName
                                showExamNameDialog = true
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.dialog_edit_exam_name_title)
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = ::handleBackRequest) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    TextButton(onClick = ::saveAll) {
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
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columnCount = adaptiveEditorColumnCount(
                    availableWidthDp = maxWidth.value.toInt(),
                    enabled = InternalFeatureFlags.ADAPTIVE_LARGE_SCREEN_LAYOUT
                )
                val draftRows = remember(selectedDrafts, columnCount) {
                    selectedDrafts.chunked(columnCount)
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            period.dates.forEach { date ->
                                val selected = date == selectedDate
                                Surface(
                                    modifier = Modifier.clickable {
                                        selectedDateEpochDay = date.toEpochDay()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        appInsetContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                                    }
                                ) {
                                    Text(
                                        text = date.format(examTabDateFormatter),
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                    item {
                        val schedule = existingSchedules[selectedDate]
                        Text(
                            text = stringResource(
                                R.string.label_exam_editor_arrival,
                                schedule?.arrivalHour ?: settings.examArrivalHour,
                                schedule?.arrivalMinute ?: settings.examArrivalMinute
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(draftRows, key = { row -> "$selectedDate/${row.first().slotIndex}" }) { row ->
                        EqualHeightEditorRow(
                            items = row,
                            columnCount = columnCount
                        ) { draft, cardModifier ->
                            ExamSlotEditorCard(
                                modifier = cardModifier,
                                date = selectedDate,
                                draft = draft,
                                periodLabel = formatExamPeriodLabel(
                                    draft.slotIndex,
                                    settings.periodLabelStyle
                                ),
                                subjectSuggestions = subjectSuggestions,
                                subjectTeacherCandidates = subjectTeacherCandidates,
                                onUpdateDraft = { updated ->
                                    updateDraft(draft.slotIndex) { updated }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamSlotEditorCard(
    modifier: Modifier = Modifier,
    date: LocalDate,
    draft: ExamSlotDraft,
    periodLabel: String,
    subjectSuggestions: List<String>,
    subjectTeacherCandidates: Map<String, List<String>>,
    onUpdateDraft: (ExamSlotDraft) -> Unit
) {
    var showSubjectSuggestions by remember(date, draft.slotIndex) {
        mutableStateOf(false)
    }
    val filteredSubjectSuggestions = rememberSubjectSuggestions(subjectSuggestions, draft.subject)
    val teacherCandidatesForSubject = remember(draft.subject, subjectTeacherCandidates) {
        val subject = draft.subject.trim()
        subjectTeacherCandidates.entries
            .firstOrNull { sameSubject(it.key, subject) }
            ?.value
            .orEmpty()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
    var autoFilledTeacher by rememberSaveable(date.toEpochDay(), draft.slotIndex) {
        mutableStateOf<String?>(null)
    }
    fun updateSubject(value: String) {
        val candidates = subjectTeacherCandidates.entries
            .firstOrNull { sameSubject(it.key, value) }?.value.orEmpty()
        val result = updateTeacherAutoFill(draft.teacher, autoFilledTeacher, candidates)
        autoFilledTeacher = result.autoFilledTeacher
        onUpdateDraft(draft.copy(subject = value, teacher = result.teacher))
    }
    LaunchedEffect(teacherCandidatesForSubject) {
        if (autoFilledTeacher == null) return@LaunchedEffect
        val result = updateTeacherAutoFill(draft.teacher, autoFilledTeacher, teacherCandidatesForSubject)
        autoFilledTeacher = result.autoFilledTeacher
        if (draft.teacher != result.teacher) onUpdateDraft(draft.copy(teacher = result.teacher))
    }
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent
    )

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = periodLabel,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = "%02d:%02d–%02d:%02d".format(
                        draft.start.hour,
                        draft.start.minute,
                        draft.end.hour,
                        draft.end.minute
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = stringResource(R.string.label_exam_subject),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = draft.subject,
                        onValueChange = { value ->
                            updateSubject(value)
                            showSubjectSuggestions = false
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.label_exam_no_test),
                                style = MaterialTheme.typography.titleMedium
                            )
                        },
                        textStyle = MaterialTheme.typography.titleMedium,
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.weight(1f)
                    )
                    if (filteredSubjectSuggestions.isNotEmpty()) {
                        IconButton(onClick = { showSubjectSuggestions = true }) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = stringResource(R.string.label_exam_subject),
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
                                updateSubject(candidate)
                                showSubjectSuggestions = false
                            }
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextField(
                    value = draft.teacher,
                    onValueChange = { value ->
                        autoFilledTeacher = null
                        onUpdateDraft(draft.copy(teacher = value))
                    },
                    placeholder = { Text(stringResource(R.string.label_exam_teacher)) },
                    textStyle = MaterialTheme.typography.bodySmall,
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                TextField(
                    value = draft.location,
                    onValueChange = { value -> onUpdateDraft(draft.copy(location = value)) },
                    placeholder = { Text(stringResource(R.string.label_exam_location)) },
                    textStyle = MaterialTheme.typography.bodySmall,
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
            }
            if (teacherCandidatesForSubject.size > 1) {
                Text(
                    text = stringResource(R.string.label_task_teacher_candidates),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    teacherCandidatesForSubject.forEach { candidate ->
                        AssistChip(
                            onClick = {
                                autoFilledTeacher = null
                                onUpdateDraft(draft.copy(teacher = candidate))
                            },
                            label = { Text(candidate) }
                        )
                    }
                }
            }
            HorizontalDivider()
            Text(
                text = stringResource(R.string.label_exam_memo),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextField(
                value = draft.memo,
                onValueChange = { value -> onUpdateDraft(draft.copy(memo = value)) },
                placeholder = { Text(stringResource(R.string.placeholder_not_set)) },
                textStyle = MaterialTheme.typography.bodyMedium,
                minLines = 2,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun examPeriodTitleRes(label: HolidaySpecialLabel): Int = label.textResources().title

private val examDateFormatter = DateTimeFormatter.ofPattern("M/d")
private val examTabDateFormatter = DateTimeFormatter.ofPattern("M/d(E)")
