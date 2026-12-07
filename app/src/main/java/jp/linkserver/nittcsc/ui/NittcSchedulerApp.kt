package jp.linkserver.nittcsc.ui

import jp.linkserver.nittcsc.logic.sameSubject
import jp.linkserver.nittcsc.logic.normalizeSubjectRomanNumerals
import jp.linkserver.nittcsc.logic.subjectContains
import jp.linkserver.nittcsc.logic.subjectIdentityKey

import jp.linkserver.nittcsc.ui.theme.appDialogSectionColor
import jp.linkserver.nittcsc.ui.theme.appCardContainerColor
import jp.linkserver.pyrite.screen.PyriteScreenTransition

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.InternalFeatureFlags
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import jp.linkserver.nittcsc.calendar.CalendarExporter
import jp.linkserver.nittcsc.calendar.TaskCalendarSync
import jp.linkserver.nittcsc.data.DayType
import jp.linkserver.nittcsc.data.DayTypeEntity
import jp.linkserver.nittcsc.data.ChangedLessonEntity
import jp.linkserver.nittcsc.data.ExamLessonEntity
import jp.linkserver.nittcsc.data.hasEnteredContent
import jp.linkserver.nittcsc.data.HolidaySpecialLabel
import jp.linkserver.nittcsc.data.LessonDraft
import jp.linkserver.nittcsc.data.LessonEntity
import jp.linkserver.nittcsc.data.LessonMode
import jp.linkserver.nittcsc.data.LessonNoteEntity
import jp.linkserver.nittcsc.data.LongBreakEntity
import jp.linkserver.nittcsc.data.PlanEntity
import jp.linkserver.nittcsc.data.ResolvedLesson
import jp.linkserver.nittcsc.data.SettingsEntity
import jp.linkserver.nittcsc.data.TaskEntity
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.logic.ExamTimetableDisplay
import androidx.compose.ui.platform.testTag
import jp.linkserver.nittcsc.logic.examTimetableDisplay
import jp.linkserver.nittcsc.logic.CLASS_SLOTS
import jp.linkserver.nittcsc.logic.ClassSlot
import jp.linkserver.nittcsc.logic.ExportRange
import jp.linkserver.nittcsc.logic.ExportResult
import jp.linkserver.nittcsc.logic.LessonKey
import jp.linkserver.nittcsc.logic.NaturalLanguageTaskParser
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.logic.academicYearEnd
import jp.linkserver.nittcsc.logic.academicYearForDate
import jp.linkserver.nittcsc.logic.academicYearStart
import jp.linkserver.nittcsc.logic.adaptiveEditorColumnCount
import jp.linkserver.nittcsc.logic.shouldUseLargeScreenLayout
import jp.linkserver.nittcsc.logic.shouldUseNavigationRail
import jp.linkserver.nittcsc.logic.shouldUseTwoPaneLayout
import jp.linkserver.nittcsc.logic.buildLessonAutocompleteOptions
import jp.linkserver.nittcsc.logic.updateTeacherAutoFill
import jp.linkserver.nittcsc.logic.findTaskLessonSlotIndex
import jp.linkserver.nittcsc.data.EffectiveSchoolSchedule
import jp.linkserver.nittcsc.data.departureTime
import jp.linkserver.nittcsc.logic.formatExamPeriodLabel
import jp.linkserver.nittcsc.logic.forExamTimetable
import jp.linkserver.nittcsc.logic.generateClassSlots
import jp.linkserver.nittcsc.logic.japaneseDayOfWeekSearchText
import jp.linkserver.nittcsc.logic.matchesTaskPlanSearch
import jp.linkserver.nittcsc.logic.normalizeSearchText
import jp.linkserver.nittcsc.logic.planMatchesLesson
import jp.linkserver.nittcsc.logic.taskMatchesLesson
import jp.linkserver.nittcsc.logic.timetableTermForDate
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.configuredTimetableTerms
import jp.linkserver.nittcsc.logic.currentSchoolTerm
import jp.linkserver.nittcsc.logic.schoolTermForDate
import jp.linkserver.nittcsc.logic.sktjfCode
import jp.linkserver.nittcsc.logic.timetableTermFromSktjfCode
import jp.linkserver.nittcsc.logic.timetableTermNeedsSetup
import jp.linkserver.nittcsc.logic.tokenizeSearchQuery
import jp.linkserver.nittcsc.logic.usesNoLessonAppearance
import jp.linkserver.nittcsc.ml.ModelDownloadManager
import jp.linkserver.nittcsc.ml.VlmInferenceEngine
import jp.linkserver.nittcsc.ml.VlmInferenceService
import jp.linkserver.nittcsc.reminder.PlanReminderWorker
import jp.linkserver.nittcsc.reminder.TaskReminderWorker
import jp.linkserver.nittcsc.ui.components.AppBottomNavigation
import jp.linkserver.nittcsc.ui.components.AppBottomNavigationItem
import jp.linkserver.nittcsc.ui.components.AppConnectedButtonGroup
import jp.linkserver.nittcsc.ui.components.AppFloatingToolbar
import jp.linkserver.nittcsc.ui.components.AppIconButton
import jp.linkserver.nittcsc.ui.components.AppSplitButton
import jp.linkserver.nittcsc.ui.components.AppTopAppBar
import jp.linkserver.nittcsc.ui.theme.LocalUiDesignMode
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import jp.linkserver.nittcsc.sync.NearbyPhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

enum class AppTab(
    @param:StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    Output(
        R.string.tab_output,
        Icons.Filled.TableChart,
        Icons.Outlined.TableChart
    ),
    Tasks(
        R.string.tab_tasks,
        Icons.AutoMirrored.Filled.Assignment,
        Icons.AutoMirrored.Outlined.Assignment
    ),
    Plans(
        R.string.tab_plans,
        Icons.Filled.Event,
        Icons.Outlined.Event
    ),
    Timetable(
        R.string.tab_timetable,
        Icons.Filled.EditCalendar,
        Icons.Outlined.EditCalendar
    ),
    AbTable(
        R.string.tab_ab_table,
        Icons.Filled.CalendarMonth,
        Icons.Outlined.CalendarMonth
    )
}

private enum class OutputDisplayMode(@param:StringRes val labelRes: Int) {
    DAY(R.string.display_mode_day),
    WEEK(R.string.display_mode_week)
}

private enum class SearchDisplayMode(@param:StringRes val labelRes: Int) {
    CALENDAR(R.string.search_display_calendar),
    LIST(R.string.search_display_list)
}

private enum class TutorialHintKind {
    SEMESTER_SWITCH,
    EXAM_BUTTON_FIRST_VISIT,
    EXAM_LABEL_CREATED,
    LESSON_LONG_PRESS,
    AB_MULTI_DAY_DRAG,
    AB_CUSTOM_LONG_PRESS
}

private const val TUTORIAL_PREFS_NAME = "tutorial_hints"
private const val KEY_SEMESTER_SWITCH_HINT_SHOWN = "semester_switch_hint_shown"
private const val KEY_EXAM_BUTTON_HINT_SHOWN = "exam_button_hint_shown"
private const val KEY_EXAM_LABEL_HINT_PENDING = "exam_label_hint_pending"
private const val KEY_EXAM_LABEL_HINT_SHOWN = "exam_label_hint_shown"
private const val KEY_LESSON_LONG_PRESS_HINT_SHOWN = "lesson_long_press_hint_shown"
private const val KEY_AB_MULTI_DAY_DRAG_HINT_SHOWN = "ab_multi_day_drag_hint_shown"
private const val KEY_AB_CUSTOM_LONG_PRESS_HINT_SHOWN = "ab_custom_long_press_hint_shown"
private const val TUTORIAL_HINT_DURATION_MS = 8_000L


private data class LessonChangeEditorState(
    val date: LocalDate,
    val slotIndex: Int,
    val originalLesson: ResolvedLesson,
    val currentLesson: ResolvedLesson,
    val existingChangedLesson: ChangedLessonEntity?
)

private data class LessonMoveTargetItem(
    val title: String,
    val fromDate: LocalDate,
    val fromHour: Int,
    val fromMinute: Int
)

private data class PendingLessonMoveDialogState(
    val targetDate: LocalDate,
    val targetTime: LocalTime,
    val tasks: List<TaskEntity>,
    val plans: List<PlanEntity>,
    val items: List<LessonMoveTargetItem>
)

private data class LessonSearchResult(
    val date: LocalDate,
    val slot: ClassSlot,
    val lesson: ResolvedLesson,
    val isChanged: Boolean
)

private data class TaskPlanSearchListEntry(
    val dueDate: LocalDate,
    val dueHour: Int,
    val dueMinute: Int,
    val task: TaskEntity? = null,
    val plan: PlanEntity? = null
) {
    val key: String
        get() = task?.let { "task-${it.id}" } ?: "plan-${plan?.id}"

    val isCompleted: Boolean
        get() = task?.isCompleted ?: plan?.isCompleted ?: false
}

private val LegacyTaskBadgeRed = Color(0xFFBA1A1A)
private val LegacyTaskBadgeContainer = Color(0xFF93000A)
private val LegacyTaskBadgeOnContainer = Color(0xFFFFDAD6)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NittcSchedulerApp(viewModel: SchedulerViewModel, openTransferRequest: Long = 0L, resumeRequest: Long = 0L) {
    val realState by viewModel.uiState.collectAsState()
    // 年度切り替えシミュレーション中は、所属・進路の記録だけを仮想的な値に置き換えて通常の画面へ渡す。
    val state = rememberDisplayedUiState(realState)
    val simulation = NittcYearSimulationSession.activeState
    var startOnTimetable by rememberSaveable { mutableStateOf(false) }
    var showInitialSktjfImport by rememberSaveable { mutableStateOf(false) }
    var skipAutomaticUntilResume by remember { mutableStateOf(false) }
    var unsetDialogTerm by remember { mutableStateOf<SchoolTermRef?>(null) }
    val rootContext = LocalContext.current
    val rootScope = rememberCoroutineScope()
    LaunchedEffect(resumeRequest) { skipAutomaticUntilResume = false }
    if (!state.initialized || state.settings == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator()
        }
        return
    }
    state.settings?.pendingLegacyTimetableYear?.let { academicYear ->
        val legacyLessons = remember(state.lessons, academicYear) {
            state.lessons.values.filter { lesson ->
                lesson.academicYear == academicYear && lesson.timetableTerm == TimetableTerm.FIRST
            }
        }
        LegacyTimetableMigrationDialog(
            academicYear = academicYear,
            lessons = legacyLessons,
            periodsPerDay = state.settings?.periodsPerDay ?: 4,
            onSelect = viewModel::assignLegacyTimetableTo
        )
        return
    }
    // 新規利用者は学校の選択から始まる初期設定だけを表示し、所属ダイアログや自動更新を重ねない。
    if (InternalFeatureFlags.INITIAL_SETUP && state.settings?.initialSetupCompleted == false) {
        InitialSetupScreen(viewModel, state, onFinished = {
            startOnTimetable = true
            skipAutomaticUntilResume = true
        })
        return
    }
    // 初期設定済みの既存利用者や、利用モードを含まないバックアップから復元した場合だけ所属を尋ねる。
    if (realState.usageMode?.mode == null) {
        NittcConfigurationDialog(realState.usageMode, realState.nittcProfiles, rememberCurrentDate(),
            onSave = { expectedMode, expectedProfiles, mode, profiles ->
                // Set before committing: the mode flow can remove this dialog as soon as Room commits.
                showInitialSktjfImport = mode == jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC
                val saved = viewModel.saveNittcAffiliations(expectedMode, expectedProfiles, mode, profiles)
                if (!saved) showInitialSktjfImport = false
                saved
            }, onDismiss = {}, required = true)
        return
    }
    LaunchedEffect(realState.usageMode?.mode) {
        if (realState.usageMode?.mode != jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC.name)
            showInitialSktjfImport = false
    }
    // 休業期間の更新確認は実際の所属で行い、シミュレーションの状態を通信に使わない。
    if (realState.usageMode?.mode == jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC.name) {
        SchoolVacationUpdateNotice(viewModel, resumeRequest)
    }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalAbTimetableEnabled provides (state.settings?.enableAbTimetable != false),
        LocalTimetableUnset provides TimetableUnsetDisplay(
            configured = remember(state.lessons, state.sktjfExtraLessons, state.sktjfSelectionGroups, state.sktjfSourceStates) {
                configuredTimetableTerms(state.lessons.values, buildList {
                    // 配信を適用済みの学期は、授業がない日でも設定済みとして扱う。
                    state.sktjfSourceStates.forEach { source ->
                        timetableTermFromSktjfCode(source.term)?.let { add(SchoolTermRef(source.academicYear, it)) }
                    }
                    state.sktjfExtraLessons.forEach { extra ->
                        timetableTermFromSktjfCode(extra.term)?.let { add(SchoolTermRef(extra.academicYear, it)) }
                    }
                    state.sktjfSelectionGroups.filter { it.selectedLessonId != null }.forEach { group ->
                        timetableTermFromSktjfCode(group.term)?.let { add(SchoolTermRef(group.academicYear, it)) }
                    }
                })
            },
            current = currentSchoolTerm(state.settings, rememberCurrentDate()),
            semesters = state.settings?.enableSemesterTimetables == true,
            month = state.settings?.secondTermStartMonth ?: 10,
            day = state.settings?.secondTermStartDay ?: 1,
            onOpenTerm = { term -> unsetDialogTerm = term }
        )
    ) {
        NittcYearSimulationFrame(simulation) {
            NittcSchedulerContent(viewModel, startOnTimetable, openTransferRequest)
        }
        if (simulation == null && showInitialSktjfImport && realState.usageMode?.mode == jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC.name) SktjfImportDialog(
            mode = realState.usageMode, profiles = realState.nittcProfiles,
            defaultYear = currentSchoolTerm(state.settings).academicYear,
            defaultTerm = currentSchoolTerm(state.settings).sktjfCode,
            semestersEnabled = state.settings?.enableSemesterTimetables ?: true,
            discover = viewModel::discoverSktjf, fetch = viewModel::fetchSktjf, listTerms = viewModel::listSktjfTerms,
            preview = viewModel::previewSktjf, apply = viewModel::applySktjf,
            previewTimed = viewModel::previewTimedSktjf,
            previewSelections = viewModel::previewSelectionSktjf,
            onApplied = {
                rootScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            jp.linkserver.nittcsc.reminder.NotificationScheduleCoordinator.refresh(rootContext)
                            jp.linkserver.nittcsc.widget.WidgetUpdater.updateAll(rootContext)
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (_: Exception) { }
                }
            },
            onDismiss = { showInitialSktjfImport = false; skipAutomaticUntilResume = true }
        )
        // 操作パネルを開いている間は、パネルの上に進路確認などを重ねない（閉じると確認し直す）。
        if (simulation != null) { if (!NittcYearSimulationSession.panelOpen) key(NittcYearSimulationSession.runId) {
            // 通常と同じ自動確認を、仮想的な配信状況・案内の記録・保存先で動かす。時間割の取得や適用は行わない。
            val session = NittcYearSimulationSession
            val semestersEnabled = state.settings?.enableSemesterTimetables != false
            SktjfAutomaticUpdatePrompt(
                viewModel = viewModel, mode = state.usageMode, profiles = state.nittcProfiles,
                transitions = state.nittcYearTransitions, settings = state.settings, resumeRequest = resumeRequest,
                onApplied = {}, noticePreferences = session.preferences,
                checkUpdates = { year, term, _ -> session.check(year, term, semestersEnabled) },
                previewUpdate = { jp.linkserver.nittcsc.sktjf.SktjfPreviewResult.Blocked },
                applyUpdate = { _, _, _ -> jp.linkserver.nittcsc.sktjf.SktjfApplyResult.Blocked },
                previewTimedUpdate = { null },
                recordOutcome = session::record, completeOutcome = session::complete,
                refreshKey = session.checkRequest
            )
        } } else if (!NittcYearSimulationSession.panelOpen && !showInitialSktjfImport && !skipAutomaticUntilResume) SktjfAutomaticUpdatePrompt(
            viewModel = viewModel, mode = state.usageMode, profiles = state.nittcProfiles,
            transitions = state.nittcYearTransitions, settings = state.settings, resumeRequest = resumeRequest,
            onApplied = {
                rootScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            jp.linkserver.nittcsc.reminder.NotificationScheduleCoordinator.refresh(rootContext)
                            jp.linkserver.nittcsc.widget.WidgetUpdater.updateAll(rootContext)
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (_: Exception) { }
                }
            }
        )
        unsetDialogTerm?.let { term ->
            val semesters = state.settings?.enableSemesterTimetables == true
            val nittc = state.usageMode?.mode == jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC.name
            val firstConfigured = LocalTimetableUnset.current.configured?.contains(SchoolTermRef(term.academicYear, TimetableTerm.FIRST)) == true
            AlertDialog(
                onDismissRequest = { unsetDialogTerm = null },
                title = { Text(stringResource(when {
                    !semesters -> R.string.dialog_timetable_unset_title
                    term.term == TimetableTerm.SECOND -> R.string.dialog_second_term_unset_title
                    else -> R.string.dialog_first_term_unset_title
                })) },
                text = { Text(stringResource(when {
                    nittc -> R.string.dialog_timetable_unset_sktjf_message
                    semesters && term.term == TimetableTerm.SECOND && firstConfigured -> R.string.dialog_second_term_unset_message
                    else -> R.string.dialog_timetable_unset_message
                })) },
                confirmButton = {
                    TextButton(onClick = { unsetDialogTerm = null }) {
                        Text(stringResource(R.string.btn_close))
                    }
                }
            )
        }
    }
}

/**
 * 年度・学期ごとの時間割未設定表示。前期の設定状況には依存せず、終了済みの学期には表示しない。
 * 初期値は設定済みとみなし、表示を出さない。
 */
private data class TimetableUnsetDisplay(
    val configured: Set<SchoolTermRef>? = null,
    val current: SchoolTermRef = SchoolTermRef(0, TimetableTerm.FIRST),
    val semesters: Boolean = true,
    val month: Int = 10,
    val day: Int = 1,
    val onOpenTerm: (SchoolTermRef) -> Unit = {}
) {
    fun termAt(date: LocalDate): SchoolTermRef = schoolTermForDate(date, semesters, month, day)

    fun applies(date: LocalDate): Boolean =
        configured != null && timetableTermNeedsSetup(termAt(date), current, configured)

    fun onOpen(date: LocalDate) = onOpenTerm(termAt(date))
}

private val LocalTimetableUnset = staticCompositionLocalOf { TimetableUnsetDisplay() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NittcSchedulerContent(viewModel: SchedulerViewModel, startOnTimetable: Boolean, openTransferRequest: Long) {
    val rawUiState by viewModel.uiState.collectAsState()
    val uiState = rememberDisplayedUiState(rawUiState)
    val simulatingYear = NittcYearSimulationSession.activeState != null
    val affiliationActions = rememberNittcAffiliationActions(viewModel)
    val context = LocalContext.current
    val resources = LocalResources.current
    val currentDate = rememberCurrentDate()
    LaunchedEffect(uiState.initialized, currentDate) {
        if (!uiState.initialized) return@LaunchedEffect
        viewModel.refreshAcademicYear()
    }
    val tutorialPreferences = remember(context) {
        context.getSharedPreferences(TUTORIAL_PREFS_NAME, Context.MODE_PRIVATE)
    }
    var activeTutorialHint by remember { mutableStateOf<TutorialHintKind?>(null) }
    var pendingExamLabelHint by remember {
        mutableStateOf(tutorialPreferences.getBoolean(KEY_EXAM_LABEL_HINT_PENDING, false))
    }
    var pendingExamLabelHintForTesting by rememberSaveable { mutableStateOf(false) }
    var tutorialFirstTimeCheckDisabledForTesting by rememberSaveable { mutableStateOf(false) }
    var semesterSwitchHintShownForCurrentVisit by rememberSaveable { mutableStateOf(false) }
    var examButtonHintShownForCurrentVisit by rememberSaveable { mutableStateOf(false) }
    var lessonLongPressHintShownForCurrentVisit by rememberSaveable { mutableStateOf(false) }
    var abMultiDayDragHintShownForCurrentVisit by rememberSaveable { mutableStateOf(false) }
    var abCustomLongPressHintShownForCurrentVisit by rememberSaveable { mutableStateOf(false) }
    var lessonDayTutorialEligible by remember { mutableStateOf(false) }
    val naturalLanguageInferenceEngine = remember { VlmInferenceEngine(context) }
    DisposableEffect(naturalLanguageInferenceEngine) {
        onDispose { naturalLanguageInferenceEngine.cancelInference() }
    }
    var selectedTab by rememberSaveable { mutableStateOf(if (startOnTimetable) AppTab.Timetable else AppTab.Output) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showSpecialTimetableSettings by rememberSaveable { mutableStateOf(false) }
    var timetableSettingsPage by rememberSaveable { mutableStateOf<TimetableSettingsPage?>(null) }
    var showSync by rememberSaveable { mutableStateOf(false) }
    var showSyncDiscovery by rememberSaveable { mutableStateOf(false) }
    var showNearbySync by rememberSaveable { mutableStateOf(false) }
    var showNearbyPermissionRationale by rememberSaveable { mutableStateOf(false) }
    var pendingNearbyPerms by remember { mutableStateOf<Array<String>>(emptyArray()) }
    var showVlmImport by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    val transferModel: jp.linkserver.nittcsc.update.UpdateDownloadViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val transferSelection by transferModel.selection.collectAsState()
    val updateTransferState by transferModel.state.collectAsState()
    val availableUpdate = uiState.appUpdate.availableUpdate ?: transferSelection
    var showUpdateOverview by rememberSaveable { mutableStateOf(false) }
    var showUpdatePrompt by rememberSaveable { mutableStateOf(false) }
    var showOssLicenses by rememberSaveable { mutableStateOf(false) }
    var showLessonSearch by rememberSaveable { mutableStateOf(false) }
    var showQrShare by rememberSaveable { mutableStateOf(false) }
    var requestedOutputDayEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var requestedOutputSlotIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var showTaskPlanCalendar by rememberSaveable { mutableStateOf(false) }
    var showExamTimetablePeriods by rememberSaveable { mutableStateOf(false) }
    var showSktjfImport by rememberSaveable { mutableStateOf(false) }
    var selectedExamPeriodStartEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    // 時間割からの直接遷移では、表示中の日付の年度を使い、戻る先も時間割にする。
    var examTimetableSourceDateEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    fun closeExamTimetableEditor() {
        selectedExamPeriodStartEpochDay = null
        if (examTimetableSourceDateEpochDay != null) {
            showExamTimetablePeriods = false
            examTimetableSourceDateEpochDay = null
        }
    }
    fun closeExamTimetablePeriods() {
        showExamTimetablePeriods = false
        examTimetableSourceDateEpochDay = null
    }
    var showTaskEditor by rememberSaveable { mutableStateOf(false) }
    var editingTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var focusedTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showPlanEditor by rememberSaveable { mutableStateOf(false) }
    var editingPlanId by rememberSaveable { mutableStateOf<Long?>(null) }
    var focusedPlanId by rememberSaveable { mutableStateOf<Long?>(null) }
    var prefillExtraLessonId by rememberSaveable { mutableStateOf<String?>(null) }
    var prefillLessonId by rememberSaveable { mutableStateOf<Long?>(null) }
    var prefillSubject by rememberSaveable { mutableStateOf("") }
    var prefillTeacher by rememberSaveable { mutableStateOf("") }
    var prefillDueDateEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var prefillDueHour by rememberSaveable { mutableStateOf<Int?>(null) }
    var prefillDueMinute by rememberSaveable { mutableStateOf<Int?>(null) }
    var prefillFromExamSlot by rememberSaveable { mutableStateOf(false) }
    var showNaturalLanguageTaskAddDialog by rememberSaveable { mutableStateOf(false) }
    var naturalLanguageTaskDraft by remember { mutableStateOf<TaskEntity?>(null) }
    var transientTabOrigin by rememberSaveable { mutableStateOf<AppTab?>(null) }
    var transientTabTarget by rememberSaveable { mutableStateOf<AppTab?>(null) }
    var unifiedTaskPlanSelectedTabIndex by rememberSaveable { mutableStateOf(0) }
    var lessonChangeEditor by remember { mutableStateOf<LessonChangeEditorState?>(null) }
    var pendingLessonMoveDialog by remember { mutableStateOf<PendingLessonMoveDialogState?>(null) }

    fun applyHolidaySpecialLabel(date: LocalDate, label: HolidaySpecialLabel?) {
        val alreadyHasExamLabel = uiState.dayTypeEntities.values.any { entity ->
            entity.holidaySpecialLabel?.usesExamTimetable == true
        }
        if (
            label?.usesExamTimetable == true && uiState.settings?.enableExamTimetable == true &&
            !pendingExamLabelHint &&
            if (tutorialFirstTimeCheckDisabledForTesting) {
                true
            } else {
                !alreadyHasExamLabel &&
                    !tutorialPreferences.getBoolean(KEY_EXAM_LABEL_HINT_SHOWN, false)
            }
        ) {
            if (!tutorialFirstTimeCheckDisabledForTesting) {
                tutorialPreferences.edit()
                    .putBoolean(KEY_EXAM_LABEL_HINT_PENDING, true)
                    .apply()
            }
            pendingExamLabelHint = true
            pendingExamLabelHintForTesting = tutorialFirstTimeCheckDisabledForTesting
        }
        viewModel.updateHolidaySpecialLabel(date, label)
    }

    val semesterTimetablesEnabled = uiState.settings?.enableSemesterTimetables == true
    val activeAcademicYear = uiState.settings?.activeAcademicYear
        ?.takeIf { it > 0 }
        ?: academicYearForDate(LocalDate.now())
    val preparedNextAcademicYear = uiState.preparedNextAcademicYear()
    var selectedTimetableAcademicYear by rememberSaveable(
        semesterTimetablesEnabled,
        activeAcademicYear,
        preparedNextAcademicYear
    ) {
        mutableIntStateOf(activeAcademicYear)
    }
    var selectedTimetableTerm by rememberSaveable(
        semesterTimetablesEnabled,
        activeAcademicYear,
        preparedNextAcademicYear,
        uiState.settings?.secondTermStartMonth,
        uiState.settings?.secondTermStartDay
    ) {
        mutableStateOf(timetableTermForDate(
            currentDate, semesterTimetablesEnabled,
            uiState.settings?.secondTermStartMonth ?: 10,
            uiState.settings?.secondTermStartDay ?: 1
        ))
    }
    val firstTermLabel = stringResource(R.string.label_first_term)
    val secondTermLabel = stringResource(R.string.label_second_term)
    val timetableLabel = stringResource(R.string.btn_timetable)
    val preparedAcademicYearLabel = preparedNextAcademicYear?.let { academicYear ->
        if (semesterTimetablesEnabled) {
            stringResource(R.string.label_next_academic_year_first_term, academicYear)
        } else {
            stringResource(R.string.label_academic_year, academicYear)
        }
    }
    val timetableTargets = remember(
        activeAcademicYear,
        semesterTimetablesEnabled,
        preparedNextAcademicYear,
        firstTermLabel,
        secondTermLabel,
        timetableLabel,
        preparedAcademicYearLabel
    ) {
        buildList {
            add(
                TimetableEditTarget(
                    academicYear = activeAcademicYear,
                    timetableTerm = TimetableTerm.FIRST,
                    label = if (semesterTimetablesEnabled) firstTermLabel else timetableLabel
                )
            )
            if (semesterTimetablesEnabled) {
                add(
                    TimetableEditTarget(
                        academicYear = activeAcademicYear,
                        timetableTerm = TimetableTerm.SECOND,
                        label = secondTermLabel
                    )
                )
            }
            if (preparedNextAcademicYear != null && preparedAcademicYearLabel != null) {
                add(
                    TimetableEditTarget(
                        academicYear = preparedNextAcademicYear,
                        timetableTerm = TimetableTerm.FIRST,
                        label = preparedAcademicYearLabel
                    )
                )
            }
        }
    }
    // 選択中の対象がなくなった場合は、一覧の先頭（前期）ではなく現在の学期へ戻す。
    val currentTimetableTerm = currentSchoolTerm(uiState.settings, currentDate)
    val selectedTimetableTargetIndex = timetableTargets.indexOfFirst { target ->
        target.academicYear == selectedTimetableAcademicYear &&
            target.timetableTerm == selectedTimetableTerm
    }.takeIf { it >= 0 } ?: timetableTargets.indexOfFirst { target ->
        target.academicYear == currentTimetableTerm.academicYear && target.timetableTerm == currentTimetableTerm.term
    }.takeIf { it >= 0 } ?: timetableTargets.indexOfFirst { it.academicYear == activeAcademicYear }.coerceAtLeast(0)
    val selectedTimetableTarget = timetableTargets[selectedTimetableTargetIndex]

    LaunchedEffect(
        selectedTab,
        uiState.settings,
        pendingExamLabelHint,
        pendingExamLabelHintForTesting,
        lessonDayTutorialEligible,
        activeTutorialHint,
        tutorialFirstTimeCheckDisabledForTesting,
        showSettings
    ) {
        if (
            activeTutorialHint == TutorialHintKind.SEMESTER_SWITCH &&
            (selectedTab != AppTab.Timetable || uiState.settings?.enableSemesterTimetables != true)
        ) {
            activeTutorialHint = null
        }
        if (
            activeTutorialHint == TutorialHintKind.EXAM_BUTTON_FIRST_VISIT &&
            selectedTab != AppTab.Timetable
        ) {
            activeTutorialHint = null
        }
        if (
            activeTutorialHint == TutorialHintKind.LESSON_LONG_PRESS &&
            selectedTab != AppTab.Output
        ) {
            activeTutorialHint = null
        }
        if (
            (activeTutorialHint == TutorialHintKind.AB_MULTI_DAY_DRAG ||
                activeTutorialHint == TutorialHintKind.AB_CUSTOM_LONG_PRESS) &&
            selectedTab != AppTab.AbTable
        ) {
            activeTutorialHint = null
        }
        if (selectedTab != AppTab.Output) {
            lessonDayTutorialEligible = false
        }
        if (selectedTab != AppTab.Timetable) {
            semesterSwitchHintShownForCurrentVisit = false
            examButtonHintShownForCurrentVisit = false
        }
        if (selectedTab != AppTab.Output || !lessonDayTutorialEligible) {
            lessonLongPressHintShownForCurrentVisit = false
        }
        if (selectedTab != AppTab.AbTable) {
            abMultiDayDragHintShownForCurrentVisit = false
            abCustomLongPressHintShownForCurrentVisit = false
        }
        if (showSettings) {
            activeTutorialHint = null
            return@LaunchedEffect
        }
        if (activeTutorialHint != null) return@LaunchedEffect

        when {
            uiState.settings?.enableExamTimetable == true && pendingExamLabelHint && selectedTab != AppTab.AbTable -> {
                if (!pendingExamLabelHintForTesting) {
                    tutorialPreferences.edit()
                        .putBoolean(KEY_EXAM_LABEL_HINT_PENDING, false)
                        .putBoolean(KEY_EXAM_LABEL_HINT_SHOWN, true)
                        .also { editor ->
                            if (selectedTab == AppTab.Timetable) {
                                editor.putBoolean(KEY_EXAM_BUTTON_HINT_SHOWN, true)
                            }
                        }
                        .apply()
                }
                pendingExamLabelHint = false
                pendingExamLabelHintForTesting = false
                if (selectedTab == AppTab.Timetable) {
                    examButtonHintShownForCurrentVisit = true
                }
                activeTutorialHint = TutorialHintKind.EXAM_LABEL_CREATED
            }
            selectedTab == AppTab.AbTable &&
                if (tutorialFirstTimeCheckDisabledForTesting) {
                    !abMultiDayDragHintShownForCurrentVisit
                } else {
                    !tutorialPreferences.getBoolean(KEY_AB_MULTI_DAY_DRAG_HINT_SHOWN, false)
                } -> {
                if (!tutorialFirstTimeCheckDisabledForTesting) {
                    tutorialPreferences.edit()
                        .putBoolean(KEY_AB_MULTI_DAY_DRAG_HINT_SHOWN, true)
                        .apply()
                }
                abMultiDayDragHintShownForCurrentVisit = true
                activeTutorialHint = TutorialHintKind.AB_MULTI_DAY_DRAG
            }
            selectedTab == AppTab.AbTable &&
                if (tutorialFirstTimeCheckDisabledForTesting) {
                    !abCustomLongPressHintShownForCurrentVisit
                } else {
                    !tutorialPreferences.getBoolean(KEY_AB_CUSTOM_LONG_PRESS_HINT_SHOWN, false)
                } -> {
                if (!tutorialFirstTimeCheckDisabledForTesting) {
                    tutorialPreferences.edit()
                        .putBoolean(KEY_AB_CUSTOM_LONG_PRESS_HINT_SHOWN, true)
                        .apply()
                }
                abCustomLongPressHintShownForCurrentVisit = true
                activeTutorialHint = TutorialHintKind.AB_CUSTOM_LONG_PRESS
            }
            selectedTab == AppTab.Timetable &&
                uiState.settings?.enableSemesterTimetables == true &&
                if (tutorialFirstTimeCheckDisabledForTesting) {
                    !semesterSwitchHintShownForCurrentVisit
                } else {
                    !tutorialPreferences.getBoolean(KEY_SEMESTER_SWITCH_HINT_SHOWN, false)
                } -> {
                if (!tutorialFirstTimeCheckDisabledForTesting) {
                    tutorialPreferences.edit()
                        .putBoolean(KEY_SEMESTER_SWITCH_HINT_SHOWN, true)
                        .apply()
                }
                semesterSwitchHintShownForCurrentVisit = true
                activeTutorialHint = TutorialHintKind.SEMESTER_SWITCH
            }
            selectedTab == AppTab.Timetable &&
                uiState.settings?.enableExamTimetable == true &&
                if (tutorialFirstTimeCheckDisabledForTesting) {
                    !examButtonHintShownForCurrentVisit
                } else {
                    !tutorialPreferences.getBoolean(KEY_EXAM_BUTTON_HINT_SHOWN, false)
                } -> {
                if (!tutorialFirstTimeCheckDisabledForTesting) {
                    tutorialPreferences.edit()
                        .putBoolean(KEY_EXAM_BUTTON_HINT_SHOWN, true)
                        .apply()
                }
                examButtonHintShownForCurrentVisit = true
                activeTutorialHint = TutorialHintKind.EXAM_BUTTON_FIRST_VISIT
            }
            selectedTab == AppTab.Output &&
                lessonDayTutorialEligible &&
                if (tutorialFirstTimeCheckDisabledForTesting) {
                    !lessonLongPressHintShownForCurrentVisit
                } else {
                    !tutorialPreferences.getBoolean(KEY_LESSON_LONG_PRESS_HINT_SHOWN, false)
                } -> {
                if (!tutorialFirstTimeCheckDisabledForTesting) {
                    tutorialPreferences.edit()
                        .putBoolean(KEY_LESSON_LONG_PRESS_HINT_SHOWN, true)
                        .apply()
                }
                lessonLongPressHintShownForCurrentVisit = true
                activeTutorialHint = TutorialHintKind.LESSON_LONG_PRESS
            }
        }
    }

    LaunchedEffect(activeTutorialHint) {
        if (activeTutorialHint == null) return@LaunchedEffect
        delay(TUTORIAL_HINT_DURATION_MS)
        activeTutorialHint = null
    }

    fun clearLessonTaskPrefill() {
        prefillExtraLessonId = null
        prefillLessonId = null
        prefillSubject = ""
        prefillTeacher = ""
        prefillDueDateEpochDay = null
        prefillDueHour = null
        prefillDueMinute = null
        prefillFromExamSlot = false
    }

    fun navigateToTabFromAction(target: AppTab) {
        val unifyTaskPlanView = uiState.settings?.unifyTaskPlanView == true
        if (unifyTaskPlanView) {
            unifiedTaskPlanSelectedTabIndex = when (target) {
                AppTab.Plans -> 1
                AppTab.Tasks -> 0
                else -> unifiedTaskPlanSelectedTabIndex
            }
        }
        val resolvedTarget = if (unifyTaskPlanView && target == AppTab.Plans) {
            AppTab.Tasks
        } else {
            target
        }
        if (selectedTab != resolvedTarget) {
            transientTabOrigin = selectedTab
            transientTabTarget = resolvedTarget
            selectedTab = resolvedTarget
        }
    }

    fun clearTransientTabNavigation() {
        transientTabOrigin = null
        transientTabTarget = null
    }

    fun openUpdateOverview() {
        showUpdatePrompt = false
        viewModel.hideUpdateBanner()
        showOssLicenses = false
        showAbout = false
        showSettings = false
        showSpecialTimetableSettings = false
        timetableSettingsPage = null
        showUpdateOverview = true
    }

    BackHandler(enabled = showOssLicenses) { showOssLicenses = false }
    BackHandler(enabled = showUpdateOverview) { showUpdateOverview = false }
    BackHandler(enabled = showNearbySync) { showNearbySync = false }

    // スタンバイ広告中に相手から接続要求が来たら自動的に Nearby 画面へ遷移
    val nearbyPhase by viewModel.nearbyState.collectAsState()
    LaunchedEffect(nearbyPhase.phase) {
        if (nearbyPhase.phase == NearbyPhase.AUTH_CONFIRM && !showNearbySync) {
            showNearbySync = true
        }
    }
    BackHandler(enabled = showSyncDiscovery) { showSyncDiscovery = false }
    BackHandler(enabled = showSync && !showSyncDiscovery && !showNearbySync) {
        showSync = false
    }
    BackHandler(enabled = showAbout && !showOssLicenses) {
        showAbout = false
        showSettings = true
    }
    BackHandler(enabled = showSettings && timetableSettingsPage != null && !showAbout && !showOssLicenses) {
        timetableSettingsPage = null
    }
    BackHandler(enabled = showSettings && timetableSettingsPage == null && !showSpecialTimetableSettings && !showAbout && !showOssLicenses) {
        showSettings = false
    }
    BackHandler(enabled = showSpecialTimetableSettings && !showNearbySync && !showUpdateOverview) {
        showSpecialTimetableSettings = false
    }
    BackHandler(enabled = showVlmImport) { showVlmImport = false }
    BackHandler(enabled = showLessonSearch) { showLessonSearch = false }
    BackHandler(enabled = showTaskPlanCalendar) { showTaskPlanCalendar = false }
    BackHandler(enabled = selectedExamPeriodStartEpochDay != null) {
        closeExamTimetableEditor()
    }
    BackHandler(enabled = showExamTimetablePeriods && selectedExamPeriodStartEpochDay == null) {
        closeExamTimetablePeriods()
    }
    BackHandler(enabled = transientTabOrigin != null && transientTabTarget == selectedTab) {
        selectedTab = transientTabOrigin ?: selectedTab
        transientTabOrigin = null
        transientTabTarget = null
        focusedTaskId = null
        focusedPlanId = null
    }
    BackHandler(enabled = showTaskEditor) {
        showTaskEditor = false
        editingTaskId = null
        clearLessonTaskPrefill()
        naturalLanguageTaskDraft = null
    }
    BackHandler(enabled = showPlanEditor) {
        showPlanEditor = false
        editingPlanId = null
        clearLessonTaskPrefill()
        naturalLanguageTaskDraft = null
    }
    BackHandler(enabled = lessonChangeEditor != null) {
        lessonChangeEditor = null
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val appScope = rememberCoroutineScope()
    val currentClassSlots = remember(uiState.settings) { uiState.settings.toClassSlots() }
    var pendingTaskCalendarSync by remember { mutableStateOf<TaskEntity?>(null) }
    var pendingPlanCalendarSync by remember { mutableStateOf<PlanEntity?>(null) }
    var pendingToggleAddTasksToCalendar by remember { mutableStateOf<Boolean?>(null) }
    var pendingToggleSyncLessonsToCalendar by remember { mutableStateOf<Boolean?>(null) }
    var pendingEnableLessonCalendarSyncRange by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }
    var pendingClearLessonCalendarEvents by rememberSaveable { mutableStateOf(false) }
    var pendingClearDeadlineCalendarEvents by rememberSaveable { mutableStateOf(false) }
    var pendingClearReminderCalendarEvents by rememberSaveable { mutableStateOf(false) }
    var showCalendarDeletePreviewDialog by rememberSaveable { mutableStateOf(false) }
    var previewClearLessonCalendarEvents by rememberSaveable { mutableStateOf(false) }
    var previewClearDeadlineCalendarEvents by rememberSaveable { mutableStateOf(false) }
    var previewClearReminderCalendarEvents by rememberSaveable { mutableStateOf(false) }
    var pendingManualCalendarSyncTab by rememberSaveable { mutableStateOf<AppTab?>(null) }
    var showTaskCalendarSyncDialog by rememberSaveable { mutableStateOf(false) }
    val msgTaskCalendarAutoDisabled = stringResource(R.string.msg_task_calendar_auto_disabled)
    val msgTaskCalendarSyncSkipped = stringResource(R.string.msg_task_calendar_sync_skipped)
    val msgCalendarDeletePermissionDenied = stringResource(R.string.msg_calendar_delete_permission_denied)

    LaunchedEffect(
        uiState.initialized,
        uiState.settings,
        uiState.lessonNotificationExclusions,
        uiState.lessons,
        uiState.sktjfExtraResolver,
        uiState.sktjfTimedSchedule,
        uiState.sktjfElectiveSchedule,
        uiState.dayTypeEntities,
        uiState.changedLessons,
        uiState.cancelledLessons,
        uiState.examDaySchedules,
        uiState.examLessons
    ) {
        if (uiState.initialized) {
            delay(300)
            jp.linkserver.nittcsc.widget.WidgetUpdater.updateAll(context)
        }
    }

    LaunchedEffect(
        uiState.initialized,
        uiState.settings,
        uiState.lessons,
        uiState.sktjfExtraResolver,
        uiState.sktjfTimedSchedule,
        uiState.sktjfElectiveSchedule,
        uiState.dayTypeEntities,
        uiState.changedLessons,
        uiState.cancelledLessons,
        uiState.examDaySchedules,
        uiState.examLessons
    ) {
        val settings = uiState.settings ?: return@LaunchedEffect
        if (!uiState.initialized || !hasCalendarPermission(context)) return@LaunchedEffect
        kotlinx.coroutines.delay(500)

        if (settings.syncLessonsToCalendar) {
            val start = settings.lessonCalendarSyncStart ?: settings.termStart
            val end = settings.lessonCalendarSyncEnd ?: settings.termEnd
            if (start <= end) {
                val lessons = try {
                    viewModel.generateLessons(ExportRange.Custom(start, end))
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    snackbarHostState.showSnackbar(resources.getString(R.string.msg_calendar_sync_failed))
                    return@LaunchedEffect
                }
                val result = withContext(Dispatchers.IO) {
                    CalendarExporter(context).sync(lessons)
                }
                if (result.addedCount == 0 && result.skippedCount > 0) {
                    snackbarHostState.showSnackbar(result.message)
                }
            }
        } else {
            val result = withContext(Dispatchers.IO) {
                CalendarExporter(context).clearSyncedLessons()
            }
            if (!result.isSuccess) {
                snackbarHostState.showSnackbar(resources.getString(
                    if (result.failure == jp.linkserver.nittcsc.logic.CalendarDeletionFailure.PERMISSION) {
                        R.string.msg_calendar_delete_permission_denied
                    } else {
                        R.string.calendar_delete_provider_failed
                    }
                ))
            }
        }
    }

    // POST_NOTIFICATIONS 権限をリクエスト（Android 13以上）
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            android.util.Log.d("NittcSchedulerApp", "通知権限が許可されました")
            appScope.launch {
                jp.linkserver.nittcsc.reminder.NotificationScheduleCoordinator.refresh(context)
            }
        } else {
            android.util.Log.w("NittcSchedulerApp", "通知権限が拒否されました")
        }
    }

    // Nearby Connections 権限をリクエスト（スタンバイ広告に必要）
    val nearbyStandbyPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            // 権限が付与されたらスタンバイ広告を開始
            viewModel.retryStandbyAdvertising()
        }
    }

    // 通知を利用する段階で要求し、初回設定直後の入力を遮らない。
    val needsNotifications = uiState.settings?.lessonStartNotificationEnabled == true ||
        uiState.tasks.isNotEmpty() || uiState.plans.isNotEmpty()
    LaunchedEffect(needsNotifications) {
        if (!needsNotifications) return@LaunchedEffect
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // アプリ起動時にNearby Connections権限を確認し、スタンバイ広告を確実に開始する
    LaunchedEffect(uiState.syncProfile != null) {
        if (uiState.syncProfile == null) return@LaunchedEffect
        val nearbyPerms = buildList {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val allGranted = nearbyPerms.all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) {
            // すでに権限がある場合はスタンバイ広告を再試行（起動時の失敗をリカバリ）
            viewModel.retryStandbyAdvertising()
        } else {
            // 未付与の場合は先に説明ダイアログを表示してからリクエスト
            pendingNearbyPerms = nearbyPerms.toTypedArray()
            showNearbyPermissionRationale = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { snackbarHostState.showSnackbar(it) }
    }

    LaunchedEffect(showSettings) {
        if (!showSettings) viewModel.checkForAppUpdates()
    }

    LaunchedEffect(openTransferRequest) { if(openTransferRequest > 0) openUpdateOverview() }
    if (showUpdatePrompt) {
        AppUpdatePrompt(uiState.appUpdate,{ appScope.launch { viewModel.checkForAppUpdatesManually() } },
            { openUpdateOverview() },{ tag -> viewModel.ignoreUpdateVersion(tag) },{ showUpdatePrompt=false })
    }

    // Nearby権限の使用目的説明ダイアログ
    if (showNearbyPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showNearbyPermissionRationale = false },
            title = { Text("近くの端末との同期について") },
            text = {
                Text(
                    "このアプリは近くの端末と直接通信してデータを同期する機能を備えています。\n\n" +
                    "この機能のために、Bluetooth・Wi-Fi・位置情報の権限が必要です。" +
                    "位置情報は近くのデバイスを検出するためにのみ使用され、現在地の取得や記録には使用しません。\n\n" +
                    "同期機能を使用しない場合は「スキップ」を選択してください。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showNearbyPermissionRationale = false
                    nearbyStandbyPermissionLauncher.launch(pendingNearbyPerms)
                }) {
                    Text("許可する")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNearbyPermissionRationale = false }) {
                    Text("スキップ")
                }
            }
        )
    }


    val msgNoTasksToSync = stringResource(R.string.msg_no_tasks_to_sync)

    fun previewClearAppCalendarEvents(
        clearLessons: Boolean,
        clearDeadlines: Boolean,
        clearReminders: Boolean
    ) {
        previewClearLessonCalendarEvents = clearLessons
        previewClearDeadlineCalendarEvents = clearDeadlines
        previewClearReminderCalendarEvents = clearReminders
        showCalendarDeletePreviewDialog = true
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.READ_CALENDAR] == true &&
            result[Manifest.permission.WRITE_CALENDAR] == true

        pendingManualCalendarSyncTab?.let { syncTab ->
            pendingManualCalendarSyncTab = null
            if (granted) {
                appScope.launch {
                    val (updatedTasks, updatedPlans, syncedCount) = withContext(Dispatchers.IO) {
                        val sync = TaskCalendarSync(context)
                        val changedTasks = mutableListOf<TaskEntity>()
                        val changedPlans = mutableListOf<PlanEntity>()
                        var successCount = 0
                        when (syncTab) {
                            AppTab.Tasks -> uiState.tasks.forEach { task ->
                                val syncedTask = sync.syncTask(task)
                                successCount++
                                if (task != syncedTask) {
                                    changedTasks += syncedTask
                                }
                            }
                            AppTab.Plans -> uiState.plans.forEach { plan ->
                                val syncedPlan = sync.syncPlan(plan)
                                successCount++
                                if (plan != syncedPlan) {
                                    changedPlans += syncedPlan
                                }
                            }
                            else -> Unit
                        }
                        Triple(changedTasks, changedPlans, successCount)
                    }
                    viewModel.saveTasksSilently(updatedTasks)
                    viewModel.savePlansSilently(updatedPlans)
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.msg_tasks_synced_to_calendar, syncedCount)
                    )
                }
            } else {
                appScope.launch { snackbarHostState.showSnackbar(msgTaskCalendarSyncSkipped) }
            }
        }

        pendingToggleAddTasksToCalendar?.let { enable ->
            pendingToggleAddTasksToCalendar = null
            if (enable && !granted) {
                viewModel.toggleAddTasksToCalendar(false)
                appScope.launch { snackbarHostState.showSnackbar(msgTaskCalendarAutoDisabled) }
            } else {
                viewModel.toggleAddTasksToCalendar(enable)
            }
        }

        pendingEnableLessonCalendarSyncRange?.let { (start, end) ->
            pendingEnableLessonCalendarSyncRange = null
            if (granted) {
                viewModel.enableSyncLessonsToCalendar(start, end)
            } else {
                appScope.launch { snackbarHostState.showSnackbar(msgTaskCalendarAutoDisabled) }
            }
        }

        if (pendingClearLessonCalendarEvents ||
            pendingClearDeadlineCalendarEvents ||
            pendingClearReminderCalendarEvents
        ) {
            val clearLessons = pendingClearLessonCalendarEvents
            val clearDeadlines = pendingClearDeadlineCalendarEvents
            val clearReminders = pendingClearReminderCalendarEvents
            pendingClearLessonCalendarEvents = false
            pendingClearDeadlineCalendarEvents = false
            pendingClearReminderCalendarEvents = false
            if (granted) {
                previewClearAppCalendarEvents(
                    clearLessons = clearLessons,
                    clearDeadlines = clearDeadlines,
                    clearReminders = clearReminders
                )
            } else {
                appScope.launch { snackbarHostState.showSnackbar(msgCalendarDeletePermissionDenied) }
            }
        }

        pendingToggleSyncLessonsToCalendar?.let { enable ->
            pendingToggleSyncLessonsToCalendar = null
            viewModel.toggleSyncLessonsToCalendar(enable && granted)
            if (enable && !granted) {
                appScope.launch { snackbarHostState.showSnackbar(msgTaskCalendarAutoDisabled) }
            }
        }

        pendingTaskCalendarSync?.let { pendingTask ->
            pendingTaskCalendarSync = null
            appScope.launch {
                val taskToSave = if (granted) {
                    withContext(Dispatchers.IO) {
                        TaskCalendarSync(context).syncTask(pendingTask)
                    }
                } else {
                    snackbarHostState.showSnackbar(msgTaskCalendarSyncSkipped)
                    pendingTask
                }
                viewModel.saveTaskDirect(taskToSave)
                TaskReminderWorker.syncTaskReminder(context, taskToSave)
            }
        }

        pendingPlanCalendarSync?.let { pendingPlan ->
            pendingPlanCalendarSync = null
            appScope.launch {
                val planToSave = if (granted) {
                    withContext(Dispatchers.IO) {
                        TaskCalendarSync(context).syncPlan(pendingPlan)
                    }
                } else {
                    snackbarHostState.showSnackbar(msgTaskCalendarSyncSkipped)
                    pendingPlan
                }
                viewModel.savePlanDirect(planToSave)
                PlanReminderWorker.syncPlanReminder(context, planToSave)
            }
        }
    }

    fun clearAppCalendarEvents(
        clearLessons: Boolean,
        clearDeadlines: Boolean,
        clearReminders: Boolean
    ) {
        if (hasCalendarPermission(context)) {
            previewClearAppCalendarEvents(
                clearLessons = clearLessons,
                clearDeadlines = clearDeadlines,
                clearReminders = clearReminders
            )
        } else {
            pendingClearLessonCalendarEvents = clearLessons
            pendingClearDeadlineCalendarEvents = clearDeadlines
            pendingClearReminderCalendarEvents = clearReminders
            calendarPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_CALENDAR,
                    Manifest.permission.WRITE_CALENDAR
                )
            )
        }
    }

    if (showCalendarDeletePreviewDialog) {
        CalendarDeletionDialog(
            clearLessons = previewClearLessonCalendarEvents,
            clearDeadlines = previewClearDeadlineCalendarEvents,
            clearReminders = previewClearReminderCalendarEvents,
            onDismiss = { showCalendarDeletePreviewDialog = false }
        )
    }

    suspend fun saveTaskWithIntegrations(task: TaskEntity, syncCalendar: Boolean): TaskEntity {
        val savedTask = viewModel.saveTaskDirect(task)
        val taskWithCalendar = if (syncCalendar && hasCalendarPermission(context)) {
            val syncedTask = withContext(Dispatchers.IO) {
                TaskCalendarSync(context).syncTask(savedTask)
            }
            if (syncedTask != savedTask) {
                viewModel.saveTaskDirect(syncedTask)
            } else {
                syncedTask
            }
        } else {
            savedTask
        }
        TaskReminderWorker.syncTaskReminder(context, taskWithCalendar)
        return taskWithCalendar
    }

    suspend fun savePlanWithIntegrations(plan: PlanEntity, syncCalendar: Boolean): PlanEntity {
        val savedPlan = viewModel.savePlanDirect(plan)
        val planWithCalendar = if (syncCalendar && hasCalendarPermission(context)) {
            val syncedPlan = withContext(Dispatchers.IO) {
                TaskCalendarSync(context).syncPlan(savedPlan)
            }
            if (syncedPlan != savedPlan) {
                viewModel.savePlanDirect(syncedPlan)
            } else {
                syncedPlan
            }
        } else {
            savedPlan
        }
        PlanReminderWorker.syncPlanReminder(context, planWithCalendar)
        return planWithCalendar
    }

    fun deleteTaskWithIntegrations(task: TaskEntity) {
        TaskReminderWorker.cancel(context, task.id)
        if (task.calendarEventId != null && hasCalendarPermission(context)) {
            appScope.launch(Dispatchers.IO) {
                TaskCalendarSync(context).deleteTaskEvent(task.calendarEventId)
            }
        }
        if (task.reminderCalendarEventId != null && hasCalendarPermission(context)) {
            appScope.launch(Dispatchers.IO) {
                TaskCalendarSync(context).deleteTaskEvent(task.reminderCalendarEventId)
            }
        }
        viewModel.deleteTask(task)
    }

    fun deletePlanWithIntegrations(plan: PlanEntity) {
        PlanReminderWorker.cancel(context, plan.id)
        if (plan.calendarEventId != null && hasCalendarPermission(context)) {
            appScope.launch(Dispatchers.IO) {
                TaskCalendarSync(context).deletePlanEvent(plan.calendarEventId)
            }
        }
        if (plan.reminderCalendarEventId != null && hasCalendarPermission(context)) {
            appScope.launch(Dispatchers.IO) {
                TaskCalendarSync(context).deletePlanEvent(plan.reminderCalendarEventId)
            }
        }
        viewModel.deletePlan(plan)
    }

    fun markTaskCompleteWithIntegrations(task: TaskEntity) {
        TaskReminderWorker.cancel(context, task.id)
        if (task.reminderCalendarEventId != null && hasCalendarPermission(context)) {
            appScope.launch(Dispatchers.IO) {
                TaskCalendarSync(context).deleteTaskEvent(task.reminderCalendarEventId)
            }
        }
        viewModel.markTaskAsComplete(task)
    }

    fun markPlanCompleteWithIntegrations(plan: PlanEntity) {
        PlanReminderWorker.cancel(context, plan.id)
        if (plan.reminderCalendarEventId != null && hasCalendarPermission(context)) {
            appScope.launch(Dispatchers.IO) {
                TaskCalendarSync(context).deletePlanEvent(plan.reminderCalendarEventId)
            }
        }
        viewModel.markPlanAsComplete(plan)
    }

    fun syncItemsToCalendarManually(tab: AppTab) {
        val hasItems = when (tab) {
            AppTab.Tasks -> uiState.tasks.isNotEmpty()
            AppTab.Plans -> uiState.plans.isNotEmpty()
            else -> false
        }

        if (!hasItems) {
            appScope.launch { snackbarHostState.showSnackbar(msgNoTasksToSync) }
            return
        }

        if (hasCalendarPermission(context)) {
            appScope.launch {
                val (updatedTasks, updatedPlans, syncedCount) = withContext(Dispatchers.IO) {
                    val sync = TaskCalendarSync(context)
                    val changedTasks = mutableListOf<TaskEntity>()
                    val changedPlans = mutableListOf<PlanEntity>()
                    var successCount = 0
                    when (tab) {
                        AppTab.Tasks -> uiState.tasks.forEach { task ->
                            val syncedTask = sync.syncTask(task)
                            successCount++
                            if (task != syncedTask) {
                                changedTasks += syncedTask
                            }
                        }
                        AppTab.Plans -> uiState.plans.forEach { plan ->
                            val syncedPlan = sync.syncPlan(plan)
                            successCount++
                            if (plan != syncedPlan) {
                                changedPlans += syncedPlan
                            }
                        }
                        else -> Unit
                    }
                    Triple(changedTasks, changedPlans, successCount)
                }
                viewModel.saveTasksSilently(updatedTasks)
                viewModel.savePlansSilently(updatedPlans)
                snackbarHostState.showSnackbar(
                    resources.getString(R.string.msg_tasks_synced_to_calendar, syncedCount)
                )
            }
        } else {
            pendingManualCalendarSyncTab = tab
            calendarPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_CALENDAR,
                    Manifest.permission.WRITE_CALENDAR
                )
            )
        }
    }

    fun resolveOriginalLesson(date: LocalDate, slot: Int): ResolvedLesson? {
        return viewModel.resolveBaseLessonForDate(
            date = date,
            slotIndex = slot,
            lessons = uiState.lessons,
            dayTypeMap = uiState.dayTypeMap,
            dayTypeEntities = uiState.dayTypeEntities,
            semesterTimetablesEnabled = uiState.settings?.enableSemesterTimetables == true,
            secondTermStartMonth = uiState.settings?.secondTermStartMonth ?: 10,
            secondTermStartDay = uiState.settings?.secondTermStartDay ?: 1,
            timedSchedule = uiState.sktjfTimedSchedule,
            electiveSchedule = uiState.sktjfElectiveSchedule
        )
    }

    fun resolveDisplayedLesson(date: LocalDate, slot: Int): ResolvedLesson? {
        return viewModel.resolveLessonForDate(
            date = date,
            slotIndex = slot,
            lessons = uiState.lessons,
            dayTypeMap = uiState.dayTypeMap,
            dayTypeEntities = uiState.dayTypeEntities,
            changedLessons = uiState.changedLessons,
            semesterTimetablesEnabled = uiState.settings?.enableSemesterTimetables == true,
            secondTermStartMonth = uiState.settings?.secondTermStartMonth ?: 10,
            secondTermStartDay = uiState.settings?.secondTermStartDay ?: 1,
            timedSchedule = uiState.sktjfTimedSchedule,
            electiveSchedule = uiState.sktjfElectiveSchedule
        )
    }

    fun openLessonChangeEditor(date: LocalDate, slotIndex: Int) {
        val originalLesson = resolveOriginalLesson(date, slotIndex) ?: ResolvedLesson(
            subject = resources.getString(R.string.label_no_class_short),
            teacher = ""
        )
        val currentLesson = resolveDisplayedLesson(date, slotIndex) ?: originalLesson
        lessonChangeEditor = LessonChangeEditorState(
            date = date,
            slotIndex = slotIndex,
            originalLesson = originalLesson,
            currentLesson = currentLesson,
            existingChangedLesson = uiState.changedLessons[date to slotIndex]
        )
    }

    suspend fun moveLessonItems(dialogState: PendingLessonMoveDialogState) {
        val shouldSyncCalendar = uiState.settings?.addTasksToCalendar == true && hasCalendarPermission(context)
        dialogState.tasks.forEach { task ->
            saveTaskWithIntegrations(
                task = task.copy(
                    dueDate = dialogState.targetDate,
                    dueHour = dialogState.targetTime.hour,
                    dueMinute = dialogState.targetTime.minute
                ),
                syncCalendar = shouldSyncCalendar
            )
        }
        dialogState.plans.forEach { plan ->
            savePlanWithIntegrations(
                plan = plan.copy(
                    dueDate = dialogState.targetDate,
                    dueHour = dialogState.targetTime.hour,
                    dueMinute = dialogState.targetTime.minute
                ),
                syncCalendar = shouldSyncCalendar
            )
        }
    }

    fun saveChangedLessonWithPrompt(
        editorState: LessonChangeEditorState,
        subject: String,
        teacher: String,
        location: String?
    ) {
        appScope.launch {
            val slot = currentClassSlots.firstOrNull { it.index == editorState.slotIndex }
            val slotStart = slot?.start
            val affectedTasks = if (slotStart != null) {
                uiState.tasks.filter { task ->
                    !task.isCompleted &&
                    task.dueDate == editorState.date &&
                        task.dueHour == slotStart.hour &&
                        task.dueMinute == slotStart.minute &&
                        taskMatchesLesson(task, editorState.originalLesson)
                }
            } else {
                emptyList()
            }
            val affectedPlans = if (slotStart != null) {
                uiState.plans.filter { plan ->
                    !plan.isCompleted &&
                    plan.dueDate == editorState.date &&
                        plan.dueHour == slotStart.hour &&
                        plan.dueMinute == slotStart.minute &&
                        planMatchesLesson(plan, editorState.originalLesson)
                }
            } else {
                emptyList()
            }
            val nextLessonDateTime = if (slotStart != null && (affectedTasks.isNotEmpty() || affectedPlans.isNotEmpty())) {
                viewModel.calculateNextLessonDateTimeSkipCurrent(
                    subject = editorState.originalLesson.subject,
                    teacher = editorState.originalLesson.teacher.takeIf { it.isNotBlank() },
                    useTeacherMatching = editorState.originalLesson.teacher.isNotBlank(),
                    fromDate = editorState.date,
                    currentTime = slotStart
                )
            } else {
                null
            }

            viewModel.saveChangedLessonDirect(editorState.date, editorState.slotIndex, subject, teacher, location)
            lessonChangeEditor = null

            if ((affectedTasks.isNotEmpty() || affectedPlans.isNotEmpty()) && nextLessonDateTime != null) {
                pendingLessonMoveDialog = PendingLessonMoveDialogState(
                    targetDate = nextLessonDateTime.first,
                    targetTime = nextLessonDateTime.second,
                    tasks = affectedTasks,
                    plans = affectedPlans,
                    items = buildList {
                        affectedTasks.forEach { task ->
                            add(LessonMoveTargetItem(task.title, task.dueDate, task.dueHour, task.dueMinute))
                        }
                        affectedPlans.forEach { plan ->
                            add(LessonMoveTargetItem(plan.title, plan.dueDate, plan.dueHour, plan.dueMinute))
                        }
                    }
                )
            } else if (affectedTasks.isNotEmpty() || affectedPlans.isNotEmpty()) {
                snackbarHostState.showSnackbar(resources.getString(R.string.msg_lesson_change_move_target_not_found))
            } else {
                snackbarHostState.showSnackbar(resources.getString(R.string.msg_lesson_change_saved))
            }
        }
    }

    fun setLessonCancelledWithPrompt(date: LocalDate, slotIndex: Int, cancelled: Boolean) {
        if (!cancelled) {
            viewModel.setLessonCancelled(date, slotIndex, false)
            return
        }
        val lesson = resolveDisplayedLesson(date, slotIndex) ?: run {
            viewModel.setLessonCancelled(date, slotIndex, true)
            return
        }
        appScope.launch {
            val slot = currentClassSlots.firstOrNull { it.index == slotIndex }
            val slotStart = slot?.start
            val affectedTasks = if (slotStart != null) {
                uiState.tasks.filter { task ->
                    !task.isCompleted &&
                        task.dueDate == date &&
                        task.dueHour == slotStart.hour &&
                        task.dueMinute == slotStart.minute &&
                        taskMatchesLesson(task, lesson)
                }
            } else {
                emptyList()
            }
            val affectedPlans = if (slotStart != null) {
                uiState.plans.filter { plan ->
                    !plan.isCompleted &&
                        plan.dueDate == date &&
                        plan.dueHour == slotStart.hour &&
                        plan.dueMinute == slotStart.minute &&
                        planMatchesLesson(plan, lesson)
                }
            } else {
                emptyList()
            }
            viewModel.setLessonCancelled(date, slotIndex, true)
            val nextLessonDateTime = if (slotStart != null && (affectedTasks.isNotEmpty() || affectedPlans.isNotEmpty())) {
                viewModel.calculateNextLessonDateTimeSkipCurrent(
                    subject = lesson.subject,
                    teacher = lesson.teacher.takeIf { it.isNotBlank() },
                    useTeacherMatching = lesson.teacher.isNotBlank(),
                    fromDate = date,
                    currentTime = slotStart
                )
            } else {
                null
            }

            if ((affectedTasks.isNotEmpty() || affectedPlans.isNotEmpty()) && nextLessonDateTime != null) {
                pendingLessonMoveDialog = PendingLessonMoveDialogState(
                    targetDate = nextLessonDateTime.first,
                    targetTime = nextLessonDateTime.second,
                    tasks = affectedTasks,
                    plans = affectedPlans,
                    items = buildList {
                        affectedTasks.forEach { task ->
                            add(LessonMoveTargetItem(task.title, task.dueDate, task.dueHour, task.dueMinute))
                        }
                        affectedPlans.forEach { plan ->
                            add(LessonMoveTargetItem(plan.title, plan.dueDate, plan.dueHour, plan.dueMinute))
                        }
                    }
                )
            } else if (affectedTasks.isNotEmpty() || affectedPlans.isNotEmpty()) {
                snackbarHostState.showSnackbar(resources.getString(R.string.msg_lesson_cancel_move_target_not_found))
            }
        }
    }

    val examPeriodAcademicYear = examTimetableSourceDateEpochDay
        ?.let { academicYearForDate(LocalDate.ofEpochDay(it)) }
        ?: uiState.settings?.activeAcademicYear?.takeIf { it > 0 }
        ?: academicYearForDate(LocalDate.now())
    val examPeriods = remember(uiState.dayTypeEntities, examPeriodAcademicYear) {
        val activeRange = academicYearStart(examPeriodAcademicYear)..
            academicYearEnd(examPeriodAcademicYear)
        buildExamPeriods(
            uiState.dayTypeEntities.values.filter { dayType -> dayType.date in activeRange }
        )
    }
    val selectedExamPeriod = selectedExamPeriodStartEpochDay?.let { epochDay ->
        examPeriods.firstOrNull { it.startDate.toEpochDay() == epochDay }
    }
    val lessonAutocompleteOptions = remember(uiState.lessons, uiState.settings, currentDate) {
        buildLessonAutocompleteOptions(
            lessons = uiState.lessons.values,
            currentDate = currentDate,
            semesterTimetablesEnabled = semesterTimetablesEnabled,
            secondTermStartMonth = uiState.settings?.secondTermStartMonth ?: 10,
            secondTermStartDay = uiState.settings?.secondTermStartDay ?: 1
        )
    }
    val currentLessonAutocompleteOptions by rememberUpdatedState(lessonAutocompleteOptions)

    val currentScreenResource = when {
        showOssLicenses -> "oss"
        showUpdateOverview -> "update"
        showAbout -> "about"
        showNearbySync -> "nearbySync"
        showSyncDiscovery -> "syncDiscovery"
        showSync -> "sync"
        showVlmImport -> "vlm"
        showSpecialTimetableSettings -> "specialTimetableSettings"
        showSettings -> "settings"
        lessonChangeEditor != null -> "lessonChange"
        selectedExamPeriod != null -> "examTimetableEditor"
        showExamTimetablePeriods -> "examTimetablePeriods"
        showQrShare && InternalFeatureFlags.QR_SHARE_BETA -> "qrShare"
        showLessonSearch -> "lessonSearch"
        showTaskPlanCalendar -> "taskPlanCalendar"
        else -> "main"
    }

    pendingLessonMoveDialog?.let { dialogState ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.dialog_move_lesson_items_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.dialog_move_lesson_items_message))
                    Text(
                        text = stringResource(
                            R.string.dialog_move_lesson_items_target,
                            formatDateTimeForDisplay(
                                dialogState.targetDate,
                                dialogState.targetTime.hour,
                                dialogState.targetTime.minute,
                                uiState.settings?.showWeekdayOnDates ?: false
                            )
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Card(
                        colors = CardDefaults.cardColors(containerColor = appDialogSectionColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            dialogState.items.forEach { item ->
                                Text(
                                    text = stringResource(
                                        R.string.dialog_move_lesson_items_entry,
                                        item.title,
                                        formatDateTimeForDisplay(
                                            item.fromDate,
                                            item.fromHour,
                                            item.fromMinute,
                                            uiState.settings?.showWeekdayOnDates ?: false
                                        )
                                    ),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val currentDialog = dialogState
                        pendingLessonMoveDialog = null
                        appScope.launch {
                            moveLessonItems(currentDialog)
                            snackbarHostState.showSnackbar(resources.getString(R.string.msg_lesson_change_items_moved))
                        }
                    }
                ) {
                    Text(stringResource(R.string.btn_move_items))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        pendingLessonMoveDialog = null
                        appScope.launch {
                            snackbarHostState.showSnackbar(resources.getString(R.string.msg_lesson_change_saved))
                        }
                    }
                ) {
                    Text(stringResource(R.string.btn_keep_items))
                }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        PyriteScreenTransition(
            targetState = currentScreenResource,
            direction = ::schedulerNavigationDirection
        ) { screen ->
            when (screen) {
                "oss" -> {
                    OssLicensesScreen(onBack = { showOssLicenses = false })
                }
                "about" -> {
                    AboutScreen(
                        onCheckForUpdates = viewModel::checkForAppUpdatesManually,
                        onBack = {
                            showAbout = false
                            showSettings = true
                        },
                        onOssLicenses = { showOssLicenses = true },
                        onUpdateAvailable = { openUpdateOverview() },
                        availableUpdate = uiState.appUpdate.availableUpdate,
                        onOpenUpdateCenter = { openUpdateOverview() },
                        hasSavedUpdate = updateTransferState.hasTransfer || updateTransferState.restoring
                    )
                }
                "update" -> {
                    UpdateOverviewScreen(updateInfo=availableUpdate,onBack={showUpdateOverview=false})
                }
                "lessonChange" -> {
                    val editorState = lessonChangeEditor
                    if (editorState != null) {
                        val initialLesson = remember(editorState) {
                            if (editorState.existingChangedLesson == null) {
                                editorState.currentLesson.copy(
                                    teacher = lessonAutocompleteOptions.resolveTeacherForAutoFill(
                                        editorState.currentLesson.subject, editorState.currentLesson.teacher
                                    ).orEmpty()
                                )
                            } else editorState.currentLesson
                        }
                        ChangeLessonScreen(
                            date = editorState.date,
                            slotLabel = currentClassSlots.firstOrNull { it.index == editorState.slotIndex }?.label
                                ?: "${editorState.slotIndex + 1}限",
                            originalLesson = editorState.originalLesson,
                            initialLesson = initialLesson,
                            subjectSuggestions = lessonAutocompleteOptions.subjectSuggestions,
                            subjectTeacherCandidates = lessonAutocompleteOptions.subjectTeacherCandidates,
                            subjectTeacherLocationCandidates = lessonAutocompleteOptions.subjectTeacherLocationCandidates,
                            subjectLocationCandidates = lessonAutocompleteOptions.subjectLocationCandidates,
                            canClear = editorState.existingChangedLesson != null,
                            onSave = { subject, teacher, location ->
                                saveChangedLessonWithPrompt(editorState, subject, teacher, location)
                            },
                            onClear = {
                                appScope.launch {
                                    viewModel.clearChangedLessonDirect(editorState.date, editorState.slotIndex)
                                    lessonChangeEditor = null
                                    snackbarHostState.showSnackbar(resources.getString(R.string.msg_lesson_change_cleared))
                                }
                            },
                            onBack = { lessonChangeEditor = null }
                        )
                    }
                }
                "qrShare" -> {
                    QrShareScreen(state = uiState, viewModel = viewModel, onBack = { showQrShare = false })
                }
                "lessonSearch" -> {
                    LessonSearchScreen(
                        state = uiState,
                        classSlots = currentClassSlots,
                        resolveLesson = ::resolveDisplayedLesson,
                        dayTypeEntityForDate = { date -> uiState.dayTypeEntities[date] },
                        changedLessonForDate = { date, slotIndex ->
                            uiState.changedLessons[date to slotIndex]
                        },
                        isLessonCancelled = { date, slotIndex ->
                            viewModel.isLessonCancelled(date, slotIndex, uiState.cancelledLessons)
                        },
                        onOpenDate = { date ->
                            viewModel.setResultDate(date)
                            requestedOutputDayEpochDay = date.toEpochDay()
                            requestedOutputSlotIndex = null
                            selectedTab = AppTab.Output
                            showLessonSearch = false
                        },
                        onOpenLesson = { date, slotIndex ->
                            viewModel.setResultDate(date)
                            requestedOutputDayEpochDay = date.toEpochDay()
                            requestedOutputSlotIndex = slotIndex
                            selectedTab = AppTab.Output
                            showLessonSearch = false
                        },
                        onBack = { showLessonSearch = false }
                    )
                }
                "examTimetablePeriods" -> {
                    ExamTimetablePeriodListScreen(
                        periods = examPeriods,
                        configuredDates = uiState.examLessons.values
                            .filter { it.hasEnteredContent() }
                            .mapTo(mutableSetOf()) { it.date },
                        examNames = uiState.examDaySchedules.mapValues { it.value.examName },
                        onBack = ::closeExamTimetablePeriods,
                        onOpenPeriod = { period ->
                            selectedExamPeriodStartEpochDay = period.startDate.toEpochDay()
                        }
                    )
                }
                "examTimetableEditor" -> {
                    val period = selectedExamPeriod
                    val settings = uiState.settings
                    if (period != null && settings != null) {
                        ExamTimetableEditorScreen(
                            period = period,
                            settings = settings,
                            existingSchedules = uiState.examDaySchedules,
                            existingLessons = uiState.examLessons,
                            subjectSuggestions = lessonAutocompleteOptions.subjectSuggestions,
                            subjectTeacherCandidates = lessonAutocompleteOptions.subjectTeacherCandidates,
                            onBack = ::closeExamTimetableEditor,
                            onSave = { schedules, lessons ->
                                viewModel.saveExamPeriodSchedules(schedules, lessons)
                                closeExamTimetableEditor()
                            }
                        )
                    }
                }
                "taskPlanCalendar" -> {
                    TaskPlanCalendarScreen(
                        tasks = uiState.tasks,
                        plans = uiState.plans,
                        showWeekdayOnDates = uiState.settings?.showWeekdayOnDates ?: false,
                        dayTypeEntityForDate = { date -> uiState.dayTypeEntities[date] },
                        onBack = { showTaskPlanCalendar = false },
                        onOpenTask = { task ->
                            showTaskPlanCalendar = false
                            navigateToTabFromAction(AppTab.Tasks)
                            focusedTaskId = task.id.takeIf { it > 0 }
                        },
                        onOpenPlan = { plan ->
                            showTaskPlanCalendar = false
                            navigateToTabFromAction(AppTab.Plans)
                            focusedPlanId = plan.id.takeIf { it > 0 }
                        }
                    )
                }
                "vlm" -> {
                VlmImportScreen(
                    lessonAutocompleteOptions = lessonAutocompleteOptions,
                    hfToken = uiState.settings?.hfToken,
                    onUpdateHfToken = viewModel::updateHfToken,
                    onBack = { showVlmImport = false },
                    onLessonsGenerated = { lessons ->
                        val activeAcademicYear = uiState.settings?.activeAcademicYear
                            ?.takeIf { it > 0 }
                            ?: academicYearForDate(LocalDate.now())
                        lessons.forEach { lesson ->
                            viewModel.saveLesson(
                                activeAcademicYear,
                                TimetableTerm.FIRST,
                                lesson.dayOfWeek,
                                lesson.slotIndex,
                                lesson.draft
                            )
                        }
                    },
                    onAbTableGenerated = { abMap ->
                        abMap.forEach { (dateStr, dayType) ->
                            val date = java.time.LocalDate.parse(dateStr)
                            viewModel.saveDayType(date, dayType)
                        }
                    },
                    state = uiState,
                    existingLessons = uiState.lessons,
                    existingDayTypeMap = uiState.dayTypeMap
                )
            }
            "specialTimetableSettings" -> {
                SpecialTimetableSettingsScreen(
                    settings = uiState.settings,
                    onBack = { showSpecialTimetableSettings = false },
                    onToggleSemesterTimetables = viewModel::toggleSemesterTimetables,
                    onToggleAbTimetable = viewModel::toggleAbTimetable,
                    onToggleExamTimetable = viewModel::toggleExamTimetable
                )
            }
            "settings" -> {
                val settingsSubjectSuggestions = lessonAutocompleteOptions.subjectSuggestions
                val settingsTeacherCandidates = lessonAutocompleteOptions.subjectTeacherCandidates
                SettingsScreen(
                    state = uiState,
                    onBack = {
                        timetableSettingsPage = null
                        showSettings = false
                    },
                    onAbout = {
                        showSettings = true
                        showAbout = true
                    },
                    onToggleLocalAi = viewModel::toggleLocalAi,
                    onToggleNaturalLanguageTaskAdd = viewModel::toggleNaturalLanguageTaskAdd,
                    onToggleDrawerNavigation = viewModel::toggleDrawerNavigation,
                    onToggleShowSyncButton = viewModel::toggleShowSyncButton,
                    onOpenSpecialTimetableSettings = { showSpecialTimetableSettings = true },
                    onUpdateSecondTermStart = viewModel::updateSecondTermStart,
                    timetableSettingsPage = timetableSettingsPage,
                    onTimetableSettingsPageChange = { timetableSettingsPage = it },
                    onToggleSemesterTimetables = viewModel::toggleSemesterTimetables,
                    onToggleAbTimetable = viewModel::toggleAbTimetable,
                    onToggleExamTimetable = viewModel::toggleExamTimetable,
                    onUpdateUiDesignMode = viewModel::updateUiDesignMode,
                    onToggleAddTasksToCalendar = { enabled ->
                        if (enabled && !hasCalendarPermission(context)) {
                            pendingToggleAddTasksToCalendar = true
                            calendarPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CALENDAR,
                                    Manifest.permission.WRITE_CALENDAR
                                )
                            )
                        } else {
                            viewModel.toggleAddTasksToCalendar(enabled)
                        }
                    },
                    onToggleSyncLessonsToCalendar = { enabled ->
                        if (enabled && !hasCalendarPermission(context)) {
                            pendingToggleSyncLessonsToCalendar = true
                            calendarPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CALENDAR,
                                    Manifest.permission.WRITE_CALENDAR
                                )
                            )
                        } else {
                            viewModel.toggleSyncLessonsToCalendar(enabled)
                        }
                    },
                    onEnableSyncLessonsToCalendar = { start, end ->
                        if (!hasCalendarPermission(context)) {
                            pendingEnableLessonCalendarSyncRange = start to end
                            calendarPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CALENDAR,
                                    Manifest.permission.WRITE_CALENDAR
                                )
                            )
                        } else {
                            viewModel.enableSyncLessonsToCalendar(start, end)
                        }
                    },
                    onUpdateLessonCalendarSyncRange = viewModel::updateLessonCalendarSyncRange,
                    onClearAppCalendarEvents = ::clearAppCalendarEvents,
                    onToggleCurrentTimeMarker = viewModel::toggleCurrentTimeMarker,
                    onToggleUnifyTaskPlanView = viewModel::toggleUnifyTaskPlanView,
                    onToggleShowWeekdayOnDates = viewModel::toggleShowWeekdayOnDates,
                    onToggleAdvancedTimeSettingsUi = viewModel::toggleAdvancedTimeSettingsUi,
                    subjectSuggestions = settingsSubjectSuggestions,
                    subjectTeacherCandidates = settingsTeacherCandidates,
                    onToggleLessonStartNotifications = viewModel::toggleLessonStartNotifications,
                    onUpdateLessonStartNotificationMinutesBefore = viewModel::updateLessonStartNotificationMinutesBefore,
                    onToggleLessonStartNotificationLiveUpdates = viewModel::toggleLessonStartNotificationLiveUpdates,
                    onToggleLessonStartNotificationProgressCountsDown = viewModel::toggleLessonStartNotificationProgressCountsDown,
                    onUpdateLessonStartNotificationLiveUpdateEarlyMinutes = viewModel::updateLessonStartNotificationLiveUpdateEarlyMinutes,
                    onUpdateLessonStartNotificationChipMode = viewModel::updateLessonStartNotificationChipMode,
                    onAddLessonNotificationExclusion = viewModel::addLessonNotificationExclusion,
                    onDeleteLessonNotificationExclusion = viewModel::deleteLessonNotificationExclusion,
                    tutorialFirstTimeCheckDisabledForTesting = tutorialFirstTimeCheckDisabledForTesting,
                    onToggleTutorialFirstTimeCheckDisabledForTesting = { disabled ->
                        tutorialFirstTimeCheckDisabledForTesting = disabled
                        activeTutorialHint = null
                        examButtonHintShownForCurrentVisit = false
                        lessonLongPressHintShownForCurrentVisit = false
                        abMultiDayDragHintShownForCurrentVisit = false
                        abCustomLongPressHintShownForCurrentVisit = false
                    },
                    onUpdateScheduleSettings = viewModel::updateScheduleSettingsSilently,
                    onUpdateExamTimetableSettings = viewModel::updateExamTimetableSettings,
                    onExportAllAsJson = { viewModel.exportAllData() },
                    onImportAllFromJson = viewModel::importAllData,
                    onSaveNittcConfiguration = affiliationActions.save
                )
            }
            "sync" -> {
                SyncScreen(
                    state = uiState,
                    onBack = {
                        showSync = false
                    },
                    onSaveProfile = { nickname, name, pw, autoSync, conflictAuto ->
                        viewModel.saveSyncProfile(nickname, name, pw, autoSync, conflictAuto)
                    },
                    onOpenDiscovery = { showSyncDiscovery = true },
                    onOpenNearbySync = { showNearbySync = true },
                    onToggleTlsSync = viewModel::toggleTlsSync,
                    onPrepareTrustedSync = viewModel::prepareTrustedSync,
                    onApplyPreparedSync = viewModel::applyPreparedSync,
                    onDeleteRegisteredDevice = viewModel::removeTrustedSyncDevice,
                    formatTimestamp = viewModel::formatSyncTimestamp
                )
            }
            "nearbySync" -> {
                val nearbyState by viewModel.nearbyState.collectAsState()
                NearbySyncScreen(
                    nearbyState = nearbyState,
                    onBack = { showNearbySync = false },
                    onStartSearching = viewModel::startNearbySearch,
                    onConnectToEndpoint = viewModel::connectToNearbyEndpoint,
                    onAcceptConnection = viewModel::acceptNearbyConnection,
                    onRejectConnection = viewModel::rejectNearbyConnection,
                    onStopAll = viewModel::stopNearbySync,
                    onApplyConflictResolutions = viewModel::applyNearbyConflictResolutions,
                    formatTimestamp = viewModel::formatSyncTimestamp
                )
            }
            "syncDiscovery" -> {
                val localListeningPort by produceState(initialValue = 0) {
                    value = runCatching { viewModel.getSyncListeningPort() }.getOrDefault(0)
                }
                SyncDeviceDiscoveryScreen(
                    registeredDevices = uiState.registeredDevices,
                    conflictAutoNewerFirst = uiState.syncProfile?.conflictAutoNewerFirst ?: false,
                    localListeningPort = localListeningPort,
                    diagnostics = uiState.syncDiagnostics,
                    onBack = { showSyncDiscovery = false },
                    onDiscoverDevices = viewModel::discoverSyncDevices,
                    onConnectToHost = viewModel::connectToSyncHost,
                    onRunSelfConnectivityTest = viewModel::runSyncSelfConnectivityTest,
                    onPreparePasswordSync = viewModel::preparePasswordSync,
                    onPrepareTrustedSync = viewModel::prepareTrustedSync,
                    onApplyPreparedSync = viewModel::applyPreparedSync,
                    onRegisterTrustedDevice = viewModel::registerTrustedSyncDevice,
                    formatTimestamp = viewModel::formatSyncTimestamp
                )
            }
            "main" -> {
                // 編集タブから開く配信時間割の手動取り込み。表示中の学期とは別に、取り込む学期をダイアログで選ぶ。
                if (showSktjfImport && !simulatingYear && uiState.usageMode?.mode == jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC.name) SktjfImportDialog(
                    mode = uiState.usageMode, profiles = uiState.nittcProfiles,
                    defaultYear = currentSchoolTerm(uiState.settings, currentDate).academicYear,
                    defaultTerm = currentSchoolTerm(uiState.settings, currentDate).sktjfCode,
                    semestersEnabled = uiState.settings?.enableSemesterTimetables ?: true,
                    discover = viewModel::discoverSktjf, fetch = viewModel::fetchSktjf, listTerms = viewModel::listSktjfTerms,
                    preview = viewModel::previewSktjf, apply = viewModel::applySktjf,
                    previewTimed = viewModel::previewTimedSktjf,
                    previewSelections = viewModel::previewSelectionSktjf,
                    onApplied = {
                        appScope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.sktjf_applied)) }
                        appScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    jp.linkserver.nittcsc.reminder.NotificationScheduleCoordinator.refresh(context)
                                    jp.linkserver.nittcsc.widget.WidgetUpdater.updateAll(context)
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                            catch (_: Exception) { }
                        }
                    },
                    onDismiss = { showSktjfImport = false }
                )
                val useDrawerNavigation = uiState.settings?.useDrawerNavigation ?: false
                val useLargeScreenLayout =
                    InternalFeatureFlags.ADAPTIVE_LARGE_SCREEN_LAYOUT &&
                        shouldUseLargeScreenLayout(LocalConfiguration.current.screenWidthDp)
                val useNavigationRail = shouldUseNavigationRail(
                    useLargeScreenLayout = useLargeScreenLayout,
                    useDrawerNavigation = useDrawerNavigation
                )
                val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                val drawerScope = rememberCoroutineScope()

                val taskSubjectSuggestions = lessonAutocompleteOptions.subjectSuggestions
                val taskTeacherCandidates = lessonAutocompleteOptions.subjectTeacherCandidates
                val naturalLanguageLessonCandidates = lessonAutocompleteOptions.naturalLanguageCandidates
                val naturalLanguageModelFamilies = rememberModelFamilies()
                val naturalLanguageModelManager = remember { ModelDownloadManager(context) }
                val naturalLanguageModelOptions = remember(
                    showNaturalLanguageTaskAddDialog,
                    naturalLanguageModelFamilies
                ) {
                    val downloadedFiles = naturalLanguageModelManager.getDownloadedModels()
                        .filter { it.isFile && it.length() > 0L }
                    val downloadedByName = downloadedFiles.associateBy { it.name }
                    val knownModels = naturalLanguageModelFamilies.values.flatten()
                    val knownOptions = knownModels.mapNotNull { model ->
                        val primaryName = model.assets.firstOrNull()?.fileName ?: return@mapNotNull null
                        val modelFile = downloadedByName[primaryName] ?: return@mapNotNull null
                        NaturalLanguageModelOption(model.name, modelFile)
                    }
                    val knownPrimaryNames = knownModels.mapNotNull { it.assets.firstOrNull()?.fileName }.toSet()
                    val unknownOptions = downloadedFiles
                        .filter {
                            it.extension.equals("gguf", ignoreCase = true) &&
                                !it.name.startsWith("mmproj", ignoreCase = true) &&
                                it.name !in knownPrimaryNames
                        }
                        .map { NaturalLanguageModelOption(it.nameWithoutExtension, it) }
                    (knownOptions + unknownOptions).distinctBy { it.modelFile.name }
                }
                val editingTask = editingTaskId?.let { id ->
                    uiState.tasks.firstOrNull { it.id == id }
                }
                val editingPlan = editingPlanId?.let { id ->
                    uiState.plans.firstOrNull { it.id == id }
                }
                val prefillDueDate = prefillDueDateEpochDay?.let(LocalDate::ofEpochDay)
                val templateDueHour = prefillDueHour ?: uiState.settings?.firstPeriodStartHour ?: 8
                val templateDueMinute = prefillDueMinute ?: uiState.settings?.firstPeriodStartMinute ?: 40
                val prefillTaskTemplate = when {
                    editingTask != null || showPlanEditor -> null
                    naturalLanguageTaskDraft != null -> naturalLanguageTaskDraft
                    prefillSubject.isNotBlank() -> TaskEntity(
                        subject = prefillSubject,
                        lessonId = prefillLessonId,
                        extraLessonId = prefillExtraLessonId,
                        teacher = prefillTeacher.takeIf { it.isNotBlank() },
                        title = "",
                        dueDate = prefillDueDate ?: LocalDate.now(),
                        dueHour = templateDueHour,
                        dueMinute = templateDueMinute,
                        createdDate = LocalDate.now()
                    )
                    else -> null
                }
                val prefillPlanTemplate = if (editingPlan == null && showPlanEditor && prefillSubject.isNotBlank()) {
                    TaskEntity(
                        subject = prefillSubject,
                        lessonId = prefillLessonId,
                        extraLessonId = prefillExtraLessonId,
                        teacher = prefillTeacher.takeIf { it.isNotBlank() },
                        title = "",
                        dueDate = prefillDueDate ?: LocalDate.now(),
                        dueHour = templateDueHour,
                        dueMinute = templateDueMinute,
                        createdDate = LocalDate.now()
                    )
                } else null
                val isAnyEditorVisible = showTaskEditor || showPlanEditor

                suspend fun openNaturalLanguageTaskAdd(
                    input: String,
                    modelOption: NaturalLanguageModelOption,
                    onStatusUpdate: (String) -> Unit
                ): Boolean {
                    val fallbackResult = NaturalLanguageTaskParser.parse(
                        input = input,
                        candidates = naturalLanguageLessonCandidates,
                        today = LocalDate.now(),
                        now = LocalTime.now()
                    ) ?: return false
                    val serviceIntent = android.content.Intent(context, VlmInferenceService::class.java)
                    ContextCompat.startForegroundService(context, serviceIntent)
                    val aiResult = try {
                        naturalLanguageInferenceEngine.analyzeNaturalLanguageTask(
                            modelFile = modelOption.modelFile,
                            input = input,
                            candidates = naturalLanguageLessonCandidates,
                            now = LocalDateTime.now(),
                            onStatusUpdate = onStatusUpdate
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        snackbarHostState.showSnackbar(
                            resources.getString(R.string.msg_natural_language_ai_fallback)
                        )
                        null
                    } finally {
                        context.stopService(serviceIntent)
                    }

                    val matchedAiCandidate = aiResult?.subject
                        ?.takeIf { it.isNotBlank() }
                        ?.let { aiSubject ->
                            naturalLanguageLessonCandidates.firstOrNull { candidate ->
                                sameSubject(candidate.subject, aiSubject) &&
                                    (
                                        aiResult.teacher.isNullOrBlank() ||
                                            candidate.teacher.equals(aiResult.teacher, ignoreCase = true)
                                        )
                            } ?: naturalLanguageLessonCandidates.firstOrNull { candidate ->
                                sameSubject(candidate.subject, aiSubject)
                            }
                        }
                    val resolvedSubject = matchedAiCandidate?.subject ?: fallbackResult.subject
                    val suggestedTeacher = when {
                        matchedAiCandidate == null -> fallbackResult.teacher
                        aiResult.teacher.isNullOrBlank() -> matchedAiCandidate.teacher ?: fallbackResult.teacher
                        matchedAiCandidate.teacher.equals(aiResult.teacher, ignoreCase = true) ->
                            matchedAiCandidate.teacher
                        else -> fallbackResult.teacher
                    }
                    val resolvedTeacher = currentLessonAutocompleteOptions
                        .resolveTeacherForAutoFill(resolvedSubject, suggestedTeacher)
                    val resolvedTime = if (aiResult?.dueHour != null && aiResult.dueMinute != null) {
                        aiResult.dueHour to aiResult.dueMinute
                    } else {
                        fallbackResult.dueHour to fallbackResult.dueMinute
                    }
                    naturalLanguageTaskDraft = TaskEntity(
                        subject = resolvedSubject,
                        teacher = resolvedTeacher,
                        title = aiResult?.title?.takeIf { it.isNotBlank() } ?: fallbackResult.title,
                        description = aiResult?.description ?: fallbackResult.description,
                        dueDate = aiResult?.dueDate ?: fallbackResult.dueDate,
                        dueHour = resolvedTime.first,
                        dueMinute = resolvedTime.second,
                        createdDate = LocalDate.now(),
                        useTeacherMatching = resolvedTeacher != null
                    )
                    clearLessonTaskPrefill()
                    editingTaskId = null
                    editingPlanId = null
                    showPlanEditor = false
                    showTaskEditor = true
                    return true
                }

                if (
                    InternalFeatureFlags.NATURAL_LANGUAGE_TASK_ADD &&
                    showNaturalLanguageTaskAddDialog
                ) {
                    NaturalLanguageTaskAddDialog(
                        modelOptions = naturalLanguageModelOptions,
                        onDismiss = { showNaturalLanguageTaskAddDialog = false },
                        onCancelInference = naturalLanguageInferenceEngine::cancelInference,
                        onCreateDraft = ::openNaturalLanguageTaskAdd
                    )
                }

                AnimatedContent(
                    targetState = isAnyEditorVisible,
                    transitionSpec = {
                        val spec = tween<IntOffset>(220, easing = FastOutSlowInEasing)
                        if (targetState) {
                            slideInHorizontally { it } + fadeIn() togetherWith
                                slideOutHorizontally { -it / 3 } + fadeOut()
                        } else {
                            slideInHorizontally { -it / 3 } + fadeIn() togetherWith
                                slideOutHorizontally { it } + fadeOut()
                        }
                    },
                    label = "TaskEditorTransition"
                ) { isTaskEditorVisible ->
                    if (isTaskEditorVisible) {
                        AddTaskScreen(
                            task = if (showPlanEditor) (editingPlan?.toTaskEntityLike() ?: prefillPlanTemplate) else (editingTask ?: prefillTaskTemplate),
                            subjectSuggestions = taskSubjectSuggestions,
                            subjectTeacherCandidates = taskTeacherCandidates,
                            defaultDueHour = uiState.settings?.firstPeriodStartHour ?: 8,
                            defaultDueMinute = uiState.settings?.firstPeriodStartMinute ?: 40,
                            autoResolveInitialSubject = naturalLanguageTaskDraft == null && prefillDueDateEpochDay == null && prefillExtraLessonId == null,
                            showLessonDateNavigation = !prefillFromExamSlot,
                            showWeekdayOnDates = uiState.settings?.showWeekdayOnDates ?: false,
                            isPlan = showPlanEditor,
                            onResolveNextLessonDateTime = { subject, teacher, fromDate, fromTime ->
                                viewModel.calculateNextLessonDateTime(
                                    subject = subject,
                                    teacher = teacher,
                                    useTeacherMatching = true,
                                    fromDate = fromDate,
                                    fromTime = fromTime
                                )
                            },
                            onResolvePreviousLessonDateTime = { subject, teacher, fromDate, fromTime ->
                                viewModel.calculatePreviousLessonDateTime(
                                    subject = subject,
                                    teacher = teacher,
                                    useTeacherMatching = true,
                                    fromDate = fromDate,
                                    currentTime = fromTime
                                )
                            },
                            onResolveNextLessonDateTimeSkipCurrent = { subject, teacher, fromDate, fromTime ->
                                viewModel.calculateNextLessonDateTimeSkipCurrent(
                                    subject = subject,
                                    teacher = teacher,
                                    useTeacherMatching = true,
                                    fromDate = fromDate,
                                    currentTime = fromTime
                                )
                            },
                            onSave = { task ->
                                if (showPlanEditor) {
                                    val origin = editingPlan
                                    val plan = task.toPlanEntityLike(existing = origin)
                                    val shouldSyncTaskToCalendar = uiState.settings?.addTasksToCalendar == true
                                    appScope.launch {
                                        val savedPlan = savePlanWithIntegrations(
                                            plan = plan,
                                            syncCalendar = shouldSyncTaskToCalendar && hasCalendarPermission(context)
                                        )
                                        snackbarHostState.showSnackbar(resources.getString(R.string.msg_plan_saved))
                                        if (shouldSyncTaskToCalendar && !hasCalendarPermission(context)) {
                                            pendingPlanCalendarSync = savedPlan
                                            calendarPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.READ_CALENDAR,
                                                    Manifest.permission.WRITE_CALENDAR
                                                )
                                            )
                                        }
                                    }
                                    showPlanEditor = false
                                    editingPlanId = null
                                    clearLessonTaskPrefill()
                                    naturalLanguageTaskDraft = null
                                } else {
                                    val shouldSyncTaskToCalendar = uiState.settings?.addTasksToCalendar == true
                                    appScope.launch {
                                        val savedTask = saveTaskWithIntegrations(
                                            task = task,
                                            syncCalendar = shouldSyncTaskToCalendar && hasCalendarPermission(context)
                                        )
                                        snackbarHostState.showSnackbar(resources.getString(R.string.msg_task_saved))
                                        if (shouldSyncTaskToCalendar && !hasCalendarPermission(context)) {
                                            pendingTaskCalendarSync = savedTask
                                            calendarPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.READ_CALENDAR,
                                                    Manifest.permission.WRITE_CALENDAR
                                                )
                                            )
                                        }
                                    }
                                    showTaskEditor = false
                                    editingTaskId = null
                                    clearLessonTaskPrefill()
                                    naturalLanguageTaskDraft = null
                                }
                            },
                            onBack = {
                                if (showPlanEditor) {
                                    showPlanEditor = false
                                    editingPlanId = null
                                } else {
                                    showTaskEditor = false
                                    editingTaskId = null
                                }
                                clearLessonTaskPrefill()
                                naturalLanguageTaskDraft = null
                            }
                        )
                    } else {
                        val tabContent: @Composable (PaddingValues) -> Unit = { padding ->
                            Crossfade(
                                targetState = selectedTab,
                                modifier = Modifier.fillMaxSize(),
                                label = "tab"
                            ) { tab ->
                                when (tab) {
                                    AppTab.Output -> OutputScreen(
                                        modifier = Modifier.padding(padding),
                                        state = uiState,
                                        dayTypeForDate = { date -> viewModel.dayTypeForDate(date, uiState.dayTypeMap) },
                                        dayTypeEntityForDate = { date -> uiState.dayTypeEntities[date] },
                                        resolveLesson = ::resolveDisplayedLesson,
                                        resolveOriginalLesson = ::resolveOriginalLesson,
                                        onSaveSktjfExtra = viewModel::editSktjfExtraLesson,
                                        onRecordNittcYearOutcome = affiliationActions.record,
                                        onSaveNittcYearAffiliation = affiliationActions.complete,
                                        changedLessonForDate = { date, slot -> uiState.changedLessons[date to slot] },
                                        lessonNotes = uiState.lessonNotes,
                                        onShiftDate = viewModel::shiftResultDate,
                                        onPickDate = viewModel::setResultDate,
                                        requestedDayViewEpochDay = requestedOutputDayEpochDay,
                                        onRequestedDayViewHandled = {
                                            requestedOutputDayEpochDay = null
                                        },
                                        requestedSlotIndex = requestedOutputSlotIndex,
                                        onRequestedSlotHandled = {
                                            requestedOutputSlotIndex = null
                                        },
                                        onOpenLessonSearch = { showLessonSearch = true },
                                        onSaveLessonOverride = viewModel::saveLessonOverride,
                                        onClearLessonOverride = viewModel::clearLessonOverride,
                                        onUpdateHolidaySpecialLabel = ::applyHolidaySpecialLabel,
                                        onOpenTask = { task ->
                                            navigateToTabFromAction(AppTab.Tasks)
                                            editingTaskId = null
                                            showTaskEditor = false
                                            showPlanEditor = false
                                            focusedTaskId = task.id.takeIf { it > 0 }
                                        },
                                        onOpenPlan = { plan ->
                                            navigateToTabFromAction(AppTab.Plans)
                                            editingPlanId = null
                                            showTaskEditor = false
                                            showPlanEditor = false
                                            focusedPlanId = plan.id.takeIf { it > 0 }
                                        },
                                           onAddFromLesson = { subject, teacher, isPlan, date, time, isExamSlot, lessonId, extraLessonId ->
                                               prefillExtraLessonId = extraLessonId.takeUnless { isExamSlot }
                                               prefillLessonId = lessonId.takeUnless { isExamSlot }
                                               prefillSubject = subject
                                               prefillTeacher = lessonAutocompleteOptions
                                                   .resolveTeacherForAutoFill(subject, teacher).orEmpty()
                                               prefillFromExamSlot = isExamSlot
                                               val lessonDateTime = LocalDateTime.of(date, time)
                                               if (isExamSlot || lessonDateTime.isAfter(LocalDateTime.now())) {
                                                   prefillDueDateEpochDay = date.toEpochDay()
                                                   prefillDueHour = time.hour
                                                   prefillDueMinute = time.minute
                                               } else {
                                                   prefillDueDateEpochDay = null
                                                   prefillDueHour = null
                                                   prefillDueMinute = null
                                               }
                                               if (isPlan) {
                                                   showPlanEditor = true
                                                   showTaskEditor = false
                                                   editingPlanId = null
                                               } else {
                                                   showTaskEditor = true
                                                   showPlanEditor = false
                                                   editingTaskId = null
                                               }
                                           },
                                        onAddFromExtra = { lesson, isPlan, date, time ->
                                            prefillExtraLessonId = lesson.id
                                            prefillLessonId = null
                                            prefillSubject = lesson.content.subject
                                            prefillTeacher = lesson.content.teachers.joinToString("、")
                                            prefillFromExamSlot = false
                                            val future = LocalDateTime.of(date, time).isAfter(LocalDateTime.now())
                                            prefillDueDateEpochDay = if (future) date.toEpochDay() else null
                                            prefillDueHour = if (future) time.hour else null
                                            prefillDueMinute = if (future) time.minute else null
                                            editingTaskId = null
                                            editingPlanId = null
                                            showTaskEditor = !isPlan
                                            showPlanEditor = isPlan
                                        },
                                        onSetLessonCancelled = ::setLessonCancelledWithPrompt,
                                        onEditChangedLesson = ::openLessonChangeEditor,
                                        onSaveLessonNote = viewModel::saveLessonNote,
                                        onDeleteLessonNote = viewModel::deleteLessonNote,
                                        onSaveExamMemo = viewModel::saveExamLessonMemo,
                                        isLessonCancelled = { date, slotIndex ->
                                            viewModel.isLessonCancelled(date, slotIndex, uiState.cancelledLessons)
                                        },
                                        onLessonDayVisibilityChanged = { hasLesson ->
                                            lessonDayTutorialEligible = hasLesson
                                        },
                                        examEntryAppearance = ExamTimetableEntryAppearance(
                                            // ガイドは編集タブの上部バーを示すため、どのナビゲーションでも編集タブの名称にそろえる。
                                            title = stringResource(AppTab.Timetable.labelRes),
                                            targetLabel = selectedTimetableTarget.label.takeIf { timetableTargets.size > 1 },
                                            showNavigationIcon = useDrawerNavigation,
                                            showSktjfImport = uiState.usageMode?.mode == jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC.name
                                        ),
                                        onOpenExamTimetable = { date ->
                                            val year = academicYearForDate(date)
                                            val range = academicYearStart(year)..academicYearEnd(year)
                                            val periods = buildExamPeriods(uiState.dayTypeEntities.values.filter { it.date in range })
                                            examTimetableSourceDateEpochDay = date.toEpochDay()
                                            selectedExamPeriodStartEpochDay = examPeriodContainingDate(periods, date)?.startDate?.toEpochDay()
                                            showExamTimetablePeriods = true
                                        }
                                    )

                                    AppTab.Tasks -> {
                                        val unifyTaskPlanView = uiState.settings?.unifyTaskPlanView ?: false
                                        if (unifyTaskPlanView) {
                                            // 統合ビュー：課題・予定を上部タブで切り替え
                                            UnifiedTaskPlanScreen(
                                                modifier = Modifier.padding(padding),
                                                uiState = uiState,
                                                selectedTabIndex = unifiedTaskPlanSelectedTabIndex,
                                                onSelectedTabIndexChange = { unifiedTaskPlanSelectedTabIndex = it },
                                                onOpenTask = { task ->
                                                    editingTaskId = task.id.takeIf { it > 0 }
                                                    showTaskEditor = true
                                                    showPlanEditor = false
                                                    naturalLanguageTaskDraft = null
                                                },
                                                onCreateTask = {
                                                    editingTaskId = null
                                                    showTaskEditor = true
                                                    showPlanEditor = false
                                                    naturalLanguageTaskDraft = null
                                                },
                                                showNaturalLanguageTaskAdd =
                                                    InternalFeatureFlags.NATURAL_LANGUAGE_TASK_ADD &&
                                                        uiState.settings?.enableNaturalLanguageTaskAdd == true,
                                                onOpenNaturalLanguageTaskAdd = { showNaturalLanguageTaskAddDialog = true },
                                                onDeleteTask = ::deleteTaskWithIntegrations,
                                                onMarkTaskComplete = ::markTaskCompleteWithIntegrations,
                                                onMarkTaskIncomplete = viewModel::markTaskAsIncomplete,
                                                onOpenPlan = { plan ->
                                                    editingPlanId = plan.id.takeIf { it > 0 }
                                                    showPlanEditor = true
                                                    showTaskEditor = false
                                                    naturalLanguageTaskDraft = null
                                                },
                                                onCreatePlan = {
                                                    editingPlanId = null
                                                    showPlanEditor = true
                                                    showTaskEditor = false
                                                    naturalLanguageTaskDraft = null
                                                },
                                                onDeletePlan = { plan ->
                                                    deletePlanWithIntegrations(plan)
                                                },
                                                onMarkPlanComplete = ::markPlanCompleteWithIntegrations,
                                                onMarkPlanIncomplete = viewModel::markPlanAsIncomplete,
                                                showCreateAction = tab == selectedTab
                                            )
                                        } else {
                                            // 従来のビュー：課題のみ
                                            TaskScreen(
                                                modifier = Modifier.padding(padding),
                                                tasks = uiState.incompleteTasks,
                                                completedTasks = uiState.tasks.filter { it.isCompleted },
                                                showWeekdayOnDates = uiState.settings?.showWeekdayOnDates ?: false,
                                                focusTaskId = focusedTaskId,
                                                onFocusHandled = { focusedTaskId = null },
                                                onOpenTaskEditor = { task ->
                                                    editingTaskId = task?.id?.takeIf { it > 0 }
                                                    showTaskEditor = true
                                                    showPlanEditor = false
                                                    naturalLanguageTaskDraft = null
                                                },
                                                showNaturalLanguageTaskAdd =
                                                    InternalFeatureFlags.NATURAL_LANGUAGE_TASK_ADD &&
                                                        uiState.settings?.enableNaturalLanguageTaskAdd == true,
                                                onOpenNaturalLanguageTaskAdd = { showNaturalLanguageTaskAddDialog = true },
                                                onCreateAlternateType = {
                                                    editingPlanId = null
                                                    showPlanEditor = true
                                                    showTaskEditor = false
                                                    naturalLanguageTaskDraft = null
                                                },
                                                showCreateAction = tab == selectedTab,
                                                onDeleteTask = ::deleteTaskWithIntegrations,
                                                onMarkComplete = ::markTaskCompleteWithIntegrations,
                                                onMarkIncomplete = viewModel::markTaskAsIncomplete
                                            )
                                        }
                                    }

                                    AppTab.Plans -> TaskScreen(
                                        modifier = Modifier.padding(padding),
                                        tasks = uiState.incompletePlans.map { it.toTaskEntityLike() },
                                        completedTasks = uiState.plans.filter { it.isCompleted }.map { it.toTaskEntityLike() },
                                        showWeekdayOnDates = uiState.settings?.showWeekdayOnDates ?: false,
                                        focusTaskId = focusedPlanId,
                                        onFocusHandled = { focusedPlanId = null },
                                        onOpenTaskEditor = { task ->
                                            editingPlanId = task?.id?.takeIf { it > 0 }
                                            showPlanEditor = true
                                            showTaskEditor = false
                                            naturalLanguageTaskDraft = null
                                        },
                                        onDeleteTask = { task ->
                                            uiState.plans.firstOrNull { it.id == task.id }?.let { plan ->
                                                deletePlanWithIntegrations(plan)
                                            }
                                        },
                                        onMarkComplete = { task ->
                                            uiState.plans.firstOrNull { it.id == task.id }?.let { markPlanCompleteWithIntegrations(it) }
                                        },
                                        onMarkIncomplete = { task ->
                                            uiState.plans.firstOrNull { it.id == task.id }?.let { viewModel.markPlanAsIncomplete(it) }
                                        },
                                        onCreateAlternateType = {
                                            editingTaskId = null
                                            showTaskEditor = true
                                            showPlanEditor = false
                                            naturalLanguageTaskDraft = null
                                        },
                                        showCreateAction = tab == selectedTab,
                                        isPlan = true
                                    )

                                    AppTab.Timetable -> TimetableInputScreen(
                                        modifier = Modifier.padding(padding),
                                        state = uiState,
                                        timetableTarget = selectedTimetableTarget,
                                        useLargeScreenLayout = useLargeScreenLayout,
                                        onSelectDay = viewModel::selectDayOfWeek,
                                        onSaveTimedLesson = viewModel::editSktjfExtraLesson,
                                        onSelectSktjfCourse = viewModel::selectSktjfCourse,
                                        onAutoSaveLesson = { year, term, day, slot, draft, original ->
                                            viewModel.saveLessonWithoutNotification(year, term, day, slot, draft, original)
                                        },
                                        onSaveLesson = { year, term, day, slot, draft, original, follow ->
                                            viewModel.saveLesson(year, term, day, slot, draft, original, follow)
                                        }
                                    )

                                    AppTab.AbTable -> AbTableScreen(
                                        modifier = Modifier.padding(padding),
                                        state = uiState,
                                        onSaveDayTypes = viewModel::saveDayTypes,
                                        onSaveLessonOverride = viewModel::saveLessonOverride,
                                        onClearLessonOverride = viewModel::clearLessonOverride,
                                        onUpdateHolidaySpecialLabel = ::applyHolidaySpecialLabel,
                                        preparedNextAcademicYear =
                                            uiState.preparedNextAcademicYear(),
                                        onPrepareNextAcademicYear =
                                            viewModel::prepareNextAcademicYear,
                                        onUpdateTerm = viewModel::updateTerm,
                                        onSaveBreak = viewModel::saveLongBreak,
                                        schoolVacations = if (uiState.usageMode?.mode == jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC.name) {
                                            { SchoolVacationsSection(viewModel, uiState.settings?.activeAcademicYear
                                                ?.takeIf { it > 0 } ?: jp.linkserver.nittcsc.logic.academicYearForDate(LocalDate.now())) }
                                        } else null,
                                        onDeleteBreak = viewModel::deleteLongBreak,
                                        onOpenExamTimetables = {
                                            showExamTimetablePeriods = true
                                        },
                                        dayTypeForDate = { date -> viewModel.dayTypeForDate(date, uiState.dayTypeMap) },
                                        dayTypeEntityForDate = { date -> uiState.dayTypeEntities[date] }
                                    )
                                }
                            }
                        }
                        val selectedTabHighlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)

                        val appScaffold: @Composable () -> Unit = {
                            val unifyTaskPlanView = uiState.settings?.unifyTaskPlanView ?: false
                            // 下部ナビゲーションでは時間割タブだけアプリ名を出し、ほかのタブはハンバーガーメニューと同じくタブ名にする。
                            val topBarTitle = if (useDrawerNavigation || useNavigationRail || selectedTab != AppTab.Output) {
                                if (unifyTaskPlanView && selectedTab == AppTab.Tasks) {
                                    "ToDo"
                                } else {
                                    stringResource(if (selectedTab == AppTab.AbTable && !LocalAbTimetableEnabled.current) R.string.tab_school_days else selectedTab.labelRes)
                                }
                            } else {
                                stringResource(R.string.app_name)
                            }
                            val showTaskPlanActions =
                                selectedTab == AppTab.Tasks || selectedTab == AppTab.Plans

                            Scaffold(
                                snackbarHost = {
                                    if (currentScreenResource == "main") {
                                        SnackbarHost(hostState = snackbarHostState)
                                    }
                                },
                                topBar = {
                                    AppTopAppBar(
                                        title = {
                                            ExamTimetableEntryTitle(topBarTitle)
                                        },
                                        navigationIcon = {
                                            if (useDrawerNavigation) {
                                                AppIconButton(
                                                    onClick = {
                                                        drawerScope.launch {
                                                            if (drawerState.isOpen) drawerState.close() else drawerState.open()
                                                        }
                                                    }
                                                ) {
                                                    Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.cd_open_navigation_menu))
                                                }
                                            }
                                        },
                                        actions = {
                                            if (selectedTab == AppTab.Timetable) {
                                                if (timetableTargets.size > 1) {
                                                    TimetableTargetDropdown(
                                                        options = timetableTargets.map { it.label },
                                                        selectedIndex = selectedTimetableTargetIndex,
                                                        onSelectedIndexChange = { index ->
                                                            val target = timetableTargets[index]
                                                            selectedTimetableAcademicYear = target.academicYear
                                                            selectedTimetableTerm = target.timetableTerm
                                                        }
                                                    )
                                                }
                                                // 学期選択と試験時間割の間に、配信時間割の手動取り込みを置く。鶴岡高専モードだけで表示する。
                                                if (uiState.usageMode?.mode == jp.linkserver.nittcsc.data.SchedulerUsageMode.NITTC.name) {
                                                    // シミュレーション中は実際の時間割を変更する取り込みを使えないようにする。
                                                    SktjfImportAction(onClick = { showSktjfImport = true }, enabled = !simulatingYear)
                                                }
                                                if (uiState.settings?.enableExamTimetable == true) AppIconButton(onClick = { showExamTimetablePeriods = true }) {
                                                    ExamTimetableEntryIcon()
                                                }
                                            }
                                            if (showTaskPlanActions) {
                                                AppIconButton(
                                                    onClick = { showTaskPlanCalendar = true }
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Search,
                                                        contentDescription = stringResource(R.string.cd_open_task_search),
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            if (selectedTab == AppTab.Output) {
                                                if (uiState.appUpdate.notificationUpdate != null) {
                                                    AppUpdateAction(state = uiState.appUpdate, onClick = {
                                                        viewModel.hideUpdateBanner()
                                                        showUpdatePrompt = true
                                                    })
                                                }
                                                if (uiState.settings?.enableLocalAi == true) {
                                                    AppIconButton(onClick = { showVlmImport = true }) {
                                                        Icon(Icons.Filled.AutoFixHigh, contentDescription = stringResource(R.string.cd_ai_import))
                                                    }
                                                }
                                                MainSharingActions(
                                                    showSyncButton = uiState.settings?.showSyncButton ?: false,
                                                    onOpenSync = { showSync = true },
                                                    onOpenQrShare = { showQrShare = true },
                                                    onOpenSettings = { showSettings = true }
                                                )
                                            } else {
                                                MainActionsOverflowMenu(
                                                    showAiImport = uiState.settings?.enableLocalAi == true,
                                                    showSyncButton = uiState.settings?.showSyncButton ?: false,
                                                    onOpenAiImport = { showVlmImport = true },
                                                    onOpenSync = { showSync = true },
                                                    onOpenQrShare = { showQrShare = true },
                                                    onOpenSettings = { showSettings = true }
                                                )
                                            }
                                        }
                                    )
                                },
                                bottomBar = {
                                    if (!useDrawerNavigation && !useNavigationRail) {
                                        AppBottomNavigation {
                                            AppTab.entries.forEach { tab ->
                                                // 統合ビューが有効な場合、Plans タブを非表示
                                                if (unifyTaskPlanView && tab == AppTab.Plans) return@forEach
                                                
                                                val isSelected = selectedTab == tab
                                                val tabLabel = when {
                                                    unifyTaskPlanView && tab == AppTab.Tasks -> "ToDo"
                                                    LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE &&
                                                        tab == AppTab.Timetable -> stringResource(R.string.tab_timetable_m3e)
                                                    tab == AppTab.AbTable && !LocalAbTimetableEnabled.current -> stringResource(R.string.tab_school_days)
                                                    else -> stringResource(tab.labelRes)
                                                }
                                                AppBottomNavigationItem(
                                                    selected = isSelected,
                                                    onClick = {
                                                        clearTransientTabNavigation()
                                                        selectedTab = tab
                                                    },
                                                    selectedIndicatorColor = selectedTabHighlight,
                                                    contentDescription = tabLabel,
                                                    icon = {
                                                        Icon(
                                                            imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                                            contentDescription = tabLabel,
                                                            modifier = if (!isSelected && tab == AppTab.Plans) {
                                                                Modifier.offset(x = (-0.5).dp)
                                                            } else {
                                                                Modifier
                                                            }
                                                        )
                                                    },
                                                    label = { Text(tabLabel, maxLines = 1) }
                                                )
                                            }
                                        }
                                    }
                                }
                            ) { padding ->
                                if (useNavigationRail) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(padding)
                                    ) {
                                        AdaptiveAppNavigationRail(
                                            selectedTab = selectedTab,
                                            unifyTaskPlanView = unifyTaskPlanView,
                                            selectedIndicatorColor = selectedTabHighlight,
                                            onSelectTab = { tab ->
                                                clearTransientTabNavigation()
                                                selectedTab = tab
                                            }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                        ) {
                                            tabContent(PaddingValues(0.dp))
                                        }
                                    }
                                } else {
                                    tabContent(padding)
                                }
                            }
                        }

                        if (showTaskCalendarSyncDialog) {
                            AlertDialog(
                                onDismissRequest = { showTaskCalendarSyncDialog = false },
                                title = { Text(stringResource(R.string.dialog_sync_tasks_to_calendar_title)) },
                                text = { Text(stringResource(R.string.dialog_sync_tasks_to_calendar_message)) },
                                confirmButton = {
                                    TextButton(onClick = {
                                        showTaskCalendarSyncDialog = false
                                        syncItemsToCalendarManually(selectedTab)
                                    }) {
                                        Text(stringResource(R.string.btn_ok))
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showTaskCalendarSyncDialog = false }) {
                                        Text(stringResource(R.string.btn_cancel))
                                    }
                                }
                            )
                        }

                        if (useDrawerNavigation) {
                            BackHandler(enabled = drawerState.isOpen) {
                                drawerScope.launch { drawerState.close() }
                            }

                            ModalNavigationDrawer(
                                drawerState = drawerState,
                                drawerContent = {
                                    ModalDrawerSheet {
                                        Text(
                                            text = stringResource(R.string.app_name),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
                                        )

                                        AppTab.entries.forEach { tab ->
                                            val isSelected = selectedTab == tab
                                            val unifyTaskPlanView = uiState.settings?.unifyTaskPlanView ?: false
                                            // 統合ビューが有効な場合、Plans タブを非表示
                                            if (unifyTaskPlanView && tab == AppTab.Plans) return@forEach
                                            val tabLabel = if (unifyTaskPlanView && tab == AppTab.Tasks)
                                                "ToDo"
                                            else
                                                stringResource(if (tab == AppTab.AbTable && !LocalAbTimetableEnabled.current) R.string.tab_school_days else tab.labelRes)
                                            NavigationDrawerItem(
                                                label = { Text(tabLabel) },
                                                selected = isSelected,
                                                colors = NavigationDrawerItemDefaults.colors(
                                                    selectedContainerColor = selectedTabHighlight
                                                ),
                                                icon = {
                                                    Icon(
                                                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = null
                                                    )
                                                },
                                                onClick = {
                                                    clearTransientTabNavigation()
                                                    selectedTab = tab
                                                    drawerScope.launch { drawerState.close() }
                                                }
                                            )
                                        }
                                    }
                                }
                            ) {
                                appScaffold()
                            }
                        } else {
                            appScaffold()
                        }
                    }
                }
            }
        }

        // メイン画面以外にも同じ通知を表示する。遷移中もHostを二重に配置しない。
        if (currentScreenResource != "main") {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        AnimatedVisibility(
            visible = currentScreenResource == "main" && activeTutorialHint != null,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(start = 12.dp, top = 64.dp, end = 12.dp)
                .widthIn(max = 420.dp),
            enter = fadeIn() + slideInVertically { -it / 3 },
            exit = fadeOut() + slideOutVertically { -it / 3 }
        ) {
            activeTutorialHint?.let { hint ->
                TutorialHintCard(
                    message = stringResource(
                        when (hint) {
                            TutorialHintKind.SEMESTER_SWITCH ->
                                R.string.tutorial_semester_switch
                            TutorialHintKind.EXAM_BUTTON_FIRST_VISIT ->
                                R.string.tutorial_exam_button_first_visit
                            TutorialHintKind.EXAM_LABEL_CREATED ->
                                R.string.tutorial_exam_label_created
                            TutorialHintKind.LESSON_LONG_PRESS ->
                                R.string.tutorial_lesson_long_press
                            TutorialHintKind.AB_MULTI_DAY_DRAG ->
                                if (LocalAbTimetableEnabled.current) R.string.tutorial_ab_multi_day_drag else R.string.tutorial_school_days_drag
                            TutorialHintKind.AB_CUSTOM_LONG_PRESS ->
                                R.string.tutorial_ab_custom_long_press
                        }
                    ),
                    icon = if (
                        hint == TutorialHintKind.SEMESTER_SWITCH ||
                        hint == TutorialHintKind.LESSON_LONG_PRESS ||
                        hint == TutorialHintKind.AB_MULTI_DAY_DRAG ||
                        hint == TutorialHintKind.AB_CUSTOM_LONG_PRESS
                    ) {
                        Icons.Filled.EditCalendar
                    } else {
                        Icons.Filled.Quiz
                    },
                    actionLabel = if (hint == TutorialHintKind.EXAM_LABEL_CREATED) {
                        stringResource(R.string.btn_open_timetable_edit)
                    } else {
                        null
                    },
                    onAction = if (hint == TutorialHintKind.EXAM_LABEL_CREATED) {
                        {
                            clearTransientTabNavigation()
                            selectedTab = AppTab.Timetable
                            activeTutorialHint = null
                        }
                    } else {
                        null
                    },
                    onDismiss = { activeTutorialHint = null }
                )
            }
        }

        jp.linkserver.goldy.compose.UpdateNotificationBanner(
            state=uiState.appUpdate.copy(showBanner=uiState.appUpdate.showBanner && !showUpdatePrompt),
            onOpenDetails={viewModel.hideUpdateBanner();showUpdatePrompt=true},
            onHideBanner=viewModel::hideUpdateBanner,
            modifier=Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal=16.dp,vertical=12.dp),
            strings=goldyNotificationStrings())
    }
}
}

@Composable
private fun TutorialHintCard(
    message: String,
    icon: ImageVector,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 10.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.padding(top = 2.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (actionLabel != null && onAction != null) {
                        TextButton(onClick = onAction) {
                            Text(actionLabel)
                        }
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.btn_got_it))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenHeadline(title: String, subtitle: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

private fun SchedulerUiState.preparedNextAcademicYear(): Int? {
    val activeYear = settings?.activeAcademicYear?.takeIf { it > 0 } ?: return null
    val nextYear = activeYear + 1
    return nextYear.takeIf { candidate ->
        lessons.keys.any { key ->
            key.academicYear == candidate && key.timetableTerm == TimetableTerm.FIRST
        }
    }
}

private data class TimetableEditTarget(
    val academicYear: Int,
    val timetableTerm: TimetableTerm,
    val label: String
)

@Composable
private fun TimetableInputScreen(
    modifier: Modifier,
    state: SchedulerUiState,
    timetableTarget: TimetableEditTarget,
    useLargeScreenLayout: Boolean,
    onSelectDay: (Int) -> Unit,
    onSaveTimedLesson: suspend (jp.linkserver.nittcsc.sktjf.SktjfVisibleExtra, jp.linkserver.nittcsc.sktjf.SktjfExtraLessonDraft) -> Boolean,
    onSelectSktjfCourse: suspend (jp.linkserver.nittcsc.data.SktjfSelectionGroupEntity, String?) -> Boolean,
    onAutoSaveLesson: (Int, TimetableTerm, Int, Int, LessonDraft, LessonEntity?) -> Unit,
    onSaveLesson: (Int, TimetableTerm, Int, Int, LessonDraft, LessonEntity?, Boolean) -> Unit
) {
    val dayLabels = listOf(
        DayOfWeek.MONDAY.value to R.string.weekday_monday,
        DayOfWeek.TUESDAY.value to R.string.weekday_tuesday,
        DayOfWeek.WEDNESDAY.value to R.string.weekday_wednesday,
        DayOfWeek.THURSDAY.value to R.string.weekday_thursday,
        DayOfWeek.FRIDAY.value to R.string.weekday_friday
    )
    val dayButtonLabels = listOf(
        stringResource(R.string.weekday_monday),
        stringResource(R.string.weekday_tuesday),
        stringResource(R.string.weekday_wednesday),
        stringResource(R.string.weekday_thursday),
        stringResource(R.string.weekday_friday)
    )

    Column(modifier = modifier.fillMaxSize()) {
        // 曜日タブ（スクロールしても常に表示）
        if (LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                AppConnectedButtonGroup(
                    options = dayButtonLabels,
                    selectedIndex = dayLabels.indexOfFirst {
                        it.first == state.selectedDayOfWeek
                    }.coerceAtLeast(0),
                    onSelectedIndexChange = { index -> onSelectDay(dayLabels[index].first) }
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                dayLabels.forEach { (dayValue, labelRes) ->
                    val selected = state.selectedDayOfWeek == dayValue
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectDay(dayValue) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 10.dp)
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        val classSlots = remember(state.settings) { state.settings.toClassSlots() }
        val lessonEditor: @Composable (ClassSlot, Modifier) -> Unit = { slot, cardModifier ->
            val lesson = state.lessons[
                LessonKey(
                    timetableTarget.academicYear,
                    timetableTarget.timetableTerm,
                    state.selectedDayOfWeek,
                    slot.index
                )
            ]
            val alternatives = state.sktjfTimedSchedule?.alternativesFor(timetableTarget.academicYear,
                timetableTarget.timetableTerm, state.selectedDayOfWeek, slot.index + 1).orEmpty()
            val electiveGroups = state.sktjfElectiveSchedule?.groupsFor(timetableTarget.academicYear,
                timetableTarget.timetableTerm, state.selectedDayOfWeek, slot.index + 1).orEmpty()
            Column(modifier = cardModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LessonEditorCard(
                modifier = Modifier.fillMaxWidth(),
                title = slot.label,
                lesson = lesson,
                linkedSubjects = if (lesson == null) emptyList() else
                    state.tasks.filter { it.lessonId == lesson.id && it.extraLessonId == null }.map { it.subject } +
                    state.plans.filter { it.lessonId == lesson.id && it.extraLessonId == null }.map { it.subject },
                onAutoSave = { draft, original ->
                    onAutoSaveLesson(
                        timetableTarget.academicYear,
                        timetableTarget.timetableTerm,
                        state.selectedDayOfWeek,
                        slot.index,
                        draft, original
                    )
                },
                onSave = { draft, original, follow ->
                    onSaveLesson(
                        timetableTarget.academicYear,
                        timetableTarget.timetableTerm,
                        state.selectedDayOfWeek,
                        slot.index,
                        draft, original, follow
                    )
                }
            )
            TimedAlternativeEditors((alternatives + electiveGroups.flatMap { it.options }).distinctBy { it.id }, state.tasks, state.plans, onSaveTimedLesson)
            SktjfElectiveEditor(electiveGroups, onSelectSktjfCourse)
            }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val columnCount = adaptiveEditorColumnCount(
                availableWidthDp = maxWidth.value.toInt(),
                enabled = useLargeScreenLayout
            )
            val slotRows = remember(classSlots, columnCount) { classSlots.chunked(columnCount) }
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(slotRows, key = { row -> row.first().index }) { row ->
                    EqualHeightEditorRow(
                        items = row,
                        columnCount = columnCount,
                        itemContent = lessonEditor
                    )
                }
            }
        }
    }
}

@Composable
internal fun LessonEditorCard(
    modifier: Modifier = Modifier,
    title: String,
    lesson: LessonEntity?,
    linkedSubjects: List<String> = emptyList(),
    onAutoSave: (LessonDraft, LessonEntity?) -> Unit,
    onSave: (LessonDraft, LessonEntity?, Boolean) -> Unit
) {
    // 授業切り替え時は最初の描画から新しい入力状態を使う。
    // 描画後の一括代入による再コンポーズ・再計測が曜日Morphと競合するのを避ける。
    var mode by remember(lesson?.id, title) { mutableStateOf(lesson?.mode ?: LessonMode.WEEKLY) }
    var weeklySubject by remember(lesson?.id, title) { mutableStateOf(lesson?.weeklySubject.orEmpty()) }
    var weeklyTeacher by remember(lesson?.id, title) { mutableStateOf(lesson?.weeklyTeacher.orEmpty()) }
    var weeklyLocation by remember(lesson?.id, title) { mutableStateOf(lesson?.weeklyLocation.orEmpty()) }
    var aSubject by remember(lesson?.id, title) { mutableStateOf(lesson?.aSubject.orEmpty()) }
    var aTeacher by remember(lesson?.id, title) { mutableStateOf(lesson?.aTeacher.orEmpty()) }
    var aLocation by remember(lesson?.id, title) { mutableStateOf(lesson?.aLocation.orEmpty()) }
    var bSubject by remember(lesson?.id, title) { mutableStateOf(lesson?.bSubject.orEmpty()) }
    var bTeacher by remember(lesson?.id, title) { mutableStateOf(lesson?.bTeacher.orEmpty()) }
    var bLocation by remember(lesson?.id, title) { mutableStateOf(lesson?.bLocation.orEmpty()) }
    var originalLesson by remember(lesson?.id, title) { mutableStateOf(lesson) }
    var pendingSubjectRename by remember(lesson?.id, title) { mutableStateOf<LessonDraft?>(null) }
    var subjectFocused by remember(lesson?.id, title) { mutableStateOf(false) }
    fun currentDraft() = LessonDraft(mode = mode, weeklySubject = weeklySubject, weeklyTeacher = weeklyTeacher,
        weeklyLocation = weeklyLocation, aSubject = aSubject, aTeacher = aTeacher, aLocation = aLocation,
        bSubject = bSubject, bTeacher = bTeacher, bLocation = bLocation)
    fun needsRenameConfirmation(draft: LessonDraft): Boolean {
        val original = originalLesson ?: return false
        return linkedSubjects.any { subject ->
            val rename = jp.linkserver.nittcsc.logic.linkedLessonSubjectRename(original, draft, subject)
            rename != null && !jp.linkserver.nittcsc.logic.isClearlyRelatedSubjectRename(rename.first, rename.second)
        }
    }
    fun subjectFocusChanged(focused: Boolean) {
        val lostFocus = subjectFocused && !focused
        subjectFocused = focused
        if (lostFocus && pendingSubjectRename == null) {
            val draft = currentDraft()
            if (needsRenameConfirmation(draft)) pendingSubjectRename = draft
        }
    }
    fun saveDraft(draft: LessonDraft, follow: Boolean) {
        val original = originalLesson
        onSave(draft, original, follow)
        originalLesson = original?.copy(mode = draft.mode, weeklySubject = draft.weeklySubject,
            weeklyTeacher = draft.weeklyTeacher, weeklyLocation = draft.weeklyLocation,
            aSubject = draft.aSubject, aTeacher = draft.aTeacher, aLocation = draft.aLocation,
            bSubject = draft.bSubject, bTeacher = draft.bTeacher, bLocation = draft.bLocation)
    }

    // 入力があるたびに500ms後に自動保存
    val isInitialized = remember(lesson?.id, title) { mutableStateOf(false) }
    LaunchedEffect(
        lesson?.id, title,
        mode, weeklySubject, weeklyTeacher, weeklyLocation,
        aSubject, aTeacher, aLocation, bSubject, bTeacher, bLocation
    ) {
        if (!isInitialized.value) { isInitialized.value = true; return@LaunchedEffect }
        kotlinx.coroutines.delay(500)
        onAutoSave(
            LessonDraft(
                mode = mode,
                weeklySubject = weeklySubject, weeklyTeacher = weeklyTeacher, weeklyLocation = weeklyLocation,
                aSubject = aSubject, aTeacher = aTeacher, aLocation = aLocation,
                bSubject = bSubject, bTeacher = bTeacher, bLocation = bLocation
            ), originalLesson
        )
    }

    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
    )

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = timetableLessonContainerColor()),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 校時バッジ
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = title,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold
                )
            }

            if (mode == LessonMode.WEEKLY) {
                Text(
                    stringResource(R.string.label_subject_name),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextField(
                    value = weeklySubject,
                    onValueChange = { weeklySubject = it },
                    placeholder = { Text(stringResource(R.string.placeholder_not_set), style = MaterialTheme.typography.titleMedium) },
                    textStyle = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth().onFocusChanged { subjectFocusChanged(it.isFocused) },
                    singleLine = true,
                    colors = fieldColors
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = weeklyTeacher,
                        onValueChange = { weeklyTeacher = it },
                        placeholder = { Text(stringResource(R.string.placeholder_teacher)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        colors = fieldColors
                    )
                    TextField(
                        value = weeklyLocation,
                        onValueChange = { weeklyLocation = it },
                        placeholder = { Text(stringResource(R.string.placeholder_location)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        colors = fieldColors
                    )
                }
            } else {
                // A セクション: A: ラベルを左端に固定、右側に授業名+担当/場所
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "A",
                        modifier = Modifier.width(32.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextField(
                            value = aSubject,
                            onValueChange = { aSubject = it },
                            placeholder = { Text(stringResource(R.string.placeholder_not_set), style = MaterialTheme.typography.titleMedium) },
                            textStyle = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.fillMaxWidth().onFocusChanged { subjectFocusChanged(it.isFocused) },
                            singleLine = true,
                            colors = fieldColors
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextField(
                                value = aTeacher,
                                onValueChange = { aTeacher = it },
                                placeholder = { Text(stringResource(R.string.placeholder_teacher)) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                colors = fieldColors
                            )
                            TextField(
                                value = aLocation,
                                onValueChange = { aLocation = it },
                                placeholder = { Text(stringResource(R.string.placeholder_location)) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                colors = fieldColors
                            )
                        }
                    }
                }

                // B セクション
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "B",
                        modifier = Modifier.width(32.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextField(
                            value = bSubject,
                            onValueChange = { bSubject = it },
                            placeholder = { Text(stringResource(R.string.placeholder_not_set), style = MaterialTheme.typography.titleMedium) },
                            textStyle = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.fillMaxWidth().onFocusChanged { subjectFocusChanged(it.isFocused) },
                            singleLine = true,
                            colors = fieldColors
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextField(
                                value = bTeacher,
                                onValueChange = { bTeacher = it },
                                placeholder = { Text(stringResource(R.string.placeholder_teacher)) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                colors = fieldColors
                            )
                            TextField(
                                value = bLocation,
                                onValueChange = { bLocation = it },
                                placeholder = { Text(stringResource(R.string.placeholder_location)) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                colors = fieldColors
                            )
                        }
                    }
                }
            }

            HorizontalDivider()

            // 下部: 隔週チェックボックス + 保存
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (LocalAbTimetableEnabled.current) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = mode == LessonMode.ALTERNATING,
                        onCheckedChange = { mode = if (it) LessonMode.ALTERNATING else LessonMode.WEEKLY }
                    )
                    Text(stringResource(R.string.label_alternating), style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(
                    onClick = {
                        val draft = currentDraft()
                        if (needsRenameConfirmation(draft)) pendingSubjectRename = draft else saveDraft(draft, false)
                    }
                ) {
                    Text(stringResource(R.string.btn_save))
                }
            }
        }
    }
    pendingSubjectRename?.let { draft ->
        AlertDialog(onDismissRequest = { pendingSubjectRename = null },
            title = { Text(stringResource(R.string.lesson_rename_related_title)) },
            text = { Text(stringResource(R.string.lesson_rename_related_message)) },
            confirmButton = { TextButton(onClick = { pendingSubjectRename = null; saveDraft(draft, true) }) {
                Text(stringResource(R.string.lesson_rename_related_confirm))
            } },
            dismissButton = { TextButton(onClick = { pendingSubjectRename = null; saveDraft(draft, false) }) {
                Text(stringResource(R.string.lesson_rename_related_keep))
            } })
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun OutputScreen(
    modifier: Modifier,
    state: SchedulerUiState,
    dayTypeForDate: (LocalDate) -> DayType,
    dayTypeEntityForDate: (LocalDate) -> DayTypeEntity?,
    resolveLesson: (LocalDate, Int) -> ResolvedLesson?,
    resolveOriginalLesson: (LocalDate, Int) -> ResolvedLesson?,
    onSaveSktjfExtra: (suspend (jp.linkserver.nittcsc.sktjf.SktjfVisibleExtra, jp.linkserver.nittcsc.sktjf.SktjfExtraLessonDraft) -> Boolean)? = null,
    onRecordNittcYearOutcome: (suspend (Int, jp.linkserver.nittcsc.data.UsageModeEntity?, jp.linkserver.nittcsc.data.NittcProfileEntity?, jp.linkserver.nittcsc.data.NittcYearTransitionEntity?, jp.linkserver.nittcsc.data.NittcYearOutcome) -> Boolean)? = null,
    onSaveNittcYearAffiliation: (suspend (Int, jp.linkserver.nittcsc.data.UsageModeEntity?, jp.linkserver.nittcsc.data.NittcProfileEntity?, jp.linkserver.nittcsc.data.NittcYearTransitionEntity?, jp.linkserver.nittcsc.data.NittcProfileEntity?, jp.linkserver.nittcsc.data.NittcProfileEntity) -> Boolean)? = null,
    changedLessonForDate: (LocalDate, Int) -> ChangedLessonEntity?,
    lessonNotes: List<LessonNoteEntity>,
    onShiftDate: (Long) -> Unit,
    onPickDate: (LocalDate) -> Unit,
    requestedDayViewEpochDay: Long?,
    onRequestedDayViewHandled: () -> Unit,
    requestedSlotIndex: Int?,
    onRequestedSlotHandled: () -> Unit,
    onOpenLessonSearch: () -> Unit,
    onSaveLessonOverride: (LocalDate, Int, DayType) -> Unit,
    onClearLessonOverride: (LocalDate) -> Unit,
    onUpdateHolidaySpecialLabel: (LocalDate, HolidaySpecialLabel?) -> Unit,
    onOpenTask: (TaskEntity) -> Unit,
    onOpenPlan: (PlanEntity) -> Unit,
    onAddFromLesson: ((subject: String, teacher: String, isPlan: Boolean, date: LocalDate, time: LocalTime, isExamSlot: Boolean, lessonId: Long?, extraLessonId: String?) -> Unit)? = null,
    onAddFromExtra: ((jp.linkserver.nittcsc.sktjf.SktjfVisibleExtra, Boolean, LocalDate, LocalTime) -> Unit)? = null,
    onSetLessonCancelled: (LocalDate, Int, Boolean) -> Unit,
    onEditChangedLesson: (LocalDate, Int) -> Unit,
    onSaveLessonNote: (LocalDate, Int, String) -> Unit,
    onDeleteLessonNote: (LocalDate, Int) -> Unit,
    onSaveExamMemo: (LocalDate, Int, String) -> Unit,
    isLessonCancelled: (LocalDate, Int) -> Boolean,
    onLessonDayVisibilityChanged: (Boolean) -> Unit,
    examEntryAppearance: ExamTimetableEntryAppearance? = null,
    onOpenExamTimetable: (LocalDate) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val useExpressiveDesign = LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE
    val today = rememberCurrentDate()
    fun timedSlotManaged(date: LocalDate, slotIndex: Int): Boolean {
        val day = state.dayTypeEntities[date]
        val type = day?.overrideLessonDayType ?: day?.dayType ?: dayTypeForDate(date)
        val cycle = if (type == DayType.B) jp.linkserver.nittcsc.sktjf.SktjfCycle.B else jp.linkserver.nittcsc.sktjf.SktjfCycle.A
        val term = timetableTermForDate(date, state.settings?.enableSemesterTimetables == true,
            state.settings?.secondTermStartMonth ?: 10, state.settings?.secondTermStartDay ?: 1)
        return state.sktjfTimedSchedule?.manages(academicYearForDate(date), term,
            day?.overrideLessonDayOfWeek ?: date.dayOfWeek.value, slotIndex + 1, cycle) == true
    }
    fun unresolvedElectiveOptions(date: LocalDate, slotIndex: Int): List<jp.linkserver.nittcsc.sktjf.SktjfVisibleExtra> {
        val day = state.dayTypeEntities[date]
        val type = day?.overrideLessonDayType ?: day?.dayType ?: dayTypeForDate(date)
        if (type == DayType.HOLIDAY || isLessonCancelled(date, slotIndex) || state.changedLessons.containsKey(date to slotIndex)) return emptyList()
        val cycle = if (type == DayType.B) jp.linkserver.nittcsc.sktjf.SktjfCycle.B else jp.linkserver.nittcsc.sktjf.SktjfCycle.A
        val term = timetableTermForDate(date, state.settings?.enableSemesterTimetables == true,
            state.settings?.secondTermStartMonth ?: 10, state.settings?.secondTermStartDay ?: 1)
        val result = state.sktjfElectiveSchedule?.resolve(academicYearForDate(date),term,
            day?.overrideLessonDayOfWeek ?: date.dayOfWeek.value,slotIndex+1,date,cycle)
        return if (result is jp.linkserver.nittcsc.sktjf.SktjfElectiveSlotResult.Managed &&
            (result.resolution is jp.linkserver.nittcsc.sktjf.SktjfElectiveResolution.Undecided ||
                result.resolution is jp.linkserver.nittcsc.sktjf.SktjfElectiveResolution.NeedsReview)) result.options else emptyList()
    }
    // 所属の案内は年度の切り替えを判定する日付（シミュレーション中は仮想的な日付）で決める。
    val affiliationDate = rememberAffiliationDate()
    val upcomingAnnounced = rememberUpcomingAffiliationAnnounced(affiliationDate)
    val missingAffiliation = jp.linkserver.nittcsc.logic.missingNittcAffiliation(
        state.usageMode?.mode?.let { name -> jp.linkserver.nittcsc.data.SchedulerUsageMode.entries.firstOrNull { it.name == name } },
        state.nittcProfiles, affiliationDate, upcomingAnnounced, state.nittcYearTransitions)
    var showAffiliationSettings by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(missingAffiliation) { if (missingAffiliation == null) showAffiliationSettings = false }
    if (showAffiliationSettings && missingAffiliation != null && onRecordNittcYearOutcome != null && onSaveNittcYearAffiliation != null) {
        NittcYearTransitionDialog(missingAffiliation, state.usageMode, state.nittcProfiles, state.nittcYearTransitions,
            onRecordNittcYearOutcome, onSaveNittcYearAffiliation, { showAffiliationSettings = false },
            announced = upcomingAnnounced && missingAffiliation == academicYearForDate(affiliationDate) + 1)
    }
    val defaultWeekFocusDate = remember(today) {
        when (today.dayOfWeek) {
            DayOfWeek.SATURDAY -> today.plusDays(2)
            DayOfWeek.SUNDAY -> today.plusDays(1)
            else -> today
        }
    }
    val selectedDate = state.selectedResultDate
    var displayMode by rememberSaveable { mutableStateOf(OutputDisplayMode.DAY) }
    LaunchedEffect(requestedDayViewEpochDay) {
        if (requestedDayViewEpochDay != null) {
            displayMode = OutputDisplayMode.DAY
            onRequestedDayViewHandled()
        }
    }
    val isTodayWeekend = today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY
    val currentWeekReferenceDate = if (isTodayWeekend) defaultWeekFocusDate else today
    val weekDisplayReferenceDate = if (
        displayMode == OutputDisplayMode.WEEK &&
        selectedDate == today &&
        isTodayWeekend
    ) {
        currentWeekReferenceDate
    } else {
        selectedDate
    }
    val dateNavigationBase = if (displayMode == OutputDisplayMode.WEEK) {
        weekDisplayReferenceDate
    } else {
        selectedDate
    }
    val dayType = dayTypeForDate(selectedDate)
    val weekStart = weekDisplayReferenceDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weekDates = remember(weekDisplayReferenceDate) { (0L..4L).map { weekStart.plusDays(it) } }
    val tasksByDueDate = remember(state.tasks) { state.tasks.groupBy { it.dueDate } }
    val plansByDueDate = remember(state.plans) { state.plans.groupBy { it.dueDate } }
    val isCurrentRangeToday = remember(displayMode, selectedDate, weekDates, today, useExpressiveDesign) {
        if (displayMode == OutputDisplayMode.DAY) selectedDate == today
        else weekDates.contains(if (useExpressiveDesign) today else currentWeekReferenceDate)
    }
    val displayModeIndicatorOffset by animateDpAsState(
        targetValue = if (displayMode == OutputDisplayMode.DAY) 0.dp else 42.dp,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "DisplayModeIndicatorOffset"
    )
    val showCurrentTimeMarker = state.settings?.showCurrentTimeMarker ?: false
    val lessonNotesEnabled = true
    val shiftUnit = if (displayMode == OutputDisplayMode.DAY) 1L else 7L
    val classSlots = remember(state.settings) { state.settings.toClassSlots() }
    val examLessonsByDate = remember(state.examLessons) {
        state.examLessons.values.groupBy { it.date }
    }
    val examDisplays = remember(state.settings?.enableExamTimetable, state.dayTypeEntities, examLessonsByDate) {
        state.dayTypeEntities.mapValues { (date, dayType) ->
            examTimetableDisplay(
                enabled = state.settings?.enableExamTimetable == true,
                label = dayType.holidaySpecialLabel,
                lessons = examLessonsByDate[date].orEmpty()
            )
        }
    }
    fun isExamScheduleDate(date: LocalDate) = examDisplays[date]?.let { it != ExamTimetableDisplay.NOT_EXAM } == true
    fun isExamTimetableUnset(date: LocalDate) = examDisplays[date] == ExamTimetableDisplay.UNSET
    var examSetupDateEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val examSetupDate = examSetupDateEpochDay?.let(LocalDate::ofEpochDay)
    if (examSetupDate != null && isExamTimetableUnset(examSetupDate)) {
        ExamTimetableSetupDialog(
            appearance = examEntryAppearance ?: ExamTimetableEntryAppearance(stringResource(R.string.app_name)),
            onDismiss = { examSetupDateEpochDay = null },
            onConfigure = {
                examSetupDateEpochDay = null
                onOpenExamTimetable(examSetupDate)
            }
        )
    }
    val onShowExamSetup: (LocalDate) -> Unit = { examSetupDateEpochDay = it.toEpochDay() }
    fun examSlotsForDate(date: LocalDate): List<ClassSlot> {
        val savedLessons = examLessonsByDate[date].orEmpty().sortedBy { it.slotIndex }
        if (savedLessons.isNotEmpty()) {
            return savedLessons.map { lesson ->
                ClassSlot(
                    index = lesson.slotIndex,
                    label = formatExamPeriodLabel(
                        lesson.slotIndex,
                        state.settings?.periodLabelStyle ?: jp.linkserver.nittcsc.logic.PeriodLabelStyle.PAIR_KOSHI
                    ),
                    start = LocalTime.of(lesson.startHour, lesson.startMinute),
                    end = LocalTime.of(lesson.endHour, lesson.endMinute)
                )
            }
        }
        val settings = state.settings ?: return classSlots
        return generateClassSlots(
            periodsPerDay = settings.examPeriodsPerDay,
            periodDurationMin = settings.examPeriodDurationMin,
            breakBetweenPeriodsMin = settings.examBreakBetweenPeriodsMin,
            lunchBreakMin = settings.examLunchBreakMin,
            firstPeriodStartHour = settings.examFirstPeriodStartHour,
            firstPeriodStartMinute = settings.examFirstPeriodStartMinute,
            periodLabelStyle = settings.periodLabelStyle.forExamTimetable(),
            lunchAfterPeriod = settings.examLunchAfterPeriod
        )
    }
    fun resolveExamLesson(date: LocalDate, slotIndex: Int): ResolvedLesson? {
        val lesson = state.examLessons[date to slotIndex] ?: return null
        if (lesson.subject.isBlank()) return null
        return ResolvedLesson(
            subject = lesson.subject,
            teacher = lesson.teacher,
            location = lesson.location.takeIf { it.isNotBlank() }
        )
    }
    val schoolSchedule = remember(state.settings, state.lessons, state.dayTypeEntities,
        state.changedLessons, state.cancelledLessons, state.examLessons, state.examDaySchedules,
        state.usageMode, state.sktjfExtraResolver, state.sktjfTimedSchedule, state.sktjfElectiveSchedule) {
        state.settings?.let { settings ->
            EffectiveSchoolSchedule(settings, state.dayTypeEntities, state.lessons.values.toList(),
                state.changedLessons, state.cancelledLessons, state.examDaySchedules, examLessonsByDate,
                usageMode = state.usageMode?.mode?.let { runCatching { jp.linkserver.nittcsc.data.SchedulerUsageMode.valueOf(it) }.getOrNull() },
                extraResolver = state.sktjfExtraResolver, timedSchedule = state.sktjfTimedSchedule,
                electiveSchedule = state.sktjfElectiveSchedule)
        }
    }
    val todayCandidates = remember(schoolSchedule, today) { schoolSchedule?.lessonsOn(today).orEmpty() }
    val visibleDates = if (displayMode == OutputDisplayMode.DAY) {
        listOf(selectedDate)
    } else {
        weekDates
    }
    val hasVisibleLesson = visibleDates.any { date ->
        if (isExamScheduleDate(date)) {
            examSlotsForDate(date).any { slot -> resolveExamLesson(date, slot.index) != null }
        } else {
            dayTypeForDate(date) != DayType.HOLIDAY &&
                classSlots.any { slot -> resolveLesson(date, slot.index)?.subject?.isNotBlank() == true }
        }
    }
    LaunchedEffect(hasVisibleLesson) {
        onLessonDayVisibilityChanged(hasVisibleLesson)
    }
    val defaultViewConfiguration = LocalViewConfiguration.current
    val timetablePagerViewConfiguration = remember(defaultViewConfiguration) {
        object : ViewConfiguration by defaultViewConfiguration {
            override val touchSlop: Float = defaultViewConfiguration.touchSlop * 1.75f
        }
    }

    val departureMin = remember(state.settings, classSlots) {
        state.settings?.departureTime()?.let { it.hour * 60 + it.minute }
    }

    var showResultDatePicker by rememberSaveable { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            stickyHeader(key = "output-date-toolbar") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(vertical = 8.dp)
                ) {
                if (showResultDatePicker) {
                    val state = rememberDatePickerState(initialSelectedDateMillis = selectedDate.toEpochDay() * 86400000L)
                    DatePickerDialog(
                        onDismissRequest = { showResultDatePicker = false },
                        confirmButton = {
                            TextButton(onClick = {
                                state.selectedDateMillis?.let { onPickDate(LocalDate.ofEpochDay(it / 86400000L)) }
                                showResultDatePicker = false
                            }) { Text(stringResource(R.string.btn_save)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showResultDatePicker = false }) { Text(stringResource(R.string.btn_cancel)) }
                        }
                    ) { DatePicker(state = state) }
                }
                val dateBarColor = timetableDateBarColor(isCurrentRangeToday)
                AppFloatingToolbar(
                    containerColor = dateBarColor,
                    contentColor = if (useExpressiveDesign) MaterialTheme.colorScheme.onSurface
                        else androidx.compose.material3.contentColorFor(dateBarColor)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    timetableDisplayModeContainerColor(),
                                    CircleShape
                                )
                                .padding(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .offset(x = displayModeIndicatorOffset)
                                    .size(40.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primary,
                                        CircleShape
                                    )
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutputDisplayMode.entries.forEach { mode ->
                                    val selected = displayMode == mode
                                    val iconTint by animateColorAsState(
                                        targetValue = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                        label = "DisplayModeIconTint"
                                    )
                                    IconButton(
                                        onClick = {
                                            displayMode = mode
                                        },
                                        modifier = Modifier
                                            .size(40.dp)
                                    ) {
                                        if (mode == OutputDisplayMode.DAY) {
                                            Icon(
                                                painter = painterResource(R.drawable.calendar_view_day),
                                                contentDescription = stringResource(mode.labelRes),
                                                tint = iconTint
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.TableChart,
                                                contentDescription = stringResource(mode.labelRes),
                                                tint = iconTint
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        val selectedDayTypeEntity = dayTypeEntityForDate(selectedDate)
                        val selectedExamName = if (isExamScheduleDate(selectedDate)) {
                            state.examDaySchedules[selectedDate]?.examName?.trim()?.takeIf { it.isNotBlank() }
                        } else null
                        val shortFmt = remember { DateTimeFormatter.ofPattern("MM/dd") }
                        TimetableDateNavigation(
                            isWeekRange = displayMode == OutputDisplayMode.WEEK,
                            todayIndicatorDescription = if (useExpressiveDesign && isCurrentRangeToday) {
                                stringResource(if (displayMode == OutputDisplayMode.DAY) R.string.m3e_lesson_today
                                    else R.string.a11y_timetable_contains_today)
                            } else null,
                            dateLabel = if (displayMode == OutputDisplayMode.DAY) selectedDate.format(dateFormatter)
                                else "${weekDates.first().format(shortFmt)}-${weekDates.last().format(shortFmt)}",
                            detailLabel = if (displayMode == OutputDisplayMode.DAY) {
                                "${stringResource(dayOfWeekRes(selectedDate.dayOfWeek))} / ${
                                    selectedExamName ?: dayTypeDisplayText(
                                        dayType, selectedDayTypeEntity?.overrideLessonDayOfWeek,
                                        selectedDayTypeEntity?.holidaySpecialLabel
                                    )
                                }"
                            } else null,
                            onPrevious = { onPickDate(dateNavigationBase.minusDays(shiftUnit)) },
                            onNext = { onPickDate(dateNavigationBase.plusDays(shiftUnit)) },
                            onClick = { if (displayMode == OutputDisplayMode.DAY) showResultDatePicker = true },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onPickDate(today)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onOpenLessonSearch) {
                            Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.cd_search_timetable))
                        }
                    }
                }
                }
            }
        if (missingAffiliation != null && onRecordNittcYearOutcome != null && onSaveNittcYearAffiliation != null) item(key = "nittc-affiliation-reminder") {
            NittcAffiliationReminder(missingAffiliation) { showAffiliationSettings = true }
        }
        item {
                val pagerPageCount = 51
                val centerPage = pagerPageCount / 2
                var pagerAnchorDate by remember { mutableStateOf(dateNavigationBase) }
                var pagerDisplayMode by remember { mutableStateOf(displayMode) }
                var pendingPagerSelectedDateEpochDays by remember { mutableStateOf<List<Long>>(emptyList()) }
                val pagerState = rememberPagerState(
                    initialPage = centerPage,
                    pageCount = { pagerPageCount }
                )
                val pagerRenderAnchorDate = if (pagerDisplayMode != displayMode) {
                    dateNavigationBase
                } else {
                    pagerAnchorDate
                }

                LaunchedEffect(pagerState.settledPage) {
                    val pageDelta = pagerState.settledPage.toLong() - centerPage.toLong()
                    val settledDate = pagerAnchorDate.plusDays(pageDelta * shiftUnit)
                    val isWeekendCurrentWeekCenter =
                        pageDelta == 0L &&
                            displayMode == OutputDisplayMode.WEEK &&
                            selectedDate == today &&
                            isTodayWeekend &&
                            settledDate == currentWeekReferenceDate
                    if (isWeekendCurrentWeekCenter) return@LaunchedEffect
                    if (settledDate != selectedDate) {
                        val settledEpochDay = settledDate.toEpochDay()
                        pendingPagerSelectedDateEpochDays =
                            (pendingPagerSelectedDateEpochDays + settledEpochDay).takeLast(16)
                        onPickDate(settledDate)
                    }
                    if (pageDelta == 0L) return@LaunchedEffect

                    if (
                        pagerState.settledPage == 0 ||
                        pagerState.settledPage == pagerPageCount - 1
                    ) {
                        pagerAnchorDate = settledDate
                        pagerState.scrollToPage(centerPage)
                    }
                }

                LaunchedEffect(selectedDate, displayMode, dateNavigationBase) {
                    if (pagerDisplayMode != displayMode) {
                        pagerDisplayMode = displayMode
                        pagerAnchorDate = dateNavigationBase
                        pendingPagerSelectedDateEpochDays = emptyList()
                        if (pagerState.currentPage != centerPage) {
                            pagerState.scrollToPage(centerPage)
                        }
                        return@LaunchedEffect
                    }
                    val selectedEpochDay = selectedDate.toEpochDay()
                    if (selectedEpochDay in pendingPagerSelectedDateEpochDays) {
                        pendingPagerSelectedDateEpochDays =
                            pendingPagerSelectedDateEpochDays - selectedEpochDay
                        return@LaunchedEffect
                    }
                    if (pagerAnchorDate != dateNavigationBase) {
                        pagerAnchorDate = dateNavigationBase
                    }
                    if (pagerState.currentPage != centerPage) {
                        pagerState.scrollToPage(centerPage)
                    }
                }

                CompositionLocalProvider(LocalViewConfiguration provides timetablePagerViewConfiguration) {
                    HorizontalPager(
                        state = pagerState,
                        pageSpacing = 12.dp,
                        verticalAlignment = Alignment.Top,
                        beyondViewportPageCount = 1,
                        flingBehavior = PagerDefaults.flingBehavior(
                            state = pagerState,
                            pagerSnapDistance = PagerSnapDistance.atMost(1)
                        ),
                        key = { it },
                        modifier = Modifier.fillMaxWidth()
                    ) { page ->
                        val pageDelta = page.toLong() - centerPage.toLong()
                        val pageDate = pagerRenderAnchorDate.plusDays(pageDelta * shiftUnit)
                        val shouldRenderPageDetails = page == pagerState.settledPage

                        if (displayMode == OutputDisplayMode.DAY) {
                            val pageTasks = tasksByDueDate[pageDate].orEmpty()
                            val pagePlans = plansByDueDate[pageDate].orEmpty()
                            val isExamDate = isExamScheduleDate(pageDate)
                            val pageClassSlots = if (isExamDate) examSlotsForDate(pageDate) else classSlots
                            val extraLessons = remember(state.sktjfExtraResolver, state.sktjfTimedSchedule, state.dayTypeEntities, state.dayTypeMap,
                                state.settings, state.cancelledLessons, pageDate, isExamDate, pageClassSlots) {
                                if (isExamDate) emptyList() else {
                                    val effectiveDay = state.dayTypeEntities[pageDate]
                                        ?: DayTypeEntity(pageDate, dayTypeForDate(pageDate))
                                    pageClassSlots.flatMap { slot ->
                                        if (timedSlotManaged(pageDate, slot.index)) return@flatMap emptyList()
                                        state.sktjfExtraResolver?.lessonsOn(pageDate, slot.index + 1, effectiveDay,
                                            state.settings?.enableSemesterTimetables == true,
                                            state.settings?.secondTermStartMonth ?: 10,
                                            state.settings?.secondTermStartDay ?: 1).orEmpty().map { lesson ->
                                            Triple(slot, lesson, isLessonCancelled(pageDate, slot.index))
                                        }
                                    }
                                }
                            }
                            val examMemos = if (isExamDate) {
                                examLessonsByDate[pageDate]
                                    .orEmpty()
                                    .mapNotNull { lesson ->
                                        lesson.memo.trim().takeIf { it.isNotBlank() }?.let { lesson.slotIndex to it }
                                    }
                                    .toMap()
                            } else {
                                emptyMap()
                            }
                            TimetableDayPage(
                                date = pageDate,
                                candidates = todayCandidates,
                                showUpcoming = useExpressiveDesign && pageDate == today
                            ) {
                                SktjfAdditionalLessons(
                                    extraLessons, state.sktjfExtraDataError,
                                    pageTasks, pagePlans, onOpenTask, onOpenPlan,
                                    onAdd = onAddFromExtra?.let { add -> { lesson, isPlan, slot -> add(lesson, isPlan, pageDate, slot.start) } },
                                    onSave = onSaveSktjfExtra
                                )
                                DayScheduleTable(
                                    date = pageDate,
                                    dayType = dayTypeForDate(pageDate),
                                    resolveLesson = { date, slotIndex ->
                                        if (isExamDate && date == pageDate) {
                                            resolveExamLesson(date, slotIndex)
                                        } else {
                                            resolveLesson(date, slotIndex)
                                        }
                                    },
                                    resolveOriginalLesson = resolveOriginalLesson,
                                    resolveElectiveOptions = ::unresolvedElectiveOptions,
                                    changedLessonForDate = changedLessonForDate,
                                    tasks = pageTasks,
                                    plans = pagePlans,
                                    lessonNotes = lessonNotes,
                                    lessonNotesEnabled = lessonNotesEnabled,
                                    onOpenTask = onOpenTask,
                                    onOpenPlan = onOpenPlan,
                                    classSlots = pageClassSlots,
                                    arrivalMin = remember(schoolSchedule, pageDate) { schoolSchedule?.arrivalTime(pageDate) }
                                        ?.let { it.hour * 60 + it.minute },
                                    departureMin = if (isExamDate) null else departureMin,
                                    isExamSchedule = isExamDate,
                                    examTimetableUnset = isExamTimetableUnset(pageDate),
                                    onConfigureExamTimetable = { onShowExamSetup(pageDate) },
                                    examMemos = examMemos,
                                    showCurrentTimeMarker = showCurrentTimeMarker && pageDate == today,
                                    showTaskPlanDetails = shouldRenderPageDetails,
                                    onAddFromLesson = onAddFromLesson,
                                    onSetLessonCancelled = onSetLessonCancelled,
                                    onEditChangedLesson = onEditChangedLesson,
                                    onSaveLessonNote = onSaveLessonNote,
                                    onDeleteLessonNote = onDeleteLessonNote,
                                    onSaveExamMemo = onSaveExamMemo,
                                    isLessonCancelled = isLessonCancelled,
                                    requestedSlotIndex = if (pageDate == selectedDate) requestedSlotIndex else null,
                                    onRequestedSlotHandled = onRequestedSlotHandled,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            val pageWeekStart = pageDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                            val pageWeekDates = remember(pageDate) {
                                (0L..4L).map { pageWeekStart.plusDays(it) }
                            }
                            val pageWeekSlotsByDate = remember(
                                pageWeekDates,
                                classSlots,
                                state.settings,
                                state.dayTypeEntities,
                                state.examDaySchedules,
                                state.examLessons
                            ) {
                                pageWeekDates.associateWith { date ->
                                    if (isExamScheduleDate(date)) examSlotsForDate(date) else classSlots
                                }
                            }
                            val pageWeekClassSlots = remember(pageWeekSlotsByDate, classSlots) {
                                pageWeekSlotsByDate.values
                                    .flatten()
                                    .map { it.index }
                                    .distinct()
                                    .sorted()
                                    .mapNotNull { slotIndex ->
                                        classSlots.firstOrNull { it.index == slotIndex }
                                            ?: pageWeekSlotsByDate.values
                                                .asSequence()
                                                .flatten()
                                                .firstOrNull { it.index == slotIndex }
                                    }
                            }
                            val pageTasks = remember(pageWeekDates, tasksByDueDate) {
                                pageWeekDates.flatMap { tasksByDueDate[it].orEmpty() }
                            }
                            val pagePlans = remember(pageWeekDates, plansByDueDate) {
                                pageWeekDates.flatMap { plansByDueDate[it].orEmpty() }
                            }
                            WeekScheduleTable(
                                todayOverride = if (useExpressiveDesign) today else null,
                                dates = pageWeekDates,
                                dayTypeForDate = dayTypeForDate,
                                dayTypeEntityForDate = dayTypeEntityForDate,
                                resolveLesson = resolveLesson,
                                resolveElectiveOptions = ::unresolvedElectiveOptions,
                                resolveExtraLessons = { date, slotIndex ->
                                    val effectiveDay = state.dayTypeEntities[date] ?: DayTypeEntity(date, dayTypeForDate(date))
                                    if (timedSlotManaged(date, slotIndex)) emptyList() else state.sktjfExtraResolver?.lessonsOn(date, slotIndex + 1, effectiveDay,
                                        state.settings?.enableSemesterTimetables == true,
                                        state.settings?.secondTermStartMonth ?: 10,
                                        state.settings?.secondTermStartDay ?: 1).orEmpty()
                                },
                                extraLessonsInvalid = state.sktjfExtraDataError,
                                isExamScheduleDate = ::isExamScheduleDate,
                                isExamTimetableUnset = ::isExamTimetableUnset,
                                onConfigureExamTimetable = onShowExamSetup,
                                resolveExamLesson = ::resolveExamLesson,
                                examNameForDate = { date ->
                                    state.examDaySchedules[date]?.examName?.trim()?.takeIf { it.isNotBlank() }
                                },
                                examSlotForDate = { date, slotIndex ->
                                    pageWeekSlotsByDate[date]?.firstOrNull { it.index == slotIndex }
                                },
                                examMemoForDate = { date, slotIndex ->
                                    state.examLessons[date to slotIndex]?.memo?.trim()?.ifBlank { null }
                                },
                                resolveOriginalLesson = resolveOriginalLesson,
                                changedLessonForDate = changedLessonForDate,
                                tasks = pageTasks,
                                plans = pagePlans,
                                lessonNotes = lessonNotes,
                                lessonNotesEnabled = lessonNotesEnabled,
                                classSlots = pageWeekClassSlots,
                                showCurrentTimeMarker = showCurrentTimeMarker && pageWeekDates.contains(today),
                                onSaveLessonOverride = onSaveLessonOverride,
                                onClearLessonOverride = onClearLessonOverride,
                                onUpdateHolidaySpecialLabel = onUpdateHolidaySpecialLabel,
                                onAddFromLesson = onAddFromLesson,
                                onSetLessonCancelled = onSetLessonCancelled,
                                onEditChangedLesson = onEditChangedLesson,
                                onSaveLessonNote = onSaveLessonNote,
                                onDeleteLessonNote = onDeleteLessonNote,
                                onSaveExamMemo = onSaveExamMemo,
                                isLessonCancelled = isLessonCancelled,
                                onDayClick = { date ->
                                    onPickDate(date)
                                    displayMode = OutputDisplayMode.DAY
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun TaskPlanCalendarScreen(
    tasks: List<TaskEntity>,
    plans: List<PlanEntity>,
    showWeekdayOnDates: Boolean,
    dayTypeEntityForDate: (LocalDate) -> DayTypeEntity?,
    onBack: () -> Unit,
    onOpenTask: (TaskEntity) -> Unit,
    onOpenPlan: (PlanEntity) -> Unit
) {
    val today = LocalDate.now()
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val useTwoPaneCalendar =
        InternalFeatureFlags.ADAPTIVE_LARGE_SCREEN_LAYOUT &&
            shouldUseTwoPaneLayout(configuration.screenWidthDp)
    val firstDayOfWeek = remember(locale) {
        WeekFields.of(locale).firstDayOfWeek
    }
    val orderedDaysOfWeek = remember(firstDayOfWeek) {
        (0 until 7).map { offset ->
            DayOfWeek.of(((firstDayOfWeek.value - 1 + offset) % 7) + 1)
        }
    }
    val scope = rememberCoroutineScope()
    val monthPagerPageCount = 4_001
    val monthPagerCenterPage = monthPagerPageCount / 2
    val monthPagerAnchor = remember { YearMonth.from(today) }
    val monthPagerState = rememberPagerState(
        initialPage = monthPagerCenterPage,
        pageCount = { monthPagerPageCount }
    )
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchDisplayMode by rememberSaveable { mutableStateOf(SearchDisplayMode.CALENDAR) }
    val searchTokens = remember(searchQuery) { tokenizeSearchQuery(searchQuery) }
    val filteredTasks = remember(tasks, searchTokens) {
        if (searchTokens.isEmpty()) tasks else tasks.filter { it.matchesTaskPlanSearch(searchTokens) }
    }
    val filteredPlans = remember(plans, searchTokens) {
        if (searchTokens.isEmpty()) plans else plans.filter { it.matchesTaskPlanSearch(searchTokens) }
    }
    val listEntrySections = remember(filteredTasks, filteredPlans) {
        val entries = buildList {
            filteredTasks.forEach { task ->
                add(
                    TaskPlanSearchListEntry(
                        dueDate = task.dueDate,
                        dueHour = task.dueHour,
                        dueMinute = task.dueMinute,
                        task = task
                    )
                )
            }
            filteredPlans.forEach { plan ->
                add(
                    TaskPlanSearchListEntry(
                        dueDate = plan.dueDate,
                        dueHour = plan.dueHour,
                        dueMinute = plan.dueMinute,
                        plan = plan
                    )
                )
            }
        }
            .sortedWith(
                compareBy<TaskPlanSearchListEntry> { it.dueDate }
                    .thenBy { it.dueHour }
                    .thenBy { it.dueMinute }
                    .thenBy { if (it.task != null) 0 else 1 }
            )
        listOf(false, true).mapNotNull { isCompleted ->
            entries
                .filter { it.isCompleted == isCompleted }
                .groupBy { it.dueDate }
                .takeIf { it.isNotEmpty() }
                ?.let { isCompleted to it }
        }
    }
    var observedMonthPagerPage by remember { mutableStateOf(monthPagerState.settledPage) }
    var selectedDateEpochDay by rememberSaveable {
        mutableStateOf<Long?>(today.toEpochDay())
    }
    val selectedDate = selectedDateEpochDay?.let(LocalDate::ofEpochDay)
    val tasksByDate = remember(filteredTasks) { filteredTasks.groupBy { it.dueDate } }
    val plansByDate = remember(filteredPlans) { filteredPlans.groupBy { it.dueDate } }
    val selectedTasks = selectedDate
        ?.let { tasksByDate[it] }
        .orEmpty()
        .sortedWith(compareBy<TaskEntity> { it.dueHour }.thenBy { it.dueMinute })
    val selectedPlans = selectedDate
        ?.let { plansByDate[it] }
        .orEmpty()
        .sortedWith(compareBy<PlanEntity> { it.dueHour }.thenBy { it.dueMinute })
    LaunchedEffect(monthPagerState.settledPage) {
        val settledPage = monthPagerState.settledPage
        if (settledPage != observedMonthPagerPage) {
            observedMonthPagerPage = settledPage
            selectedDateEpochDay = null
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_task_plan_calendar)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        AdaptiveContentPane(
            modifier = Modifier.padding(padding),
            maxWidth = if (searchDisplayMode == SearchDisplayMode.CALENDAR) {
                CalendarContentMaxWidth
            } else {
                FormContentMaxWidth
            }
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null)
                    },
                    label = { Text(stringResource(R.string.label_task_plan_calendar_query)) },
                    placeholder = { Text(stringResource(R.string.hint_task_plan_calendar_query)) }
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchDisplayMode.entries.forEach { mode ->
                        FilterChip(
                            selected = searchDisplayMode == mode,
                            onClick = { searchDisplayMode = mode },
                            label = { Text(stringResource(mode.labelRes)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (mode == SearchDisplayMode.CALENDAR) {
                                        Icons.Filled.CalendarMonth
                                    } else {
                                        Icons.Filled.TableChart
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )
                    }
                }
            }

            if (searchDisplayMode == SearchDisplayMode.CALENDAR) {
                item {
                    val calendarPane: @Composable () -> Unit = {
                        CalendarPagerCard(
                            state = monthPagerState,
                            anchorMonth = monthPagerAnchor.minusMonths(monthPagerCenterPage.toLong()),
                            orderedDaysOfWeek = orderedDaysOfWeek,
                            onPreviousMonth = {
                                scope.launch {
                                    monthPagerState.animateScrollToPage(
                                        (monthPagerState.settledPage - 1).coerceAtLeast(0)
                                    )
                                }
                            },
                            onNextMonth = {
                                scope.launch {
                                    monthPagerState.animateScrollToPage(
                                        (monthPagerState.settledPage + 1)
                                            .coerceAtMost(monthPagerPageCount - 1)
                                    )
                                }
                            }
                        ) { _, date, cellModifier ->
                            val dateTasksForCell = tasksByDate[date].orEmpty()
                            val datePlansForCell = plansByDate[date].orEmpty()
                            TaskPlanCalendarDayCell(
                                date = date,
                                taskCount = dateTasksForCell.size,
                                planCount = datePlansForCell.size,
                                allTasksCompleted = dateTasksForCell.isNotEmpty() &&
                                    dateTasksForCell.all { it.isCompleted },
                                allPlansCompleted = datePlansForCell.isNotEmpty() &&
                                    datePlansForCell.all { it.isCompleted },
                                dayTypeEntity = dayTypeEntityForDate(date),
                                isToday = date == today,
                                isSelected = date == selectedDate,
                                onClick = { selectedDateEpochDay = date.toEpochDay() },
                                modifier = cellModifier
                            )
                        }
                    }
                    val selectedDatePane: @Composable () -> Unit = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (selectedDate != null) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = formatDateForDisplay(selectedDate, showWeekdayOnDates),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    Text(
                                        text = stringResource(R.string.msg_task_plan_calendar_select_date),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                TaskPlanCountChip(
                                    label = stringResource(R.string.tab_tasks),
                                    count = selectedTasks.size,
                                    color = MaterialTheme.colorScheme.error
                                )
                                TaskPlanCountChip(
                                    label = stringResource(R.string.tab_plans),
                                    count = selectedPlans.size,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (selectedDate == null || selectedTasks.isEmpty() && selectedPlans.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 36.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = when {
                                            selectedDate == null -> stringResource(
                                                R.string.msg_task_plan_calendar_select_date
                                            )
                                            searchTokens.isEmpty() -> stringResource(
                                                R.string.msg_task_plan_calendar_empty
                                            )
                                            else -> stringResource(
                                                R.string.msg_task_plan_calendar_search_empty
                                            )
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            selectedTasks.forEach { task ->
                                key("task-${task.id}") {
                                    TaskPlanCalendarItem(
                                        typeLabel = stringResource(R.string.tab_tasks),
                                        title = task.title,
                                        subject = task.subject,
                                        teacher = task.teacher,
                                        hour = task.dueHour,
                                        minute = task.dueMinute,
                                        completed = task.isCompleted,
                                        accentColor = MaterialTheme.colorScheme.error,
                                        onClick = { onOpenTask(task) }
                                    )
                                }
                            }
                            selectedPlans.forEach { plan ->
                                key("plan-${plan.id}") {
                                    TaskPlanCalendarItem(
                                        typeLabel = stringResource(R.string.tab_plans),
                                        title = plan.title,
                                        subject = plan.subject,
                                        teacher = plan.teacher,
                                        hour = plan.dueHour,
                                        minute = plan.dueMinute,
                                        completed = plan.isCompleted,
                                        accentColor = MaterialTheme.colorScheme.primary,
                                        onClick = { onOpenPlan(plan) }
                                    )
                                }
                            }
                        }
                    }
                    if (useTwoPaneCalendar) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(modifier = Modifier.weight(1.15f)) { calendarPane() }
                            Box(modifier = Modifier.weight(0.85f)) { selectedDatePane() }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            calendarPane()
                            selectedDatePane()
                        }
                    }
                }
            } else if (listEntrySections.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (searchTokens.isEmpty()) {
                                stringResource(R.string.msg_task_plan_list_empty)
                            } else {
                                stringResource(R.string.msg_task_plan_list_search_empty)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                listEntrySections.forEach { (isCompleted, entriesByDate) ->
                    item(key = "list-section-$isCompleted") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (isCompleted) {
                                        R.string.section_task_plan_completed_count
                                    } else {
                                        R.string.section_task_plan_incomplete_count
                                    },
                                    entriesByDate.values.sumOf { it.size }
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                    entriesByDate.forEach { (date, entries) ->
                        item(key = "list-$isCompleted-date-$date") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = formatDateForDisplay(date, showWeekdayOnDates),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.weight(1f))
                                val taskCount = entries.count { it.task != null }
                                val planCount = entries.size - taskCount
                                if (taskCount > 0) {
                                    TaskPlanCountChip(
                                        label = stringResource(R.string.tab_tasks),
                                        count = taskCount,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                if (planCount > 0) {
                                    TaskPlanCountChip(
                                        label = stringResource(R.string.tab_plans),
                                        count = planCount,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        items(entries, key = { "list-${it.key}" }) { entry ->
                            entry.task?.let { task ->
                                TaskPlanCalendarItem(
                                    typeLabel = stringResource(R.string.tab_tasks),
                                    title = task.title,
                                    subject = task.subject,
                                    teacher = task.teacher,
                                    hour = task.dueHour,
                                    minute = task.dueMinute,
                                    completed = task.isCompleted,
                                    accentColor = MaterialTheme.colorScheme.error,
                                    onClick = { onOpenTask(task) }
                                )
                            } ?: entry.plan?.let { plan ->
                                TaskPlanCalendarItem(
                                    typeLabel = stringResource(R.string.tab_plans),
                                    title = plan.title,
                                    subject = plan.subject,
                                    teacher = plan.teacher,
                                    hour = plan.dueHour,
                                    minute = plan.dueMinute,
                                    completed = plan.isCompleted,
                                    accentColor = MaterialTheme.colorScheme.primary,
                                    onClick = { onOpenPlan(plan) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
private fun TaskPlanCalendarDayCell(
    date: LocalDate,
    taskCount: Int,
    planCount: Int,
    allTasksCompleted: Boolean,
    allPlansCompleted: Boolean,
    dayTypeEntity: DayTypeEntity?,
    isToday: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val expressiveColors = LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE
    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        isToday -> MaterialTheme.colorScheme.secondaryContainer
        else -> Color.Transparent
    }
    val contentColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        isToday -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val examLabelText = examCalendarLabelText(dayTypeEntity?.holidaySpecialLabel)
    val dateTextColor = calendarDateTextColor(date, dayTypeEntity, contentColor)

    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .then(
                if (isToday && !isSelected) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick),
        shape = shape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Column(
            modifier = Modifier.padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = dateTextColor,
                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal
            )
            if (examLabelText != null) {
                Text(
                    text = examLabelText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (taskCount > 0) {
                    CalendarItemCountDot(
                        count = taskCount,
                        color = if (allTasksCompleted) {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        } else {
                            if (expressiveColors) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.error
                        },
                        contentColor = if (allTasksCompleted) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            if (expressiveColors) MaterialTheme.colorScheme.onErrorContainer else Color.White
                        }
                    )
                }
                if (planCount > 0) {
                    CalendarItemCountDot(
                        count = planCount,
                        color = if (allPlansCompleted) {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (allPlansCompleted) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            if (expressiveColors) MaterialTheme.colorScheme.onPrimary else Color.White
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarItemCountDot(
    count: Int,
    color: Color,
    contentColor: Color = Color.White
) {
    Surface(
        shape = CircleShape,
        color = color
    ) {
        Text(
            text = count.toString(),
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun TaskPlanCountChip(
    label: String,
    count: Int,
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.13f)
    ) {
        Text(
            text = "$label $count",
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun TaskPlanCalendarItem(
    typeLabel: String,
    title: String,
    subject: String,
    teacher: String?,
    hour: Int,
    minute: Int,
    completed: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val expressiveColors = LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (completed && !expressiveColors) 0.42f else 1f)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow, subdued = completed)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = accentColor.copy(alpha = 0.14f)
            ) {
                Text(
                    text = typeLabel,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textDecoration = if (completed) {
                        androidx.compose.ui.text.style.TextDecoration.LineThrough
                    } else {
                        null
                    }
                )
                val detail = listOfNotNull(
                    subject.takeIf { it.isNotBlank() },
                    teacher?.takeIf { it.isNotBlank() }
                ).joinToString(" / ")
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = "%02d:%02d".format(hour, minute),
                style = MaterialTheme.typography.labelLarge,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LessonSearchScreen(
    state: SchedulerUiState,
    classSlots: List<ClassSlot>,
    resolveLesson: (LocalDate, Int) -> ResolvedLesson?,
    dayTypeEntityForDate: (LocalDate) -> DayTypeEntity?,
    changedLessonForDate: (LocalDate, Int) -> ChangedLessonEntity?,
    isLessonCancelled: (LocalDate, Int) -> Boolean,
    onOpenDate: (LocalDate) -> Unit,
    onOpenLesson: (LocalDate, Int) -> Unit,
    onBack: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var effectiveQuery by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(query) {
        kotlinx.coroutines.delay(180)
        effectiveQuery = query
    }
    val today = LocalDate.now()
    val configuredStart = state.settings?.termStart ?: today
    val configuredEnd = state.settings?.termEnd ?: today.plusMonths(6)
    val searchStart = minOf(configuredStart, configuredEnd)
    val searchEnd = maxOf(configuredStart, configuredEnd)
    val initialSearchMonth = remember(searchStart, searchEnd, today) {
        YearMonth.from(today).coerceIn(
            YearMonth.from(searchStart),
            YearMonth.from(searchEnd)
        )
    }
    val initialSelectedSearchDate = remember(searchStart, searchEnd, today) {
        when {
            today.isBefore(searchStart) -> searchStart
            today.isAfter(searchEnd) -> searchEnd
            else -> today
        }
    }
    var displayedMonthText by rememberSaveable { mutableStateOf(initialSearchMonth.toString()) }
    var selectedSearchDateEpochDay by rememberSaveable {
        mutableStateOf(initialSelectedSearchDate.toEpochDay())
    }
    var searchDisplayMode by rememberSaveable { mutableStateOf(SearchDisplayMode.CALENDAR) }
    val displayedMonth = remember(displayedMonthText) {
        runCatching { YearMonth.parse(displayedMonthText) }.getOrElse { YearMonth.from(searchStart) }
    }
    val selectedSearchDate = remember(selectedSearchDateEpochDay, searchStart, searchEnd) {
        val rawDate = LocalDate.ofEpochDay(selectedSearchDateEpochDay)
        when {
            rawDate.isBefore(searchStart) -> searchStart
            rawDate.isAfter(searchEnd) -> searchEnd
            else -> rawDate
        }
    }
    LaunchedEffect(selectedSearchDate, selectedSearchDateEpochDay) {
        if (selectedSearchDate.toEpochDay() != selectedSearchDateEpochDay) {
            selectedSearchDateEpochDay = selectedSearchDate.toEpochDay()
        }
    }
    val results = remember(
        effectiveQuery,
        state.settings,
        state.lessons,
        state.dayTypeMap,
        state.dayTypeEntities,
        state.changedLessons,
        state.cancelledLessons,
        classSlots
    ) {
        val tokens = tokenizeSearchQuery(effectiveQuery)

        if (tokens.isEmpty()) {
            emptyList()
        } else {
            val matches = mutableListOf<LessonSearchResult>()
            var date = searchStart
            var scannedDays = 0

            while (
                !date.isAfter(searchEnd) &&
                scannedDays < 730
            ) {
                classSlots.forEach { slot ->
                    if (isLessonCancelled(date, slot.index)) return@forEach
                    val lesson = resolveLesson(date, slot.index) ?: return@forEach
                    if (lesson.subject.isBlank()) return@forEach

                    val searchableText = normalizeSearchText(
                        listOf(
                            lesson.subject,
                            lesson.teacher,
                            lesson.location.orEmpty(),
                            japaneseDayOfWeekSearchText(date.dayOfWeek),
                            slot.label,
                            date.toString()
                        ).joinToString(" ")
                    )
                    if (tokens.all(searchableText::contains)) {
                        matches += LessonSearchResult(
                            date = date,
                            slot = slot,
                            lesson = lesson,
                            isChanged = changedLessonForDate(date, slot.index) != null
                        )
                    }
                }
                date = date.plusDays(1)
                scannedDays++
            }
            matches
        }
    }
    val resultsByDate = remember(results) { results.groupBy { it.date } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_search_timetable)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        AdaptiveContentPane(
            modifier = Modifier.padding(padding),
            maxWidth = if (searchDisplayMode == SearchDisplayMode.CALENDAR) {
                CalendarContentMaxWidth
            } else {
                FormContentMaxWidth
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = {
                    Icon(Icons.Filled.Search, contentDescription = null)
                },
                label = { Text(stringResource(R.string.label_search_timetable_query)) },
                placeholder = { Text(stringResource(R.string.hint_search_timetable)) }
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SearchDisplayMode.entries.forEach { mode ->
                    FilterChip(
                        selected = searchDisplayMode == mode,
                        onClick = { searchDisplayMode = mode },
                        label = { Text(stringResource(mode.labelRes)) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (mode == SearchDisplayMode.CALENDAR) {
                                    Icons.Filled.CalendarMonth
                                } else {
                                    Icons.Filled.TableChart
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
            }

            AnimatedContent(
                targetState = searchDisplayMode,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    val spec = tween<IntOffset>(220, easing = FastOutSlowInEasing)
                    if (targetState == SearchDisplayMode.CALENDAR) {
                        slideInHorizontally(animationSpec = spec) { -it / 3 } + fadeIn() togetherWith
                            slideOutHorizontally(animationSpec = spec) { it } + fadeOut()
                    } else {
                        slideInHorizontally(animationSpec = spec) { it } + fadeIn() togetherWith
                            slideOutHorizontally(animationSpec = spec) { -it / 3 } + fadeOut()
                    }
                },
                label = "SearchDisplayModeTransition"
            ) { mode ->
                when (mode) {
                    SearchDisplayMode.CALENDAR -> LessonSearchCalendarView(
                        modifier = Modifier.fillMaxSize(),
                        query = query,
                        displayedMonth = displayedMonth,
                        searchStart = searchStart,
                        searchEnd = searchEnd,
                        today = today,
                        selectedDate = selectedSearchDate,
                        results = results,
                        resultsByDate = resultsByDate,
                        classSlots = classSlots,
                        resolveLesson = resolveLesson,
                        dayTypeEntityForDate = dayTypeEntityForDate,
                        changedLessonForDate = changedLessonForDate,
                        isLessonCancelled = isLessonCancelled,
                        onDisplayedMonthChange = { month ->
                            displayedMonthText = month.toString()
                        },
                        onSelectDate = { date ->
                            if (date == selectedSearchDate) {
                                onOpenDate(date)
                            } else {
                                selectedSearchDateEpochDay = date.toEpochDay()
                            }
                        },
                        onOpenDate = { date ->
                            onOpenDate(date)
                        }
                    )
                    SearchDisplayMode.LIST -> LessonSearchListView(
                        modifier = Modifier.fillMaxSize(),
                        query = query,
                        results = results.filter { !it.date.isBefore(today) },
                        onSelectLesson = onOpenLesson
                    )
            }
        }
    }
}
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LessonSearchCalendarView(
    query: String,
    displayedMonth: YearMonth,
    searchStart: LocalDate,
    searchEnd: LocalDate,
    today: LocalDate,
    selectedDate: LocalDate,
    results: List<LessonSearchResult>,
    resultsByDate: Map<LocalDate, List<LessonSearchResult>>,
    classSlots: List<ClassSlot>,
    resolveLesson: (LocalDate, Int) -> ResolvedLesson?,
    dayTypeEntityForDate: (LocalDate) -> DayTypeEntity?,
    changedLessonForDate: (LocalDate, Int) -> ChangedLessonEntity?,
    isLessonCancelled: (LocalDate, Int) -> Boolean,
    onDisplayedMonthChange: (YearMonth) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onOpenDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val firstDayOfWeek = remember(locale) {
        WeekFields.of(locale).firstDayOfWeek
    }
    val orderedDaysOfWeek = remember(firstDayOfWeek) {
        (0 until 7).map { offset ->
            DayOfWeek.of(((firstDayOfWeek.value - 1 + offset) % 7) + 1)
        }
    }
    val firstMonth = YearMonth.from(searchStart)
    val lastMonth = YearMonth.from(searchEnd)
    val pageCount = (
        java.time.temporal.ChronoUnit.MONTHS.between(firstMonth, lastMonth) + 1L
        ).toInt().coerceAtLeast(1)
    val initialPage = java.time.temporal.ChronoUnit.MONTHS
        .between(firstMonth, displayedMonth)
        .toInt()
        .coerceIn(0, pageCount - 1)
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { pageCount }
    )

    LaunchedEffect(displayedMonth, firstMonth, pageCount) {
        val targetPage = java.time.temporal.ChronoUnit.MONTHS
            .between(firstMonth, displayedMonth)
            .toInt()
            .coerceIn(0, pageCount - 1)
        if (targetPage != pagerState.settledPage && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(targetPage)
        }
    }

    LaunchedEffect(pagerState.settledPage) {
        onDisplayedMonthChange(firstMonth.plusMonths(pagerState.settledPage.toLong()))
    }

    val calendarPane: @Composable () -> Unit = {
        CalendarPagerCard(
            state = pagerState,
            anchorMonth = firstMonth,
            orderedDaysOfWeek = orderedDaysOfWeek,
            previousEnabled = pagerState.settledPage > 0,
            nextEnabled = pagerState.settledPage < pageCount - 1,
            onPreviousMonth = {
                scope.launch {
                    pagerState.animateScrollToPage(
                        (pagerState.settledPage - 1).coerceAtLeast(0)
                    )
                }
            },
            onNextMonth = {
                scope.launch {
                    pagerState.animateScrollToPage(
                        (pagerState.settledPage + 1).coerceAtMost(pageCount - 1)
                    )
                }
            }
        ) { _, date, cellModifier ->
            SearchCalendarDayCell(
                date = date,
                matchCount = resultsByDate[date]?.size ?: 0,
                isToday = date == today,
                isSelected = date == selectedDate,
                dayTypeEntity = dayTypeEntityForDate(date),
                enabled = date in searchStart..searchEnd,
                onClick = { onSelectDate(date) },
                modifier = cellModifier
            )
        }
    }
    val detailsPane: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = when {
                    query.isBlank() -> stringResource(R.string.desc_search_calendar)
                    results.isEmpty() -> stringResource(R.string.msg_search_timetable_no_results)
                    else -> stringResource(
                        R.string.label_search_calendar_summary,
                        resultsByDate.size,
                        results.size
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LessonSearchSelectedDaySchedule(
                date = selectedDate,
                query = query,
                classSlots = classSlots,
                resolveLesson = resolveLesson,
                changedLessonForDate = changedLessonForDate,
                isLessonCancelled = isLessonCancelled,
                onOpenDate = onOpenDate
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val useTwoPaneLayout =
            InternalFeatureFlags.ADAPTIVE_LARGE_SCREEN_LAYOUT &&
                shouldUseTwoPaneLayout(configuration.screenWidthDp)
        if (useTwoPaneLayout) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier.weight(1.15f),
                    contentAlignment = Alignment.TopCenter
                ) {
                    calendarPane()
                }
                LazyColumn(
                    modifier = Modifier
                        .weight(0.85f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    item { detailsPane() }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { calendarPane() }
                item { detailsPane() }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CalendarPagerCard(
    state: PagerState,
    anchorMonth: YearMonth,
    orderedDaysOfWeek: List<DayOfWeek>,
    previousEnabled: Boolean = true,
    nextEnabled: Boolean = true,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    dayContent: @Composable (month: YearMonth, date: LocalDate, modifier: Modifier) -> Unit
) {
    val settledMonth = anchorMonth.plusMonths(state.settledPage.toLong())

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = CalendarCardMaxWidth)
                .fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = timetableLessonContainerColor()
            )
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        enabled = previousEnabled,
                        onClick = onPreviousMonth
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_previous_month)
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.label_search_calendar_month,
                            settledMonth.year,
                            settledMonth.monthValue
                        ),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    IconButton(
                        enabled = nextEnabled,
                        onClick = onNextMonth
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.cd_next_month)
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth()) {
                    orderedDaysOfWeek.forEach { dayOfWeek ->
                        Text(
                            text = stringResource(dayOfWeekRes(dayOfWeek)),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium,
                            color = when (dayOfWeek) {
                                DayOfWeek.SATURDAY -> MaterialTheme.colorScheme.primary
                                DayOfWeek.SUNDAY -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val cellSize = (maxWidth - 24.dp) / 7
                    val calendarHeight = cellSize * 6 + 50.dp
                    HorizontalPager(
                        state = state,
                        pageSpacing = 12.dp,
                        beyondViewportPageCount = 1,
                        flingBehavior = PagerDefaults.flingBehavior(
                            state = state,
                            pagerSnapDistance = PagerSnapDistance.atMost(1)
                        ),
                        key = { it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(calendarHeight)
                    ) { page ->
                        val pageMonth = anchorMonth.plusMonths(page.toLong())
                        CalendarMonthGrid(
                            month = pageMonth,
                            firstDayOfWeek = orderedDaysOfWeek.first()
                        ) { date, cellModifier ->
                            dayContent(pageMonth, date, cellModifier)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CalendarMonthGrid(
    month: YearMonth,
    firstDayOfWeek: DayOfWeek,
    fixedWeeks: Boolean = true,
    dayContent: @Composable (date: LocalDate, modifier: Modifier) -> Unit
) {
    val monthCells = remember(month, firstDayOfWeek) {
        val leadingEmptyDays =
            (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + 7) % 7
        List<LocalDate?>(42) { cellIndex ->
            val dayOfMonth = cellIndex - leadingEmptyDays + 1
            dayOfMonth
                .takeIf { it in 1..month.lengthOfMonth() }
                ?.let(month::atDay)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(if (fixedWeeks) 6 else (monthCells.indexOfLast { it != null } / 7) + 1) { weekIndex ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(7) { dayIndex ->
                    val cellIndex = weekIndex * 7 + dayIndex
                    val date = monthCells[cellIndex]
                    if (date == null) {
                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                        )
                    } else {
                        dayContent(
                            date,
                            Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchCalendarDayCell(
    date: LocalDate,
    matchCount: Int,
    isToday: Boolean,
    isSelected: Boolean,
    dayTypeEntity: DayTypeEntity?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val containerColor = when {
        matchCount > 0 -> MaterialTheme.colorScheme.primaryContainer
        isToday -> MaterialTheme.colorScheme.secondaryContainer
        else -> Color.Transparent
    }
    val contentColor = when {
        matchCount > 0 -> MaterialTheme.colorScheme.onPrimaryContainer
        isToday -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val examLabelText = examCalendarLabelText(dayTypeEntity?.holidaySpecialLabel)
    val dateTextColor = calendarDateTextColor(date, dayTypeEntity, contentColor)

    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .then(
                when {
                    isSelected -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                    isToday -> Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape)
                    else -> Modifier
                }
            )
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Column(
            modifier = Modifier.padding(vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = dateTextColor,
                fontWeight = if (isSelected || matchCount > 0 || isToday) FontWeight.Bold else FontWeight.Normal
            )
            if (examLabelText != null) {
                Text(
                    text = examLabelText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            if (matchCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = matchCount.toString(),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun LessonSearchListView(
    query: String,
    results: List<LessonSearchResult>,
    onSelectLesson: (LocalDate, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFormatter = remember { DateTimeFormatter.ofPattern("H:mm") }

    when {
        query.isBlank() -> Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Text(
                text = stringResource(R.string.desc_search_timetable),
                modifier = Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        results.isEmpty() -> Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.msg_search_timetable_no_results),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        else -> LazyColumn(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.label_search_timetable_results, results.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(
                items = results,
                key = { "${it.date}-${it.slot.index}" }
            ) { result ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectLesson(result.date, result.slot.index) },
                    shape = RoundedCornerShape(16.dp),
                    color = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = result.lesson.subject,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (result.isChanged) {
                                Text(
                                    text = stringResource(R.string.label_changed),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (result.lesson.teacher.isNotBlank()) {
                            Text(
                                text = result.lesson.teacher,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!result.lesson.location.isNullOrBlank()) {
                            Text(
                                text = result.lesson.location,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.label_search_timetable_date_chip,
                                        result.date.format(dateFormatter),
                                        stringResource(dayOfWeekRes(result.date.dayOfWeek))
                                    ),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = stringResource(
                                    R.string.label_search_timetable_time,
                                    result.slot.label,
                                    result.slot.start.format(timeFormatter),
                                    result.slot.end.format(timeFormatter)
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LessonSearchSelectedDaySchedule(
    date: LocalDate,
    query: String,
    classSlots: List<ClassSlot>,
    resolveLesson: (LocalDate, Int) -> ResolvedLesson?,
    changedLessonForDate: (LocalDate, Int) -> ChangedLessonEntity?,
    isLessonCancelled: (LocalDate, Int) -> Boolean,
    onOpenDate: (LocalDate) -> Unit
) {
    val timeFormatter = remember { DateTimeFormatter.ofPattern("H:mm") }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = stringResource(
                        R.string.label_search_timetable_date_chip,
                        date.format(dateFormatter),
                        stringResource(dayOfWeekRes(date.dayOfWeek))
                    ),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = stringResource(R.string.title_search_day_preview),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (query.isNotBlank()) {
            Text(
                text = stringResource(R.string.desc_search_day_preview, query),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        classSlots.forEach { slot ->
            key(slot.index) {
                val lesson = resolveLesson(date, slot.index)
                val usesNoLessonAppearance = lesson.usesNoLessonAppearance()
                val cancelled = isLessonCancelled(date, slot.index)
                val changed = changedLessonForDate(date, slot.index) != null
                val matches = lesson != null && lessonMatchesSearchQuery(query, date, slot, lesson)
                val cardColor = when {
                    matches -> MaterialTheme.colorScheme.primaryContainer
                    else -> timetableLessonContainerColor(usesNoLessonAppearance)
                }
                val mainContentColor = when {
                    matches -> MaterialTheme.colorScheme.onPrimaryContainer
                    usesNoLessonAppearance -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurface
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDate(date) },
                    shape = RoundedCornerShape(20.dp),
                    color = cardColor
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = slot.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(
                                        R.string.label_search_slot_time,
                                        slot.start.format(timeFormatter),
                                        slot.end.format(timeFormatter)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = lesson?.subject ?: stringResource(R.string.label_no_class_short),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = mainContentColor.copy(alpha = if (cancelled) 0.55f else 1f),
                                    fontWeight = if (usesNoLessonAppearance) FontWeight.Normal else FontWeight.Bold,
                                    textDecoration = if (cancelled) {
                                        androidx.compose.ui.text.style.TextDecoration.LineThrough
                                    } else {
                                        null
                                    }
                                )
                                if (matches) {
                                    Text(
                                        text = stringResource(R.string.label_search_match),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (!lesson?.teacher.isNullOrBlank()) {
                                Text(
                                    text = lesson.teacher,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = mainContentColor.copy(alpha = 0.72f)
                                )
                            }
                            if (!lesson?.location.isNullOrBlank()) {
                                Text(
                                    text = lesson.location,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = mainContentColor.copy(alpha = 0.72f)
                                )
                            }
                            if (cancelled || changed) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (cancelled) {
                                        Text(
                                            text = stringResource(R.string.label_cancelled),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (changed) {
                                        Text(
                                            text = stringResource(R.string.label_changed),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun lessonMatchesSearchQuery(
    query: String,
    date: LocalDate,
    slot: ClassSlot,
    lesson: ResolvedLesson
): Boolean {
    val tokens = tokenizeSearchQuery(query)
    if (tokens.isEmpty()) return false

    val searchableText = normalizeSearchText(
        listOf(
            lesson.subject,
            lesson.teacher,
            lesson.location.orEmpty(),
            japaneseDayOfWeekSearchText(date.dayOfWeek),
            slot.label,
            date.toString()
        ).joinToString(" ")
    )
    return tokens.all(searchableText::contains)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DayScheduleTable(
    date: LocalDate,
    dayType: DayType,
    resolveLesson: (LocalDate, Int) -> ResolvedLesson?,
    resolveOriginalLesson: (LocalDate, Int) -> ResolvedLesson?,
    resolveElectiveOptions: (LocalDate, Int) -> List<jp.linkserver.nittcsc.sktjf.SktjfVisibleExtra> = { _, _ -> emptyList() },
    changedLessonForDate: (LocalDate, Int) -> ChangedLessonEntity?,
    tasks: List<TaskEntity>,
    plans: List<PlanEntity>,
    lessonNotes: List<LessonNoteEntity>,
    lessonNotesEnabled: Boolean = false,
    onOpenTask: (TaskEntity) -> Unit,
    onOpenPlan: (PlanEntity) -> Unit,
    classSlots: List<ClassSlot> = CLASS_SLOTS,
    arrivalMin: Int? = null,
    departureMin: Int? = null,
    isExamSchedule: Boolean = false,
    examTimetableUnset: Boolean = false,
    onConfigureExamTimetable: () -> Unit = {},
    examMemos: Map<Int, String> = emptyMap(),
    showCurrentTimeMarker: Boolean = false,
    showTaskPlanDetails: Boolean = true,
    onAddFromLesson: ((subject: String, teacher: String, isPlan: Boolean, date: LocalDate, time: LocalTime, isExamSlot: Boolean, lessonId: Long?, extraLessonId: String?) -> Unit)? = null,
    onSetLessonCancelled: (LocalDate, Int, Boolean) -> Unit,
    onEditChangedLesson: (LocalDate, Int) -> Unit,
    onSaveLessonNote: (LocalDate, Int, String) -> Unit,
    onDeleteLessonNote: (LocalDate, Int) -> Unit,
    onSaveExamMemo: (LocalDate, Int, String) -> Unit,
    isLessonCancelled: (LocalDate, Int) -> Boolean,
    requestedSlotIndex: Int? = null,
    onRequestedSlotHandled: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val today = LocalDate.now()
    val hapticDaySchedule = LocalHapticFeedback.current
    data class LessonActionDialogData(
        val lesson: ResolvedLesson?,
        val originalLesson: ResolvedLesson?,
        val isChanged: Boolean,
        val slotIndex: Int,
        val lessonStartTime: LocalTime,
        val cancelled: Boolean,
        val isExam: Boolean
    )
    data class LessonNoteEditorData(
        val date: LocalDate,
        val slotIndex: Int,
        val lesson: ResolvedLesson,
        val currentText: String?,
        val isExam: Boolean
    )
    var lessonActionDialog by remember { mutableStateOf<LessonActionDialogData?>(null) }
    var lessonNoteEditor by remember { mutableStateOf<LessonNoteEditorData?>(null) }
    if (lessonActionDialog != null) {
        val lessonSnap = lessonActionDialog!!
        val actionLesson = lessonSnap.lesson
        LessonActionDialog(
            date = date,
            slotIndex = lessonSnap.slotIndex,
            lesson = lessonSnap.lesson,
            originalLesson = lessonSnap.originalLesson,
            isChanged = lessonSnap.isChanged,
            cancelled = lessonSnap.cancelled,
            isExam = lessonSnap.isExam,
            onDismiss = { lessonActionDialog = null },
            onAddTask = if (actionLesson != null && onAddFromLesson != null) {
                {
                    lessonActionDialog = null
                    onAddFromLesson(actionLesson.subject, actionLesson.teacher, false, date, lessonSnap.lessonStartTime, lessonSnap.isExam, actionLesson.lessonId, actionLesson.extraLessonId)
                }
            } else null,
            onAddPlan = if (actionLesson != null && onAddFromLesson != null) {
                {
                    lessonActionDialog = null
                    onAddFromLesson(actionLesson.subject, actionLesson.teacher, true, date, lessonSnap.lessonStartTime, lessonSnap.isExam, actionLesson.lessonId, actionLesson.extraLessonId)
                }
            } else null,
            onToggleCancelled = if (!lessonSnap.isExam && actionLesson != null) {
                {
                    onSetLessonCancelled(date, lessonSnap.slotIndex, !lessonSnap.cancelled)
                    lessonActionDialog = null
                }
            } else null,
            onChangeLesson = if (!lessonSnap.isExam) {
                {
                    lessonActionDialog = null
                    onEditChangedLesson(date, lessonSnap.slotIndex)
                }
            } else null,
            onEditNote = if (actionLesson != null && (lessonSnap.isExam || lessonNotesEnabled)) {
                {
                    lessonActionDialog = null
                    val currentText = if (lessonSnap.isExam) {
                        examMemos[lessonSnap.slotIndex]
                    } else {
                        lessonNotes.firstOrNull {
                            it.date == date && it.slotIndex == lessonSnap.slotIndex
                        }?.text
                    }
                    lessonNoteEditor = LessonNoteEditorData(
                        date = date,
                        slotIndex = lessonSnap.slotIndex,
                        lesson = actionLesson,
                        currentText = currentText,
                        isExam = lessonSnap.isExam
                    )
                }
            } else {
                null
            }
        )
    }
    lessonNoteEditor?.let { editor ->
        LessonNoteDialog(
            date = editor.date,
            slotIndex = editor.slotIndex,
            lesson = editor.lesson,
            currentText = editor.currentText,
            isExam = editor.isExam,
            onDismiss = { lessonNoteEditor = null },
            onSave = { text ->
                if (editor.isExam) {
                    onSaveExamMemo(editor.date, editor.slotIndex, text)
                } else {
                    onSaveLessonNote(editor.date, editor.slotIndex, text)
                }
                lessonNoteEditor = null
            },
            onDelete = editor.currentText?.let {
                {
                    if (editor.isExam) {
                        onSaveExamMemo(editor.date, editor.slotIndex, "")
                    } else {
                        onDeleteLessonNote(editor.date, editor.slotIndex)
                    }
                    lessonNoteEditor = null
                }
            }
        )
    }
    val currentTime = if (showCurrentTimeMarker) rememberCurrentTime() else null
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val dpPerMinute = 1.3f
    val timelineMarkerCenterOffsetDp = 8f
    val timeColWidth = 52.dp
    val strLunchBreak = stringResource(R.string.label_lunch_break)
    val secondTermUnset = !isExamSchedule && dayType != DayType.HOLIDAY &&
        LocalTimetableUnset.current.applies(date)
    val secondTermUnsetDisplay = LocalTimetableUnset.current
    val strNoLesson = stringResource(
        when {
            examTimetableUnset -> R.string.label_exam_unset
            isExamSchedule -> R.string.label_exam_no_test
            secondTermUnset -> R.string.label_second_term_unset
            else -> R.string.label_no_class_short
        }
    )
    val strHasTask = stringResource(R.string.label_task_exists)
    val strHasPlan = stringResource(R.string.label_plan_exists)
    val strCancelled = stringResource(R.string.label_cancelled)
    val isHoliday = dayType == DayType.HOLIDAY && !isExamSchedule
    val unsetExamCardMinHeight = if (examTimetableUnset) {
        val labelStyle = MaterialTheme.typography.labelSmall
        val subjectStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal)
        val periodLabel = classSlots.firstOrNull()?.label.orEmpty()
        // spの単純換算では非線形の文字拡大時に不足するため、実際のTextと同じ条件で計測する。
        remember(textMeasurer, density, labelStyle, subjectStyle, periodLabel, strNoLesson) {
            with(density) {
                val labelHeight = textMeasurer.measure(periodLabel, labelStyle, maxLines = 1).size.height.toDp()
                val subjectHeight = textMeasurer.measure(strNoLesson, subjectStyle, maxLines = 1).size.height.toDp()
                maxOf(labelHeight + 4.dp, 24.dp) + subjectHeight + 28.dp
            }
        }
    } else 0.dp

    data class TimeSegment(
        val startMin: Int,
        val durationMin: Int,
        val slotIndex: Int?,
        val breakLabel: String?
    )

    fun slotStartMin(i: Int) = classSlots[i].start.hour * 60 + classSlots[i].start.minute
    fun slotEndMin(i: Int) = classSlots[i].end.hour * 60 + classSlots[i].end.minute
    fun formatMin(totalMin: Int) = "${totalMin / 60}:${(totalMin % 60).toString().padStart(2, '0')}"

    val dateTasks = tasks.filter { it.dueDate == date }
    val datePlans = plans.filter { it.dueDate == date }
    val resolvedLessonSlots = if (isHoliday) {
        emptyList()
    } else {
        classSlots.mapNotNull { slot ->
            resolveLesson(date, slot.index)
                ?.let { lesson -> slot to lesson }
        }
    }
    val taskLessonSlotIndexes = dateTasks.associateWith { task ->
        findTaskLessonSlotIndex(
            task = task,
            lessonSlots = resolvedLessonSlots,
            ignoreDueTime = isExamSchedule
        )
    }
    val lessonNotesBySlot = remember(lessonNotes, date, lessonNotesEnabled) {
        if (lessonNotesEnabled) {
            lessonNotes
                .filter { it.date == date && it.text.isNotBlank() }
                .associateBy { it.slotIndex }
        } else {
            emptyMap()
        }
    }

    data class DueTick(
        val minuteOfDay: Int,
        val title: String,
        val description: String?,
        val task: TaskEntity? = null,
        val plan: PlanEntity? = null,
        val color: Color
    )

    val taskDueTicks = if (showTaskPlanDetails) {
        dateTasks.mapNotNull { task ->
            val dueMinuteOfDay = task.dueHour * 60 + task.dueMinute
            if (taskLessonSlotIndexes[task] == null) {
                DueTick(dueMinuteOfDay, task.title, task.description?.trim()?.ifBlank { null }, task = task, color = MaterialTheme.colorScheme.error)
            } else {
                null
            }
        }
    } else {
        emptyList()
    }
    val planDueTicks = if (showTaskPlanDetails) {
        datePlans.mapNotNull { plan ->
            val dueMinuteOfDay = plan.dueHour * 60 + plan.dueMinute
            val matchedSlots = if (isHoliday) {
                emptyList()
            } else {
                classSlots.filter { slot ->
                    val lesson = resolveLesson(date, slot.index)
                    lesson != null && planMatchesLesson(plan, lesson)
                }
            }
            if (matchedSlots.isEmpty()) {
                DueTick(dueMinuteOfDay, plan.title, plan.description?.trim()?.ifBlank { null }, plan = plan, color = MaterialTheme.colorScheme.primary)
            } else {
                val overlapsAnyMatchedSlot = matchedSlots.any { slot ->
                    val slotStart = slot.start.hour * 60 + slot.start.minute
                    val slotEnd = slot.end.hour * 60 + slot.end.minute
                    dueMinuteOfDay in slotStart until slotEnd
                }
                if (overlapsAnyMatchedSlot) null else DueTick(dueMinuteOfDay, plan.title, plan.description?.trim()?.ifBlank { null }, plan = plan, color = MaterialTheme.colorScheme.primary)
            }
        }
    } else {
        emptyList()
    }
    val outOfSlotDueTicks = (taskDueTicks + planDueTicks).sortedBy { it.minuteOfDay }

    val dayStartMin = arrivalMin
        ?: (classSlots.first().start.hour * 60 + classSlots.first().start.minute - 20).coerceAtLeast(0)
    val timelineStartMin = minOf(dayStartMin, outOfSlotDueTicks.minOfOrNull { it.minuteOfDay } ?: dayStartMin)

    val defaultTermMin = departureMin ?: run {
        val lastEndSlot = classSlots.last().end
        val endH = lastEndSlot.hour + if (lastEndSlot.minute > 0) 1 else 0
        endH * 60
    }
    val tickMaxMin = outOfSlotDueTicks.maxOfOrNull { it.minuteOfDay }
    // 最後の刻み目から次の30分境界まで余白を確保
    val tickEnd = tickMaxMin?.let { ((it + 30) / 30) * 30 }
    val timelineEndMin = if (tickEnd != null) maxOf(defaultTermMin, tickEnd) else defaultTermMin
    val currentMinuteOfDay = currentTime?.let { it.hour * 60 + it.minute }
    val shouldShowCurrentTimeMarker = showCurrentTimeMarker && date == today && currentMinuteOfDay != null && currentMinuteOfDay in timelineStartMin..timelineEndMin

    val segments = buildList {
        val firstStart = slotStartMin(0)
        if (firstStart > timelineStartMin) add(TimeSegment(timelineStartMin, firstStart - timelineStartMin, null, null))
        classSlots.forEachIndexed { i, slot ->
            val start = slotStartMin(i)
            val end = slotEndMin(i)
            add(TimeSegment(start, end - start, slot.index, null))
            if (i < classSlots.lastIndex) {
                val nextStart = slotStartMin(i + 1)
                val gapMin = nextStart - end
                if (gapMin > 0) {
                    add(TimeSegment(end, gapMin, null, if (gapMin >= 30) strLunchBreak else null))
                }
            }
        }
        val lastEnd = slotEndMin(classSlots.lastIndex)
        if (timelineEndMin > lastEnd) {
            add(TimeSegment(lastEnd, timelineEndMin - lastEnd, null, null))
        }
    }

    val lineColor = MaterialTheme.colorScheme.outlineVariant
    // 5時間超のスパンは「300分相当」の見た目に圧縮
    val compressedCapMin = 300
    val compressedCapDp = compressedCapMin * dpPerMinute
    fun timeSpanToDp(spanMin: Int): Float = if (spanMin > compressedCapMin) compressedCapDp else (spanMin * dpPerMinute).coerceAtLeast(0f)

    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        segments.forEach { seg ->
            val slotRequester = remember(seg.slotIndex, seg.startMin) { BringIntoViewRequester() }
            if (requestedSlotIndex != null && seg.slotIndex == requestedSlotIndex) {
                LaunchedEffect(requestedSlotIndex) {
                    slotRequester.bringIntoView()
                    onRequestedSlotHandled()
                }
            }
            val rawHeightDp = (seg.durationMin * dpPerMinute).dp
            val slot = if (seg.slotIndex != null) classSlots.find { it.index == seg.slotIndex } else null
            val lesson = if (!isHoliday && seg.slotIndex != null) {
                resolveLesson(date, seg.slotIndex)
            } else {
                null
            }
            val usesNoLessonAppearance = lesson.usesNoLessonAppearance()
            val changedLesson = if (!isHoliday && !isExamSchedule && seg.slotIndex != null) changedLessonForDate(date, seg.slotIndex) else null
            val originalLesson = if (!isHoliday && !isExamSchedule && seg.slotIndex != null && changedLesson != null) resolveOriginalLesson(date, seg.slotIndex) else null
            val isChangedLesson = changedLesson != null && originalLesson != null
            val segmentEndMin = seg.startMin + seg.durationMin
            val segmentTicks = outOfSlotDueTicks.filter { it.minuteOfDay in seg.startMin until segmentEndMin }
            // 非授業セグメントに刻み目がある場合、スパンごとに圧縮座標を計算
            val sortedSegTicks = segmentTicks.sortedBy { it.minuteOfDay }
            val showSegmentStartTick = sortedSegTicks.none { it.minuteOfDay == seg.startMin }
            val useCompressedCoords = seg.slotIndex == null && sortedSegTicks.isNotEmpty()
            val keyMinutes: List<Int> = if (useCompressedCoords)
                listOf(seg.startMin) + sortedSegTicks.map { it.minuteOfDay } + listOf(segmentEndMin)
            else emptyList()
            val spanDps: List<Float> = if (useCompressedCoords)
                keyMinutes.zipWithNext { a, b -> timeSpanToDp(b - a) }
            else emptyList()
            val hasCompressedSpan = if (useCompressedCoords)
                keyMinutes.zipWithNext { a, b -> b - a }.any { it > compressedCapMin }
            else
                seg.slotIndex == null && seg.durationMin > compressedCapMin
            val rawDueOffsets = sortedSegTicks.mapIndexed { i, tick ->
                if (useCompressedCoords) spanDps.take(i + 1).sum()
                else ((tick.minuteOfDay - seg.startMin).coerceAtLeast(0) * dpPerMinute)
            }
            // 登校/下校時刻がセグメント途中にある場合の生オフセットを計算
            val rawArrivalMarkOffsetDp: Float? = if (
                seg.slotIndex == null && seg.breakLabel == null &&
                dayStartMin > seg.startMin && dayStartMin < segmentEndMin
            ) {
                if (useCompressedCoords) {
                    var cumDp = 0f
                    var result = 0f
                    for (j in 1 until keyMinutes.size) {
                        val spanStart = keyMinutes[j - 1]
                        val spanEnd = keyMinutes[j]
                        if (dayStartMin <= spanEnd) {
                            val posInSpan = (dayStartMin - spanStart).coerceAtLeast(0)
                            val spanMin = spanEnd - spanStart
                            result = cumDp + if (spanMin > compressedCapMin)
                                compressedCapDp * posInSpan.toFloat() / spanMin.toFloat()
                            else
                                posInSpan * dpPerMinute
                            break
                        }
                        cumDp += spanDps[j - 1]
                    }
                    result
                } else {
                    (dayStartMin - seg.startMin).toFloat() * dpPerMinute
                }
            } else null
            val rawDepartureMarkOffsetDp: Float? = if (
                seg.slotIndex == null && seg.breakLabel == null &&
                defaultTermMin > seg.startMin && defaultTermMin < segmentEndMin
            ) {
                if (useCompressedCoords) {
                    var cumDp = 0f
                    var result = 0f
                    for (j in 1 until keyMinutes.size) {
                        val spanStart = keyMinutes[j - 1]
                        val spanEnd = keyMinutes[j]
                        if (defaultTermMin <= spanEnd) {
                            val posInSpan = (defaultTermMin - spanStart).coerceAtLeast(0)
                            val spanMin = spanEnd - spanStart
                            result = cumDp + if (spanMin > compressedCapMin)
                                compressedCapDp * posInSpan.toFloat() / spanMin.toFloat()
                            else
                                posInSpan * dpPerMinute
                            break
                        }
                        cumDp += spanDps[j - 1]
                    }
                    result
                } else {
                    (defaultTermMin - seg.startMin).toFloat() * dpPerMinute
                }
            } else null
            val currentTimeMarkOffsetDp: Float? = if (
                shouldShowCurrentTimeMarker && currentMinuteOfDay in seg.startMin until segmentEndMin
            ) {
                if (useCompressedCoords) {
                    var cumDp = 0f
                    var result = 0f
                    for (j in 1 until keyMinutes.size) {
                        val spanStart = keyMinutes[j - 1]
                        val spanEnd = keyMinutes[j]
                        if (currentMinuteOfDay <= spanEnd) {
                            val posInSpan = (currentMinuteOfDay - spanStart).coerceAtLeast(0)
                            val spanMin = spanEnd - spanStart
                            result = cumDp + if (spanMin > compressedCapMin)
                                compressedCapDp * posInSpan.toFloat() / spanMin.toFloat()
                            else
                                posInSpan * dpPerMinute
                            break
                        }
                        cumDp += spanDps[j - 1]
                    }
                    result
                } else {
                    (currentMinuteOfDay - seg.startMin).toFloat() * dpPerMinute
                }
            } else null

            // すべての刻み目（開始ラベル/課題/下校時刻）に10dpの最小間隔を適用
            data class TimelineMark(
                val type: Int, // 0=start, 1=due, 2=arrival, 3=departure
                val dueIndex: Int?,
                val rawOffset: Float
            )
            val minMarkGapDp = 10f
            val marks = mutableListOf<TimelineMark>()
            if (showSegmentStartTick) {
                marks += TimelineMark(type = 0, dueIndex = null, rawOffset = 0f)
            }
            rawDueOffsets.forEachIndexed { index, offset ->
                marks += TimelineMark(type = 1, dueIndex = index, rawOffset = offset)
            }
            if (rawArrivalMarkOffsetDp != null) {
                marks += TimelineMark(type = 2, dueIndex = null, rawOffset = rawArrivalMarkOffsetDp)
            }
            if (rawDepartureMarkOffsetDp != null) {
                marks += TimelineMark(type = 3, dueIndex = null, rawOffset = rawDepartureMarkOffsetDp)
            }

            val adjustedDueOffsets = rawDueOffsets.toMutableList()
            var arrivalMarkOffsetDp: Float? = rawArrivalMarkOffsetDp
            var departureMarkOffsetDp: Float? = rawDepartureMarkOffsetDp
            val sortedMarks = marks.withIndex().sortedWith(
                compareBy<IndexedValue<TimelineMark>> { it.value.rawOffset }.thenBy { it.index }
            )
            var prevAdjustedOffset = Float.NEGATIVE_INFINITY
            var prevMarkMinHeight = minMarkGapDp
            sortedMarks.forEach { marked ->
                val mark = marked.value
                val adjusted = maxOf(mark.rawOffset, prevAdjustedOffset + prevMarkMinHeight)
                when (mark.type) {
                    1 -> {
                        val idx = mark.dueIndex ?: return@forEach
                        adjustedDueOffsets[idx] = adjusted
                        // タイトル行(~14dp) + 備考がある場合は2行分(~22dp)を加算
                        val hasDes = sortedSegTicks.getOrNull(idx)?.description != null
                        prevMarkMinHeight = if (hasDes) 36f else 14f
                    }
                    2 -> { arrivalMarkOffsetDp = adjusted; prevMarkMinHeight = minMarkGapDp }
                    3 -> { departureMarkOffsetDp = adjusted; prevMarkMinHeight = minMarkGapDp }
                    else -> prevMarkMinHeight = minMarkGapDp
                }
                prevAdjustedOffset = adjusted
            }

            val compressedTotalDpAdjusted: Float? = if (useCompressedCoords) {
                // 最後の刻み目の調整後位置から下にタイトル+説明文が収まるよう余白を確保
                val lastTickOffset = adjustedDueOffsets.lastOrNull() ?: spanDps.take(sortedSegTicks.size).sum()
                val lastTickBottomPadding = if (sortedSegTicks.lastOrNull()?.description != null) 36f else 12f
                spanDps.sum()
                    .coerceAtLeast(sortedSegTicks.size * 32f)
                    .coerceAtLeast(lastTickOffset + lastTickBottomPadding)
            } else null
            // 授業コマは最低60分相当、刻み目がある非授業セグメントは圧縮座標で高さ確定
            // 5時間超の空白セグメント（刻み目なし）は高さを圧縮
            val isCompressed = seg.slotIndex == null && sortedSegTicks.isEmpty() && seg.durationMin > compressedCapMin
            val heightDp = when {
                isCompressed -> compressedCapDp.dp
                seg.slotIndex != null -> rawHeightDp.coerceAtLeast(
                    if (examTimetableUnset) maxOf((60 * dpPerMinute).dp, unsetExamCardMinHeight)
                    else (60 * dpPerMinute).dp
                )
                compressedTotalDpAdjusted != null -> compressedTotalDpAdjusted.dp
                else -> rawHeightDp
            }
            val lessonTasksForBadges = if (lesson != null && slot != null) {
                dateTasks.filter { task ->
                    taskLessonSlotIndexes[task] == slot.index
                }.sortedWith(compareBy<TaskEntity> { it.dueHour }.thenBy { it.dueMinute })
            } else {
                emptyList()
            }
            val lessonPlansForBadges = if (lesson != null && slot != null) {
                datePlans.filter { plan ->
                    planMatchesLesson(plan, lesson) && run {
                        val dueMinuteOfDay = plan.dueHour * 60 + plan.dueMinute
                        val slotStart = slot.start.hour * 60 + slot.start.minute
                        val slotEnd = slot.end.hour * 60 + slot.end.minute
                        dueMinuteOfDay in slotStart until slotEnd
                    }
                }.sortedWith(compareBy<PlanEntity> { it.dueHour }.thenBy { it.dueMinute })
            } else {
                emptyList()
            }
            val lessonTasks = if (showTaskPlanDetails) lessonTasksForBadges else emptyList()
            val lessonPlans = if (showTaskPlanDetails) lessonPlansForBadges else emptyList()
            val lessonMemo = slot?.let {
                examMemos[it.index]?.trim()?.ifBlank { null }
                    ?: lessonNotesBySlot[it.index]?.text?.trim()?.ifBlank { null }
            }
            val hasLessonTask = lessonTasksForBadges.isNotEmpty()
            val hasLessonPlan = lessonPlansForBadges.isNotEmpty()
            val hasLessonMemo = lessonMemo != null
            val hasLessonDetails = showTaskPlanDetails && (lessonTasks.isNotEmpty() || lessonPlans.isNotEmpty() || hasLessonMemo)
            val primaryTask = lessonTasksForBadges.firstOrNull()
            val primaryPlan = lessonPlansForBadges.firstOrNull()
            val lessonNoteCount = lessonTasks.count { !it.description.isNullOrBlank() } +
                lessonPlans.count { !it.description.isNullOrBlank() }
            val shouldShowLessonNotes = lessonNoteCount < 2
            data class LessonDetailItem(
                val dueHour: Int,
                val dueMinute: Int,
                val title: String,
                val note: String?,
                val isCompleted: Boolean,
                val titleColor: Color,
                val noteColor: Color,
                val titleFontWeight: FontWeight = FontWeight.Bold
            )
            val lessonDetailItems = buildList {
                lessonTasks.forEach { task ->
                    add(
                        LessonDetailItem(
                            dueHour = task.dueHour,
                            dueMinute = task.dueMinute,
                            title = task.title,
                            note = task.description?.trim()?.ifBlank { null },
                            isCompleted = task.isCompleted,
                            titleColor = if (task.isCompleted) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            noteColor = if (task.isCompleted) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )
                    )
                }
                lessonPlans.forEach { plan ->
                    add(
                        LessonDetailItem(
                            dueHour = plan.dueHour,
                            dueMinute = plan.dueMinute,
                            title = plan.title,
                            note = plan.description?.trim()?.ifBlank { null },
                            isCompleted = plan.isCompleted,
                            titleColor = if (plan.isCompleted) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            noteColor = if (plan.isCompleted) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    )
                }
                lessonMemo?.let { memo ->
                    add(
                        LessonDetailItem(
                            dueHour = 99,
                            dueMinute = 99,
                            title = memo,
                            note = null,
                            isCompleted = false,
                            titleColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            noteColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            titleFontWeight = FontWeight.Normal
                        )
                    )
                }
            }.sortedWith(compareBy<LessonDetailItem> { it.dueHour }.thenBy { it.dueMinute })
            val isCancelled = !isHoliday && !isExamSchedule && slot != null && isLessonCancelled(date, slot.index)
            val electiveOptions = if (!isHoliday && !isExamSchedule && !isCancelled && slot != null && changedLesson == null)
                resolveElectiveOptions(date, slot.index) else emptyList()

            Row(
                modifier = Modifier.fillMaxWidth().height(heightDp)
                    .bringIntoViewRequester(slotRequester)
            ) {
                // 左: 時刻ラベル + 縦線
                Box(modifier = Modifier.width(timeColWidth).fillMaxHeight()) {
                    // 縦線: 刻み目の中心から始まるよう offset でずらす
                    if (hasCompressedSpan) {
                        // 省略セグメント: 縦線は連続のまま中央に省略記号を重ねる
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = 8.dp)
                                .width(1.5.dp)
                                .fillMaxHeight()
                                .offset(y = 8.dp)
                                .background(lineColor)
                        )
                        Text(
                            text = "≈",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 16.sp,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset(x = 17.25.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = 8.dp)
                                .width(1.5.dp)
                                .fillMaxHeight()
                                .offset(y = 8.dp)
                                .background(lineColor)
                        )
                    }
                    // 時刻テキスト + 刻み目を Row で垂直中央揃え（提出期限の開始時刻と被る場合は非表示）
                    if (showSegmentStartTick) {
                        Row(
                            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatMin(seg.startMin),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .width(12.dp)
                                    .height(1.5.dp)
                                    .background(lineColor)
                            )
                        }
                    }
                    // 登校時刻マーク（セグメント途中の場合）
                    if (arrivalMarkOffsetDp != null) {
                        Row(
                            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().offset(y = arrivalMarkOffsetDp.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatMin(dayStartMin),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .width(12.dp)
                                    .height(1.5.dp)
                                    .background(lineColor)
                            )
                        }
                    }
                    // 提出期限の刻み目（課題: 赤 / 予定: 青）
                    sortedSegTicks.forEachIndexed { index, tick ->
                        val yOffset = adjustedDueOffsets.getOrElse(index) {
                            ((tick.minuteOfDay - seg.startMin).coerceAtLeast(0) * dpPerMinute)
                        }.dp
                        Row(
                            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().offset(y = yOffset),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatMin(tick.minuteOfDay),
                                style = MaterialTheme.typography.labelSmall,
                                color = tick.color,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .width(12.dp)
                                    .height(2.dp)
                                    .background(tick.color)
                            )
                        }
                    }
                    // 下校時刻マーク（セグメント途中の場合）
                    if (departureMarkOffsetDp != null) {
                        Row(
                            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().offset(y = departureMarkOffsetDp.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatMin(defaultTermMin),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .width(12.dp)
                                    .height(1.5.dp)
                                    .background(lineColor)
                            )
                        }
                    }
                    if (currentTimeMarkOffsetDp != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(y = (currentTimeMarkOffsetDp + timelineMarkerCenterOffsetDp).dp)
                                .padding(end = 1.dp)
                                .width(16.dp)
                                .height(2.5.dp)
                                .background(MaterialTheme.colorScheme.error, RoundedCornerShape(50))
                        )
                    }
                }

                // 右: コンテンツ
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = 8.dp, end = 4.dp, bottom = 2.dp)
                ) {
                    val overlayTickReserveWidth = if (slot != null && sortedSegTicks.isNotEmpty()) {
                        with(density) {
                            textMeasurer.measure(
                                text = "\u2713 " + "あ".repeat(7),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1
                            ).size.width.toDp()
                        } + 6.dp
                    } else {
                        0.dp
                    }
                    if (slot != null) {
                        Card(
                            modifier = Modifier
                                .testTag("timetable-slot-$date-${slot.index}")
                                .fillMaxSize()
                                .padding(start = overlayTickReserveWidth)
                                .offset(y = 8.dp)
                                .combinedClickable(
                                    onClick = {
                                        when {
                                            examTimetableUnset -> onConfigureExamTimetable()
                                            lesson == null && secondTermUnset -> secondTermUnsetDisplay.onOpen(date)
                                            primaryTask != null -> onOpenTask(primaryTask)
                                            primaryPlan != null -> onOpenPlan(primaryPlan)
                                        }
                                    },
                                    onLongClick = if ((!isExamSchedule && !isHoliday) || lesson != null) {
                                        {
                                            hapticDaySchedule.performHapticFeedback(HapticFeedbackType.LongPress)
                                            lessonActionDialog = LessonActionDialogData(
                                                lesson = lesson,
                                                originalLesson = originalLesson,
                                                isChanged = isChangedLesson,
                                                slotIndex = slot.index,
                                                lessonStartTime = slot.start,
                                                cancelled = isCancelled,
                                                isExam = isExamSchedule
                                            )
                                        }
                                    } else null
                                ),
                            colors = CardDefaults.cardColors(
                                containerColor = timetableLessonContainerColor(usesNoLessonAppearance)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            val teacherInfoMaxWidth = if (hasLessonDetails) 136.dp else 176.dp
                            val teacherInfoMaxLines = if (hasLessonDetails) 1 else 2

                            Box(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                                if (examTimetableUnset && slot.index == 0) {
                                    ExamTimetableEntryIcon(Modifier.align(Alignment.TopEnd).size(24.dp))
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                slot.label,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                        if (hasLessonTask) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = LegacyTaskBadgeContainer
                                            ) {
                                                Text(
                                                    text = strHasTask,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = LegacyTaskBadgeOnContainer,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        if (isCancelled) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = MaterialTheme.colorScheme.tertiaryContainer
                                            ) {
                                                Text(
                                                    text = strCancelled,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        if (hasLessonPlan) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = strHasPlan,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    if (lesson != null) {
                                        Column(
                                            horizontalAlignment = Alignment.End,
                                            modifier = Modifier
                                                .padding(start = 12.dp)
                                                .widthIn(max = teacherInfoMaxWidth)
                                        ) {
                                            // 収まらないときだけ「他N名」にまとめる。
                                            TeacherSummaryText(
                                                teacher = lesson.teacher,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = teacherInfoMaxLines,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            if (!lesson.location.isNullOrBlank()) {
                                                Text(
                                                    text = lesson.location,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                }
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                ) {
                                    val subjectStyle = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = if (usesNoLessonAppearance) FontWeight.Normal else FontWeight.Bold
                                    )
                                    val detailTitleStyle = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    )
                                    val detailNoteStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                                    val completionMarkWidth = if (hasLessonDetails) {
                                        with(density) {
                                            textMeasurer.measure(
                                                text = "\u2713 ",
                                                style = detailTitleStyle,
                                                maxLines = 1
                                            ).size.width.toDp()
                                        }
                                    } else {
                                        0.dp
                                    }
                                    val subjectMinWidth = if (hasLessonDetails) {
                                        with(density) {
                                            textMeasurer.measure(
                                                text = "あああ",
                                                style = subjectStyle,
                                                maxLines = 1
                                            ).size.width.toDp()
                                        } + 4.dp
                                    } else {
                                        0.dp
                                    }
                                    val lessonDetailsMinWidth = 88.dp
                                    val contentGap = if (hasLessonDetails) 8.dp else 0.dp
                                    val availableContentWidth = (maxWidth - contentGap).coerceAtLeast(0.dp)

                                    fun measureWidth(text: String, isNote: Boolean = false): Dp = with(density) {
                                        textMeasurer.measure(
                                            text = text,
                                            style = if (isNote) detailNoteStyle else detailTitleStyle,
                                            maxLines = if (isNote) 2 else 1
                                        ).size.width.toDp()
                                    }

                                    val subjectPreferredWidth = if (hasLessonDetails) {
                                        with(density) {
                                            textMeasurer.measure(
                                                text = lesson?.subject ?: strNoLesson,
                                                style = subjectStyle,
                                                maxLines = 1
                                            ).size.width.toDp()
                                        }.coerceAtLeast(subjectMinWidth)
                                    } else {
                                        0.dp
                                    }

                                    val lessonDetailCandidates = if (hasLessonDetails) {
                                        buildList {
                                            lessonDetailItems.take(2).forEach { item ->
                                                add(measureWidth(item.title) + completionMarkWidth)
                                                if (shouldShowLessonNotes) {
                                                    item.note?.let { add(measureWidth(it, isNote = true)) }
                                                }
                                            }
                                        }
                                    } else {
                                        emptyList()
                                    }
                                    val lessonDetailsPreferredWidth = lessonDetailCandidates
                                        .maxOrNull()
                                        ?.coerceAtLeast(lessonDetailsMinWidth)
                                        ?: 0.dp
                                    val resolvedLessonDetailsMinWidth = lessonDetailsMinWidth
                                        .coerceAtMost((availableContentWidth * 0.4f).coerceAtLeast(72.dp))

                                    val lessonDetailsWidth = if (!hasLessonDetails) {
                                        0.dp
                                    } else if (subjectPreferredWidth + lessonDetailsPreferredWidth <= availableContentWidth) {
                                        lessonDetailsPreferredWidth
                                    } else if (subjectPreferredWidth + resolvedLessonDetailsMinWidth <= availableContentWidth) {
                                        (availableContentWidth - subjectPreferredWidth)
                                            .coerceAtLeast(resolvedLessonDetailsMinWidth)
                                    } else {
                                        resolvedLessonDetailsMinWidth
                                    }

                                    val subjectWidth = if (!hasLessonDetails) {
                                        maxWidth
                                    } else {
                                        (availableContentWidth - lessonDetailsWidth)
                                            .coerceAtLeast(subjectMinWidth)
                                    }
                                    val shouldShowOriginalChangedLesson =
                                        isChangedLesson &&
                                        lesson != null &&
                                        originalLesson.subject.isNotBlank() &&
                                        (
                                            normalizeSubjectRomanNumerals(originalLesson.subject.trim()) != normalizeSubjectRomanNumerals(lesson.subject.trim()) ||
                                            originalLesson.teacher.trim() != lesson.teacher.trim()
                                        )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .width(subjectWidth)
                                                .alpha(if (isCancelled) 0.6f else 1f)
                                                .padding(end = contentGap),
                                            verticalArrangement = Arrangement.Bottom
                                        ) {
                                            if (shouldShowOriginalChangedLesson) {
                                                Text(
                                                    text = originalLesson.subject,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough,
                                                    modifier = Modifier.alpha(0.7f)
                                                )
                                            }
                                            Text(
                                                text = lesson?.subject ?: strNoLesson,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = when {
                                                    usesNoLessonAppearance -> FontWeight.Normal
                                                    isCancelled -> FontWeight.Light
                                                    else -> FontWeight.Bold
                                                },
                                                color = if (usesNoLessonAppearance) MaterialTheme.colorScheme.onSurfaceVariant
                                                        else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textDecoration = if (isCancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null
                                            )
                                        }
                                        if (hasLessonDetails) {
                                            Column(
                                                modifier = Modifier.width(lessonDetailsWidth),
                                                horizontalAlignment = Alignment.End,
                                                verticalArrangement = Arrangement.Bottom
                                            ) {
                                                lessonDetailItems.take(2).forEach { item ->
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                        Text(
                                                            text = if (item.isCompleted) "\u2713 " else "",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = item.titleColor,
                                                            fontWeight = item.titleFontWeight,
                                                            maxLines = 1,
                                                            modifier = Modifier.width(completionMarkWidth)
                                                        )
                                                        Text(
                                                            text = item.title,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = item.titleColor,
                                                            fontWeight = item.titleFontWeight,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                                            modifier = Modifier.widthIn(
                                                                max = (lessonDetailsWidth - completionMarkWidth)
                                                                    .coerceAtLeast(0.dp)
                                                            )
                                                        )
                                                    }
                                                    if (shouldShowLessonNotes && !item.note.isNullOrBlank()) {
                                                        Text(
                                                            text = item.note,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = item.noteColor,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            fontSize = 10.sp,
                                                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (electiveOptions.isNotEmpty()) {
                            SktjfElectiveCards(electiveOptions, onOpen = { option ->
                                val content=option.content
                                val chosen=ResolvedLesson(content.subject,content.teachers.joinToString("、"),
                                    content.rooms.joinToString("、").ifBlank { null },extraLessonId=option.id)
                                lessonActionDialog=LessonActionDialogData(chosen,chosen,false,slot.index,slot.start,false,false)
                            }, modifier=Modifier.fillMaxSize().padding(start=overlayTickReserveWidth).offset(y=8.dp))
                        }
                    } else if (seg.breakLabel != null) {
                        val breakLabelHeightDp = 24f
                        val tickBlockRangesDp = sortedSegTicks.mapIndexed { index, tick ->
                            val top = adjustedDueOffsets.getOrElse(index) {
                                ((tick.minuteOfDay - seg.startMin).coerceAtLeast(0) * dpPerMinute)
                            }
                            val height = if (tick.description != null) 36f else 18f
                            top to (top + height)
                        }
                        val breakContentHeightDp = (heightDp.value - 8f).coerceAtLeast(breakLabelHeightDp)
                        val centerY = ((breakContentHeightDp - breakLabelHeightDp) / 2f).coerceAtLeast(0f)
                        val topY = 8f
                        val bottomY = (breakContentHeightDp - breakLabelHeightDp - 8f).coerceAtLeast(0f)
                        val candidateOffsets = listOf(centerY, bottomY, topY).distinct()
                        val selectedOffsetY = candidateOffsets.firstOrNull { candidate ->
                            val candidateBottom = candidate + breakLabelHeightDp
                            tickBlockRangesDp.none { (top, bottom) ->
                                candidate < bottom && candidateBottom > top
                            }
                        } ?: centerY

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 8.dp)
                        ) {
                            Text(
                                text = seg.breakLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(end = 20.dp)
                                    .offset(y = selectedOffsetY.dp)
                            )
                        }
                    }

                    sortedSegTicks.forEachIndexed { index, tick ->
                        val yOffset = adjustedDueOffsets.getOrElse(index) {
                            ((tick.minuteOfDay - seg.startMin).coerceAtLeast(0) * dpPerMinute)
                        }.dp
                        val tickCompleted = tick.task?.isCompleted == true || tick.plan?.isCompleted == true
                        val tickColor = if (tickCompleted) MaterialTheme.colorScheme.onSurfaceVariant else tick.color
                        val tickModifier = Modifier
                            .align(Alignment.TopStart)
                            .offset(y = yOffset)
                            .clickable {
                                tick.task?.let(onOpenTask)
                                tick.plan?.let(onOpenPlan)
                            }
                        Column(
                            verticalArrangement = Arrangement.spacedBy((-2).dp),
                            modifier = if (overlayTickReserveWidth > 0.dp) {
                                tickModifier.widthIn(max = overlayTickReserveWidth)
                            } else {
                                tickModifier
                            }
                        ) {
                            Text(
                                text = "${if (tickCompleted) "\u2713 " else ""}${tick.title}",
                                style = MaterialTheme.typography.labelSmall,
                                color = tickColor,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (tick.description != null) {
                                Text(
                                    text = tick.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tickColor,
                                    fontSize = 10.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 終了時刻行
        val termMin = timelineEndMin
        Row(modifier = Modifier.fillMaxWidth().height(24.dp)) {
            Box(modifier = Modifier.width(timeColWidth).fillMaxHeight()) {
                Row(
                    modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatMin(termMin),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .width(12.dp)
                            .height(1.5.dp)
                            .background(lineColor)
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekendCurrentDayMarker(
    pointsTowardWeek: Boolean,
    modifier: Modifier = Modifier
) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(
        modifier = modifier
            .width(10.dp)
            .height(16.dp)
    ) {
        val path = Path().apply {
            if (pointsTowardWeek) {
                moveTo(0f, 0f)
                lineTo(size.width, size.height / 2f)
                lineTo(0f, size.height)
            } else {
                moveTo(size.width, 0f)
                lineTo(0f, size.height / 2f)
                lineTo(size.width, size.height)
            }
            close()
        }
        drawPath(path = path, color = color)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeekScheduleTable(
    todayOverride: LocalDate?,
    dates: List<LocalDate>,
    dayTypeForDate: (LocalDate) -> DayType,
    dayTypeEntityForDate: (LocalDate) -> DayTypeEntity?,
    resolveLesson: (LocalDate, Int) -> ResolvedLesson?,
    resolveElectiveOptions: (LocalDate, Int) -> List<jp.linkserver.nittcsc.sktjf.SktjfVisibleExtra> = { _, _ -> emptyList() },
    resolveExtraLessons: (LocalDate, Int) -> List<jp.linkserver.nittcsc.sktjf.SktjfVisibleExtra> = { _, _ -> emptyList() },
    extraLessonsInvalid: Boolean = false,
    isExamScheduleDate: (LocalDate) -> Boolean = { false },
    isExamTimetableUnset: (LocalDate) -> Boolean = { false },
    onConfigureExamTimetable: (LocalDate) -> Unit = {},
    resolveExamLesson: (LocalDate, Int) -> ResolvedLesson? = { _, _ -> null },
    examNameForDate: (LocalDate) -> String? = { null },
    examSlotForDate: (LocalDate, Int) -> ClassSlot? = { _, _ -> null },
    examMemoForDate: (LocalDate, Int) -> String? = { _, _ -> null },
    resolveOriginalLesson: (LocalDate, Int) -> ResolvedLesson?,
    changedLessonForDate: (LocalDate, Int) -> ChangedLessonEntity?,
    tasks: List<TaskEntity>,
    plans: List<PlanEntity>,
    lessonNotes: List<LessonNoteEntity>,
    lessonNotesEnabled: Boolean = false,
    classSlots: List<ClassSlot> = CLASS_SLOTS,
    showCurrentTimeMarker: Boolean = false,
    onSaveLessonOverride: (LocalDate, Int, DayType) -> Unit,
    onClearLessonOverride: (LocalDate) -> Unit,
    onUpdateHolidaySpecialLabel: (LocalDate, HolidaySpecialLabel?) -> Unit,
    onAddFromLesson: ((subject: String, teacher: String, isPlan: Boolean, date: LocalDate, time: LocalTime, isExamSlot: Boolean, lessonId: Long?, extraLessonId: String?) -> Unit)? = null,
    onSetLessonCancelled: (LocalDate, Int, Boolean) -> Unit,
    onEditChangedLesson: (LocalDate, Int) -> Unit,
    onSaveLessonNote: (LocalDate, Int, String) -> Unit,
    onDeleteLessonNote: (LocalDate, Int) -> Unit,
    onSaveExamMemo: (LocalDate, Int, String) -> Unit,
    isLessonCancelled: (LocalDate, Int) -> Boolean,
    onDayClick: (LocalDate) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val today = todayOverride ?: LocalDate.now()
    val currentTime = if (showCurrentTimeMarker) rememberCurrentTime() else null
    val haptic = LocalHapticFeedback.current
    data class WeekLessonActionDialogData(
        val date: LocalDate,
        val slotIndex: Int,
        val lessonStartTime: LocalTime,
        val lesson: ResolvedLesson?,
        val originalLesson: ResolvedLesson?,
        val isChanged: Boolean,
        val cancelled: Boolean,
        val isExam: Boolean
    )
    data class WeekLessonNoteEditorData(
        val date: LocalDate,
        val slotIndex: Int,
        val lesson: ResolvedLesson,
        val currentText: String?,
        val isExam: Boolean
    )
    val slotLabelWidth = 44.dp
    // 狭い列で「未設定」が3行になっても、1限のQuizと本文が欠けない高さを確保する。
    val cellHeight = if (dates.any(isExamTimetableUnset)) {
        val textMeasurer = rememberTextMeasurer(cacheSize = 1)
        val density = LocalDensity.current
        val label = stringResource(R.string.label_exam_unset)
        val style = MaterialTheme.typography.labelMedium
        val minHeight = remember(textMeasurer, density, label, style) {
            val height = textMeasurer.measure(
                label, style,
                // 同じ段落内で1文字ずつ折り返したときの実際の行高を使う。
                constraints = androidx.compose.ui.unit.Constraints(maxWidth = 1)
            ).size.height
            with(density) {
                // 各paddingを別々にpxへ丸める実レイアウトと揃え、1pxの文字切れも避ける。
                (height + 4.dp.roundToPx() * 2 + 8.dp.roundToPx() * 2 + 28.dp.roundToPx()).toDp()
            }
        }
        maxOf(140.dp, minHeight)
    } else 140.dp
    val currentMinuteOfDay = currentTime?.let { it.hour * 60 + it.minute }
    var overrideEditingDate by remember(dates) { mutableStateOf<LocalDate?>(null) }
    var lessonActionDialog by remember(dates) { mutableStateOf<WeekLessonActionDialogData?>(null) }
    var lessonNoteEditor by remember(dates) { mutableStateOf<WeekLessonNoteEditorData?>(null) }
    val strCancelled = stringResource(R.string.label_cancelled)
    val strNoTest = stringResource(R.string.label_exam_no_test)
    val secondTermUnsetDisplay = LocalTimetableUnset.current
    val strSecondTermUnset = stringResource(R.string.label_second_term_unset)
    val lessonNotesByDateSlot = remember(lessonNotes, dates, lessonNotesEnabled) {
        if (lessonNotesEnabled) {
            lessonNotes
                .filter { it.date in dates && it.text.isNotBlank() }
                .associateBy { it.date to it.slotIndex }
        } else {
            emptyMap()
        }
    }
    val weekendCurrentMarkerSide = remember(dates, today) {
        val firstVisibleDate = dates.firstOrNull()
        val lastVisibleDate = dates.lastOrNull()
        when {
            today.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> 0
            firstVisibleDate != null &&
                today.isBefore(firstVisibleDate) &&
                !today.isBefore(firstVisibleDate.minusDays(2)) -> -1
            lastVisibleDate != null &&
                today.isAfter(lastVisibleDate) &&
                !today.isAfter(lastVisibleDate.plusDays(2)) -> 1
            else -> 0
        }
    }

    Column(
        modifier = modifier.fillMaxWidth()
    ) {
        if (extraLessonsInvalid) Text(stringResource(R.string.sktjf_additional_lessons_error),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        // ヘッダー行
        Row(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.width(slotLabelWidth))
            Box(modifier = Modifier.weight(1f)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    dates.forEach { date ->
                        val dayType = dayTypeForDate(date)
                        val dayTypeEntity = dayTypeEntityForDate(date)
                        val examName = if (isExamScheduleDate(date)) examNameForDate(date) else null
                        val isToday = date == today
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 1.dp, vertical = 4.dp)
                                .combinedClickable(
                                    onClick = { onDayClick(date) },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        overrideEditingDate = date
                                    }
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val circleModifier = if (isToday)
                                Modifier.width(36.dp).height(36.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50.dp))
                            else
                                Modifier.width(36.dp).height(36.dp)
                            Box(
                                modifier = circleModifier,
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(dayOfWeekRes(date.dayOfWeek)),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isToday) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = examName ?: dayTypeDisplayText(
                                    dayType,
                                    dayTypeEntity?.overrideLessonDayOfWeek,
                                    dayTypeEntity?.holidaySpecialLabel
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (weekendCurrentMarkerSide != 0) {
                    WeekendCurrentDayMarker(
                        pointsTowardWeek = weekendCurrentMarkerSide > 0,
                        modifier = Modifier
                            .align(if (weekendCurrentMarkerSide < 0) Alignment.TopStart else Alignment.TopEnd)
                            .offset(x = if (weekendCurrentMarkerSide < 0) (-2).dp else (-4).dp)
                            .padding(top = 14.dp)
                    )
                }
            }
        }

        // スロット行
        classSlots.forEachIndexed { i, slot ->
            Row(modifier = Modifier.fillMaxWidth().height(cellHeight)) {
                // 左の校時ラベル
                Column(
                    modifier = Modifier
                        .width(slotLabelWidth)
                        .fillMaxHeight()
                        .padding(start = 2.dp, end = 2.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "${i + 1}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = slot.start.let { "${it.hour}:${it.minute.toString().padStart(2,'0')}" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "↕",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = slot.end.let { "${it.hour}:${it.minute.toString().padStart(2,'0')}" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 各曜日のセル
                dates.forEach { date ->
                    val dayType = dayTypeForDate(date)
                    val isExamDate = isExamScheduleDate(date)
                    val examUnset = isExamTimetableUnset(date)
                    val examSlot = if (isExamDate) examSlotForDate(date, slot.index) else null
                    val dateSlot = examSlot ?: slot
                    val isExamSlot = isExamDate && examSlot != null
                    val isHoliday = dayType == DayType.HOLIDAY && !isExamDate
                    val resolvedLesson = when {
                        isHoliday -> null
                        isExamSlot -> resolveExamLesson(date, slot.index)
                        isExamDate -> null
                        else -> resolveLesson(date, slot.index)
                    }
                    val lesson = resolvedLesson
                    val additionalLessons = if (!isHoliday && !isExamDate) resolveExtraLessons(date, slot.index) else emptyList()
                    val extraCount = if (lesson == null) (additionalLessons.size - 1).coerceAtLeast(0) else additionalLessons.size
                    val usesNoLessonAppearance = lesson.usesNoLessonAppearance() && additionalLessons.isEmpty()
                    val changedLesson = if (!isHoliday && !isExamDate) changedLessonForDate(date, slot.index) else null
                    val originalLesson = if (!isHoliday && !isExamDate && changedLesson != null) resolveOriginalLesson(date, slot.index) else null
                    val isChangedLesson = changedLesson != null && originalLesson != null
                    val slotStartMin = dateSlot.start.hour * 60 + dateSlot.start.minute
                    val slotEndMin = dateSlot.end.hour * 60 + dateSlot.end.minute
                    val currentTimeOffsetDp = if (
                        (!isExamDate || isExamSlot) &&
                        showCurrentTimeMarker &&
                        date == today &&
                        currentMinuteOfDay != null &&
                        currentMinuteOfDay in slotStartMin until slotEndMin
                    ) {
                        ((currentMinuteOfDay - slotStartMin).toFloat() / (slotEndMin - slotStartMin).toFloat()) * cellHeight.value
                    } else {
                        null
                    }
                    val hasTask = !isHoliday && lesson != null && tasks.any { task ->
                        task.dueDate == date && taskMatchesLesson(task, lesson)
                    }
                    val hasPlan = !isHoliday && lesson != null && plans.any { plan ->
                        plan.dueDate == date && planMatchesLesson(plan, lesson)
                    }
                    val lessonMemo = examMemoForDate(date, slot.index)
                        ?: lessonNotesByDateSlot[date to slot.index]?.text?.trim()?.ifBlank { null }
                    val isCancelled = !isHoliday && !isExamDate && isLessonCancelled(date, slot.index)
                    val electiveOptions = if (!isHoliday && !isExamDate && !isCancelled && changedLesson == null)
                        resolveElectiveOptions(date, slot.index) else emptyList()
                    val bgColor = timetableLessonContainerColor(usesNoLessonAppearance)
                    val contentColor = if (usesNoLessonAppearance) MaterialTheme.colorScheme.onSurfaceVariant
                                       else MaterialTheme.colorScheme.onSurface

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(horizontal = 1.dp, vertical = 4.dp)
                    ) {
                        Card(
                            modifier = Modifier
                                .testTag("timetable-slot-$date-${slot.index}")
                                .fillMaxSize()
                                .combinedClickable(
                                    onClick = {
                                        when {
                                            examUnset -> onConfigureExamTimetable(date)
                                            lesson == null && additionalLessons.isEmpty() && !isHoliday && !isExamDate && secondTermUnsetDisplay.applies(date) -> secondTermUnsetDisplay.onOpen(date)
                                            else -> onDayClick(date)
                                        }
                                    },
                                    onLongClick = if ((!isHoliday && !isExamDate) || lesson != null) {
                                        {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (lesson == null && additionalLessons.isNotEmpty()) {
                                                onDayClick(date)
                                            } else lessonActionDialog = WeekLessonActionDialogData(
                                                date = date,
                                                slotIndex = slot.index,
                                                lessonStartTime = dateSlot.start,
                                                lesson = lesson,
                                                originalLesson = originalLesson,
                                                isChanged = isChangedLesson,
                                                cancelled = isCancelled,
                                                isExam = isExamSlot
                                            )
                                        }
                                    } else null
                                ),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = bgColor)
                        ) {
                            Box(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                                if (examUnset && slot.index == 0) {
                                    ExamTimetableEntryIcon(Modifier.align(Alignment.TopEnd).size(20.dp))
                                }
                                if (lesson != null) {
                                    Column(
                                        modifier = Modifier.align(Alignment.TopStart),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (isExamSlot) {
                                            Text(
                                                text = "%02d:%02d\n–%02d:%02d".format(
                                                    dateSlot.start.hour,
                                                    dateSlot.start.minute,
                                                    dateSlot.end.hour,
                                                    dateSlot.end.minute
                                                ),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 8.sp,
                                                    lineHeight = 9.sp
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2
                                            )
                                        }
                                        Text(
                                            text = lesson.subject,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = when {
                                                usesNoLessonAppearance -> FontWeight.Normal
                                                isCancelled -> FontWeight.Light
                                                else -> FontWeight.Bold
                                            },
                                            color = contentColor,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                            textDecoration = if (isCancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                                            modifier = Modifier.alpha(if (isCancelled) 0.6f else 1f)
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            if (isCancelled) {
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                                ) {
                                                    Text(
                                                        text = strCancelled,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            if (isChangedLesson && !isCancelled) {
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = MaterialTheme.colorScheme.secondaryContainer
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.label_changed),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            if (hasTask) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(8.dp)
                                                        .height(8.dp)
                                                        .background(LegacyTaskBadgeRed, RoundedCornerShape(50))
                                                )
                                            }
                                            if (hasPlan) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(8.dp)
                                                        .height(8.dp)
                                                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                                                )
                                            }
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.align(Alignment.BottomStart).padding(end = if (extraCount > 0) 32.dp else 0.dp)
                                    ) {
                                        if (!lessonMemo.isNullOrBlank()) {
                                            Text(
                                                text = lessonMemo,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (lesson.teacher.isNotBlank()) {
                                            Text(
                                                text = lesson.teacher,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = contentColor.copy(alpha = 0.8f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (!lesson.location.isNullOrBlank()) {
                                            Text(
                                                text = lesson.location,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                                color = contentColor.copy(alpha = 0.8f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                } else if (additionalLessons.isNotEmpty()) {
                                    Column(modifier = Modifier.align(Alignment.TopStart), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(additionalLessons.first().content.subject, style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isCancelled) FontWeight.Light else FontWeight.Bold,
                                            color = contentColor, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                            textDecoration = if (isCancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                                        if (isCancelled) Text(strCancelled, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                    }
                                } else if (examUnset) {
                                    Text(
                                        text = stringResource(R.string.label_exam_unset),
                                        modifier = Modifier.align(Alignment.Center).padding(top = if (slot.index == 0) 28.dp else 0.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else if (!isHoliday && !isExamDate && secondTermUnsetDisplay.applies(date)) {
                                    Text(
                                        text = strSecondTermUnset,
                                        modifier = Modifier.align(Alignment.Center),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else if (isExamSlot) {
                                    Column(
                                        modifier = Modifier.align(Alignment.Center),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = strNoTest,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "%02d:%02d\n–%02d:%02d".format(
                                                dateSlot.start.hour,
                                                dateSlot.start.minute,
                                                dateSlot.end.hour,
                                                dateSlot.end.minute
                                            ),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 8.sp,
                                                lineHeight = 9.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2
                                        )
                                    }
                                }
                                if (extraCount > 0) SktjfAdditionalLessonCount(extraCount, Modifier.align(Alignment.BottomEnd))
                                if (electiveOptions.isNotEmpty()) SktjfElectiveCards(electiveOptions, onOpen = { option ->
                                    val content=option.content
                                    val chosen=ResolvedLesson(content.subject,content.teachers.joinToString("、"),
                                        content.rooms.joinToString("、").ifBlank { null },extraLessonId=option.id)
                                    lessonActionDialog=WeekLessonActionDialogData(date,slot.index,dateSlot.start,chosen,chosen,false,false,false)
                                }, modifier=Modifier.fillMaxSize())
                            }
                        }
                        if (currentTimeOffsetDp != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp)
                                    .offset(y = currentTimeOffsetDp.dp)
                                    .height(2.5.dp)
                                    .background(MaterialTheme.colorScheme.error, RoundedCornerShape(50))
                            )
                        }
                    }
                }
            }
        }
    }

    lessonActionDialog?.let { target ->
        val actionLesson = target.lesson
        LessonActionDialog(
            date = target.date,
            slotIndex = target.slotIndex,
            lesson = target.lesson,
            originalLesson = target.originalLesson,
            isChanged = target.isChanged,
            cancelled = target.cancelled,
            isExam = target.isExam,
            onDismiss = { lessonActionDialog = null },
            onAddTask = if (actionLesson != null && onAddFromLesson != null) {
                {
                    lessonActionDialog = null
                    onAddFromLesson(actionLesson.subject, actionLesson.teacher, false, target.date, target.lessonStartTime, target.isExam, actionLesson.lessonId, actionLesson.extraLessonId)
                }
            } else null,
            onAddPlan = if (actionLesson != null && onAddFromLesson != null) {
                {
                    lessonActionDialog = null
                    onAddFromLesson(actionLesson.subject, actionLesson.teacher, true, target.date, target.lessonStartTime, target.isExam, actionLesson.lessonId, actionLesson.extraLessonId)
                }
            } else null,
            onToggleCancelled = if (!target.isExam && actionLesson != null) {
                {
                    onSetLessonCancelled(target.date, target.slotIndex, !target.cancelled)
                    lessonActionDialog = null
                }
            } else null,
            onChangeLesson = if (!target.isExam) {
                {
                    lessonActionDialog = null
                    onEditChangedLesson(target.date, target.slotIndex)
                }
            } else null,
            onEditNote = if (actionLesson != null && (target.isExam || lessonNotesEnabled)) {
                {
                    lessonActionDialog = null
                    val currentText = if (target.isExam) {
                        examMemoForDate(target.date, target.slotIndex)
                    } else {
                        lessonNotesByDateSlot[target.date to target.slotIndex]?.text
                    }
                    lessonNoteEditor = WeekLessonNoteEditorData(
                        date = target.date,
                        slotIndex = target.slotIndex,
                        lesson = actionLesson,
                        currentText = currentText,
                        isExam = target.isExam
                    )
                }
            } else {
                null
            }
        )
    }

    lessonNoteEditor?.let { editor ->
        LessonNoteDialog(
            date = editor.date,
            slotIndex = editor.slotIndex,
            lesson = editor.lesson,
            currentText = editor.currentText,
            isExam = editor.isExam,
            onDismiss = { lessonNoteEditor = null },
            onSave = { text ->
                if (editor.isExam) {
                    onSaveExamMemo(editor.date, editor.slotIndex, text)
                } else {
                    onSaveLessonNote(editor.date, editor.slotIndex, text)
                }
                lessonNoteEditor = null
            },
            onDelete = editor.currentText?.let {
                {
                    if (editor.isExam) {
                        onSaveExamMemo(editor.date, editor.slotIndex, "")
                    } else {
                        onDeleteLessonNote(editor.date, editor.slotIndex)
                    }
                    lessonNoteEditor = null
                }
            }
        )
    }

    overrideEditingDate?.let { date ->
        val dayTypeEntity = dayTypeEntityForDate(date)
        LessonOverrideDialog(
            date = date,
            currentDayType = dayTypeForDate(date),
            currentOverrideDayOfWeek = dayTypeEntity?.overrideLessonDayOfWeek,
            currentOverrideDayType = dayTypeEntity?.overrideLessonDayType,
            currentHolidaySpecialLabel = dayTypeEntity?.holidaySpecialLabel,
            onDismiss = { overrideEditingDate = null },
            onApply = { dayOfWeek, dayTypeValue, holidayLabel ->
                if (dayTypeValue == DayType.HOLIDAY) {
                    onUpdateHolidaySpecialLabel(date, holidayLabel)
                } else {
                    if (dayOfWeek == null) {
                        onClearLessonOverride(date)
                    } else {
                        onSaveLessonOverride(date, dayOfWeek, dayTypeValue)
                    }
                }
                overrideEditingDate = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChangeLessonScreen(
    date: LocalDate,
    slotLabel: String,
    originalLesson: ResolvedLesson,
    initialLesson: ResolvedLesson,
    subjectSuggestions: List<String>,
    subjectTeacherCandidates: Map<String, List<String>>,
    subjectTeacherLocationCandidates: Map<Pair<String, String>, List<String>>,
    subjectLocationCandidates: Map<String, List<String>>,
    canClear: Boolean,
    onSave: (String, String, String?) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    var subject by rememberSaveable(date.toEpochDay(), slotLabel, initialLesson.subject) {
        mutableStateOf(initialLesson.subject)
    }
    var teacher by rememberSaveable(date.toEpochDay(), slotLabel, initialLesson.teacher) {
        mutableStateOf(initialLesson.teacher)
    }
    var autoFilledTeacher by rememberSaveable(date.toEpochDay(), slotLabel) {
        mutableStateOf(initialLesson.teacher.takeIf { !canClear && it.isNotBlank() })
    }
    var autoFilledSubject by rememberSaveable(date.toEpochDay(), slotLabel) {
        mutableStateOf(initialLesson.subject.trim())
    }
    var location by rememberSaveable(date.toEpochDay(), slotLabel, initialLesson.location) {
        mutableStateOf(initialLesson.location.orEmpty())
    }
    var subjectEditedByUser by rememberSaveable(date.toEpochDay(), slotLabel) {
        mutableStateOf(false)
    }
    var showDiscardConfirmDialog by rememberSaveable(date.toEpochDay(), slotLabel) {
        mutableStateOf(false)
    }
    val canSave = subject.trim().isNotBlank()
    val hasUnsavedChanges =
        subject != initialLesson.subject ||
            teacher != initialLesson.teacher ||
            location != initialLesson.location.orEmpty()

    fun handleBackRequest() {
        if (hasUnsavedChanges) {
            showDiscardConfirmDialog = true
        } else {
            onBack()
        }
    }

    BackHandler { handleBackRequest() }

    if (showDiscardConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirmDialog = false },
            title = { Text(stringResource(R.string.dialog_unsaved_task_changes_title)) },
            text = { Text(stringResource(R.string.dialog_unsaved_task_changes_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardConfirmDialog = false
                        onBack()
                    }
                ) {
                    Text(stringResource(R.string.btn_discard_changes))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirmDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    val teacherCandidates = remember(subject, subjectTeacherCandidates) {
        val key = subjectTeacherCandidates.keys.firstOrNull { sameSubject(it, subject) }
        key?.let { subjectTeacherCandidates[it].orEmpty() } ?: emptyList()
    }
    val subjectLocationOptions = remember(subject, subjectLocationCandidates) {
        val key = subjectLocationCandidates.keys.firstOrNull { sameSubject(it, subject) }
        key?.let { subjectLocationCandidates[it].orEmpty() } ?: emptyList()
    }
    val teacherLocationOptions = remember(subject, teacher, subjectTeacherLocationCandidates) {
        val key = subjectTeacherLocationCandidates.keys.firstOrNull {
            sameSubject(it.first, subject) && it.second.equals(teacher.trim(), ignoreCase = true)
        }
        key?.let { subjectTeacherLocationCandidates[it].orEmpty() } ?: emptyList()
    }
    val filteredSubjectSuggestions = remember(subject, subjectSuggestions) {
        val query = subject.trim()
        subjectSuggestions.filter { query.isBlank() || subjectContains(it, query) }.distinctBy(::subjectIdentityKey).take(8)
    }

    LaunchedEffect(subject.trim(), subjectEditedByUser, teacherCandidates) {
        if (!subjectEditedByUser && autoFilledTeacher == null) return@LaunchedEffect
        if (sameSubject(subject, autoFilledSubject) &&
            subjectTeacherCandidates.keys.none { sameSubject(it, subject) }
        ) return@LaunchedEffect
        val result = updateTeacherAutoFill(teacher, autoFilledTeacher, teacherCandidates)
        teacher = result.teacher
        autoFilledTeacher = result.autoFilledTeacher
        autoFilledSubject = subject.trim()
    }

    LaunchedEffect(subject.trim(), teacher.trim(), subjectEditedByUser, teacherLocationOptions, subjectLocationOptions) {
        if (!subjectEditedByUser) return@LaunchedEffect
        val uniqueLocation = when {
            teacherLocationOptions.size == 1 -> teacherLocationOptions.first()
            teacher.trim().isBlank() && subjectLocationOptions.size == 1 -> subjectLocationOptions.first()
            else -> null
        }
        if (!uniqueLocation.isNullOrBlank()) {
            location = uniqueLocation
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_change_lesson)) },
                navigationIcon = {
                    IconButton(onClick = ::handleBackRequest) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.btn_back)
                        )
                    }
                },
                actions = {
                    Button(
                        onClick = { onSave(subject.trim(), teacher.trim(), location.trim().ifBlank { null }) },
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
            Card(
                colors = CardDefaults.cardColors(containerColor = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${date.format(dateFormatter)} / $slotLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.label_current_lesson),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = originalLesson.subject,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (originalLesson.teacher.isNotBlank()) {
                        Text(
                            text = originalLesson.teacher,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!originalLesson.location.isNullOrBlank()) {
                        Text(
                            text = originalLesson.location,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = appCardContainerColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.label_replacement_lesson),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = subject,
                        onValueChange = {
                            subject = it
                            subjectEditedByUser = true
                        },
                        label = { Text(stringResource(R.string.label_task_subject)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    if (filteredSubjectSuggestions.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            filteredSubjectSuggestions.forEach { suggestion ->
                                FilterChip(
                                    selected = sameSubject(suggestion, subject),
                                    onClick = {
                                        subject = suggestion
                                        subjectEditedByUser = true
                                    },
                                    label = { Text(suggestion) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = teacher,
                        onValueChange = { teacher = it; autoFilledTeacher = null },
                        label = { Text(stringResource(R.string.label_task_teacher)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    if (teacherCandidates.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            teacherCandidates.forEach { candidate ->
                                FilterChip(
                                    selected = candidate.equals(teacher.trim(), ignoreCase = true),
                                    onClick = { teacher = candidate; autoFilledTeacher = null },
                                    label = { Text(candidate) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text(stringResource(R.string.placeholder_location)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    val locationSuggestions = if (teacher.trim().isNotBlank()) teacherLocationOptions else subjectLocationOptions
                    if (locationSuggestions.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            locationSuggestions.forEach { candidate ->
                                FilterChip(
                                    selected = candidate.equals(location.trim(), ignoreCase = true),
                                    onClick = { location = candidate },
                                    label = { Text(candidate) }
                                )
                            }
                        }
                    }
                }
            }

            if (canClear) {
                OutlinedButton(
                    onClick = onClear,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.btn_clear_lesson_change))
                }
            }
            }
        }
    }
}

@Composable
private fun LessonActionDialog(
    date: LocalDate,
    slotIndex: Int,
    lesson: ResolvedLesson?,
    originalLesson: ResolvedLesson?,
    isChanged: Boolean,
    cancelled: Boolean,
    isExam: Boolean = false,
    onDismiss: () -> Unit,
    onAddTask: (() -> Unit)?,
    onAddPlan: (() -> Unit)?,
    onToggleCancelled: (() -> Unit)?,
    onChangeLesson: (() -> Unit)?,
    onEditNote: (() -> Unit)?
) {
    val strDialogTitle = stringResource(
        if (isExam) R.string.dialog_exam_action_title else R.string.dialog_lesson_action_title
    )
    val strAddFromLessonTitle = stringResource(
        if (isExam) R.string.dialog_add_from_exam_title else R.string.dialog_add_from_lesson_title
    )
    val strAddTask = stringResource(R.string.dialog_add_task_from_lesson)
    val strAddPlan = stringResource(R.string.dialog_add_plan_from_lesson)
    val strSetCancelled = stringResource(R.string.dialog_mark_lesson_cancelled)
    val strClearCancelled = stringResource(R.string.dialog_unmark_lesson_cancelled)
    val strChangeLesson = stringResource(R.string.dialog_change_lesson)
    val strEditNote = stringResource(
        if (isExam) R.string.dialog_edit_exam_memo else R.string.dialog_edit_lesson_note
    )
    val strCancelDialog = stringResource(R.string.btn_cancel)
    val strActionHint = stringResource(R.string.dialog_lesson_action_hint)
    val strStatusCancelled = stringResource(R.string.label_lesson_status_cancelled)
    val strStatusNormal = stringResource(R.string.label_lesson_status_normal)
    val strNoLesson = stringResource(R.string.label_no_class_short)
    val strSlotInfo = stringResource(R.string.label_lesson_slot_info, date.format(dateFormatter), slotIndex + 1)
    val useExpressiveDesign = LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strDialogTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = strSlotInfo,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!isExam && lesson != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (cancelled) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = if (cancelled) strStatusCancelled else strStatusNormal,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (cancelled) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = appDialogSectionColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = lesson?.subject ?: strNoLesson,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = when {
                                lesson == null -> FontWeight.Normal
                                cancelled -> FontWeight.Light
                                else -> FontWeight.Bold
                            },
                            textDecoration = if (cancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                            modifier = Modifier.alpha(if (cancelled) 0.65f else 1f)
                        )
                        if (lesson != null && isChanged && originalLesson != null && originalLesson.subject.isNotBlank()) {
                            Text(
                                text = originalLesson.subject,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough,
                                modifier = Modifier.alpha(0.7f)
                            )
                        }
                        if (!lesson?.teacher.isNullOrBlank()) {
                            Text(
                                text = lesson.teacher,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (onAddTask != null || onAddPlan != null) {
                    Text(
                        text = "$strAddFromLessonTitle / $strActionHint",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (useExpressiveDesign && onAddTask != null && onAddPlan != null) {
                    AppSplitButton(
                        modifier = Modifier.fillMaxWidth(),
                        primaryLabel = { Text(strAddTask, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                        onPrimaryClick = onAddTask,
                        secondaryLabel = { Text(strAddPlan, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                        onSecondaryClick = onAddPlan
                    )
                } else {
                    if (onAddTask != null) {
                        Button(
                            onClick = onAddTask,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(strAddTask) }
                    }
                    if (onAddPlan != null) {
                        OutlinedButton(
                            onClick = onAddPlan,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(strAddPlan) }
                    }
                }
                if (onChangeLesson != null || onToggleCancelled != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onChangeLesson != null) {
                            TextButton(
                                onClick = onChangeLesson,
                                modifier = Modifier.weight(1f)
                            ) { Text(strChangeLesson) }
                        }
                        if (onToggleCancelled != null) {
                            TextButton(
                                onClick = onToggleCancelled,
                                modifier = Modifier.weight(1f),
                                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            ) {
                                Text(
                                    text = if (cancelled) strClearCancelled else strSetCancelled,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
                if (onEditNote != null) {
                    OutlinedButton(
                        onClick = onEditNote,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strEditNote)
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(strCancelDialog) }
            }
        }
    )
}

@Composable
private fun LessonNoteDialog(
    date: LocalDate,
    slotIndex: Int,
    lesson: ResolvedLesson,
    currentText: String?,
    isExam: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: (() -> Unit)?
) {
    var text by remember(date, slotIndex, currentText) { mutableStateOf(currentText.orEmpty()) }
    val trimmed = text.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isExam) R.string.dialog_exam_memo_title else R.string.dialog_lesson_note_title
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.label_lesson_slot_info,
                        date.format(dateFormatter),
                        slotIndex + 1
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = lesson.subject,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(
                            stringResource(
                                if (isExam) R.string.label_exam_memo else R.string.label_lesson_note_text
                            )
                        )
                    },
                    placeholder = {
                        Text(
                            stringResource(
                                if (isExam) R.string.hint_exam_memo_text else R.string.hint_lesson_note_text
                            )
                        )
                    },
                    minLines = 3,
                    maxLines = 5
                )
            }
        },
        confirmButton = {
            Button(
                enabled = trimmed.isNotBlank(),
                onClick = { onSave(trimmed) }
            ) {
                Text(stringResource(R.string.btn_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onDelete != null) {
                    OutlinedButton(onClick = onDelete) {
                        Text(stringResource(R.string.btn_delete_lesson_note))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        }
    )
}

@Composable
internal fun LessonOverrideDialog(
    date: LocalDate,
    currentDayType: DayType,
    currentOverrideDayOfWeek: Int?,
    currentOverrideDayType: DayType?,
    currentHolidaySpecialLabel: HolidaySpecialLabel?,
    showDayTypeSelector: Boolean = true,
    onDismiss: () -> Unit,
    onApply: (Int?, DayType, HolidaySpecialLabel?) -> Unit
) {
    val effectiveShowDayTypeSelector = showDayTypeSelector && LocalAbTimetableEnabled.current
    var selectedDayOfWeek by remember(date, currentOverrideDayOfWeek) {
        mutableStateOf(currentOverrideDayOfWeek ?: date.dayOfWeek.value.coerceIn(1, 5))
    }
    var scheduleOverrideEnabled by remember(date, currentOverrideDayOfWeek) {
        mutableStateOf(currentOverrideDayOfWeek != null)
    }
    var selectedDayType by remember(date, currentDayType, currentOverrideDayType) {
        mutableStateOf(
            (currentOverrideDayType ?: currentDayType).takeIf { it != DayType.HOLIDAY } ?: DayType.A
        )
    }
    var dayOfWeekExpanded by remember { mutableStateOf(false) }
    var dayTypeExpanded by remember { mutableStateOf(false) }
    var holidayLabelExpanded by remember { mutableStateOf(false) }
    var selectedHolidayLabel by remember(date, currentHolidaySpecialLabel) {
        mutableStateOf(currentHolidaySpecialLabel)
    }
    val canUseScheduleMode = currentDayType != DayType.HOLIDAY
    var holidayDialogMode by remember(date, currentDayType) {
        mutableStateOf(
            if (currentDayType == DayType.HOLIDAY) {
                HolidayDialogMode.LABEL
            } else {
                HolidayDialogMode.SCHEDULE
            }
        )
    }

    val weekdayOptions = remember {
        listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    }
    val holidayLabelOptions = HolidaySpecialLabel.entries.filter { it.isSelectable }
    val previewDayType = when {
        holidayDialogMode == HolidayDialogMode.LABEL &&
            (selectedHolidayLabel != null || currentDayType == DayType.HOLIDAY) -> DayType.HOLIDAY
        effectiveShowDayTypeSelector -> selectedDayType
        else -> currentDayType
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_lesson_override_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = appDialogSectionColor(standardColor = MaterialTheme.colorScheme.surfaceContainerLow)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = date.format(dateFormatter),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${stringResource(dayOfWeekRes(date.dayOfWeek))} / ${stringResource(dayTypeRes(currentDayType))}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = stringResource(
                        if (holidayDialogMode == HolidayDialogMode.SCHEDULE) {
                            R.string.desc_holiday_mode_schedule
                        } else {
                            R.string.desc_holiday_mode_label
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = holidayDialogMode == HolidayDialogMode.SCHEDULE,
                        onClick = { if (canUseScheduleMode) holidayDialogMode = HolidayDialogMode.SCHEDULE },
                        enabled = canUseScheduleMode,
                        label = { Text(stringResource(R.string.label_holiday_mode_schedule)) }
                    )
                    FilterChip(
                        selected = holidayDialogMode == HolidayDialogMode.LABEL,
                        onClick = { holidayDialogMode = HolidayDialogMode.LABEL },
                        label = { Text(stringResource(R.string.label_holiday_mode_label)) }
                    )
                }

                if (holidayDialogMode == HolidayDialogMode.SCHEDULE) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.label_override_weekday), style = MaterialTheme.typography.titleSmall)
                            OutlinedButton(
                                onClick = { dayOfWeekExpanded = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (scheduleOverrideEnabled) {
                                            stringResource(dayOfWeekRes(DayOfWeek.of(selectedDayOfWeek)))
                                        } else {
                                            stringResource(R.string.label_none)
                                        }
                                    )
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                                }
                            }
                        }
                        DropdownMenu(
                            expanded = dayOfWeekExpanded,
                            onDismissRequest = { dayOfWeekExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.label_none)) },
                                onClick = {
                                    scheduleOverrideEnabled = false
                                    dayOfWeekExpanded = false
                                }
                            )
                            weekdayOptions.forEach { dayOfWeek ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(dayOfWeekRes(dayOfWeek))) },
                                    onClick = {
                                        selectedDayOfWeek = dayOfWeek.value
                                        scheduleOverrideEnabled = true
                                        dayOfWeekExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (effectiveShowDayTypeSelector && holidayDialogMode == HolidayDialogMode.SCHEDULE) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.label_override_day_type), style = MaterialTheme.typography.titleSmall)
                            OutlinedButton(
                                onClick = { dayTypeExpanded = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(stringResource(dayTypeRes(selectedDayType)))
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                                }
                            }
                        }
                        DropdownMenu(
                            expanded = dayTypeExpanded,
                            onDismissRequest = { dayTypeExpanded = false }
                        ) {
                            listOf(DayType.A, DayType.B).forEach { dayType ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(dayTypeRes(dayType))) },
                                    onClick = {
                                        selectedDayType = dayType
                                        dayTypeExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (holidayDialogMode == HolidayDialogMode.LABEL) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.label_holiday_special_label), style = MaterialTheme.typography.titleSmall)
                            OutlinedButton(
                                onClick = { holidayLabelExpanded = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        selectedHolidayLabel?.let { stringResource(it.textResources().title) }
                                            ?: stringResource(R.string.label_holiday_special_label_none)
                                    )
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                                }
                            }
                        }
                        DropdownMenu(
                            expanded = holidayLabelExpanded,
                            onDismissRequest = { holidayLabelExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.label_holiday_special_label_none)) },
                                onClick = {
                                    selectedHolidayLabel = null
                                    holidayLabelExpanded = false
                                }
                            )
                            holidayLabelOptions.forEach { label ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(label.textResources().title)) },
                                    onClick = {
                                        selectedHolidayLabel = label
                                        holidayLabelExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onApply(
                        selectedDayOfWeek.takeIf {
                            holidayDialogMode == HolidayDialogMode.SCHEDULE && scheduleOverrideEnabled
                        },
                        previewDayType,
                        selectedHolidayLabel.takeIf { holidayDialogMode == HolidayDialogMode.LABEL }
                    )
                },
                enabled = holidayDialogMode != HolidayDialogMode.LABEL ||
                    currentDayType == DayType.HOLIDAY || selectedHolidayLabel != null
            ) {
                Text(stringResource(R.string.btn_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        }
    )
}

@Composable
internal fun dayTypeDisplayText(
    dayType: DayType,
    overrideLessonDayOfWeek: Int?,
    holidaySpecialLabel: HolidaySpecialLabel? = null
): String {
    val baseLabel = if (dayType == DayType.HOLIDAY && holidaySpecialLabel != null) {
        stringResource(holidaySpecialLabel.textResources().short)
    } else if (!LocalAbTimetableEnabled.current && dayType != DayType.HOLIDAY) {
        stringResource(R.string.daytype_regular)
    } else {
        stringResource(dayTypeRes(dayType))
    }
    return if (overrideLessonDayOfWeek == null || dayType == DayType.HOLIDAY) baseLabel
        else "$baseLabel(${stringResource(dayOfWeekRes(DayOfWeek.of(overrideLessonDayOfWeek)))})"
}

@Composable
private fun examCalendarLabelText(label: HolidaySpecialLabel?): String? =
    label?.takeIf { it.usesExamTimetable }?.let { stringResource(it.textResources().short) }

@Composable
private fun calendarDateTextColor(
    date: LocalDate,
    dayTypeEntity: DayTypeEntity?,
    defaultColor: Color
): Color {
    val specialLabel = dayTypeEntity?.holidaySpecialLabel
    val ignoresHolidayColor = specialLabel?.usesRegularCalendarTextColor == true
    return when {
        date.dayOfWeek == DayOfWeek.SATURDAY -> MaterialTheme.colorScheme.primary
        date.dayOfWeek == DayOfWeek.SUNDAY -> MaterialTheme.colorScheme.error
        dayTypeEntity?.dayType == DayType.HOLIDAY && !ignoresHolidayColor ->
            MaterialTheme.colorScheme.error
        else -> defaultColor
    }
}

@Composable
private fun TableHeaderCell(text: String, width: Dp) {
    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(8.dp)
    ) {
        Text(text, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TableCell(
    width: Dp,
    borderColor: Color,
    textColor: Color,
    background: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .border(1.dp, borderColor)
            .background(background)
            .padding(8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CompositionLocalProvider(LocalContentColor provides textColor) {
                content()
            }
        }
    }
}

private fun hasCalendarPermission(context: Context): Boolean {
    val read = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR)
    val write = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR)
    return read == PackageManager.PERMISSION_GRANTED && write == PackageManager.PERMISSION_GRANTED
}

@StringRes
internal fun dayTypeRes(dayType: DayType): Int = when (dayType) {
    DayType.A -> R.string.daytype_a
    DayType.B -> R.string.daytype_b
    DayType.HOLIDAY -> R.string.daytype_holiday
}

private enum class HolidayDialogMode {
    SCHEDULE,
    LABEL
}

@StringRes
private fun dayOfWeekRes(dayOfWeek: DayOfWeek): Int = when (dayOfWeek) {
    DayOfWeek.MONDAY -> R.string.weekday_monday
    DayOfWeek.TUESDAY -> R.string.weekday_tuesday
    DayOfWeek.WEDNESDAY -> R.string.weekday_wednesday
    DayOfWeek.THURSDAY -> R.string.weekday_thursday
    DayOfWeek.FRIDAY -> R.string.weekday_friday
    DayOfWeek.SATURDAY -> R.string.weekday_saturday
    DayOfWeek.SUNDAY -> R.string.weekday_sunday
}

private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd")

private fun SettingsEntity?.toClassSlots(): List<ClassSlot> {
    val s = this ?: return CLASS_SLOTS
    return generateClassSlots(
        s.periodsPerDay, s.periodDurationMin, s.breakBetweenPeriodsMin,
        s.lunchBreakMin, s.firstPeriodStartHour, s.firstPeriodStartMinute,
        s.periodLabelStyle, s.lunchAfterPeriod
    )
}
