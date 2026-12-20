package jp.linkserver.nittcsc.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.ChangedLessonEntity
import jp.linkserver.nittcsc.data.DayType
import jp.linkserver.nittcsc.data.DayTypeEntity
import jp.linkserver.nittcsc.data.ResolvedLesson
import jp.linkserver.nittcsc.logic.ClassSlot
import jp.linkserver.nittcsc.logic.TimetableDateSelection
import jp.linkserver.nittcsc.logic.computeDayLessonBodyLayout
import jp.linkserver.nittcsc.sktjf.SktjfVisibleExtra
import jp.linkserver.nittcsc.ui.components.AppFloatingToolbar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

internal fun timetableWeekDisplayReferenceDate(
    selectedDate: LocalDate,
    displayMode: OutputDisplayMode,
    today: LocalDate,
    defaultWeekFocusDate: LocalDate
): LocalDate {
    val isTodayWeekend = today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY
    return if (
        displayMode == OutputDisplayMode.WEEK &&
        selectedDate == today &&
        isTodayWeekend
    ) {
        defaultWeekFocusDate
    } else {
        selectedDate
    }
}

/**
 * 上部の日付操作ツールバー。`selectedDateState` の読み取りをこのスコープに閉じ込め、
 * スワイプ着地時に下の Pager 全体が再コンポーズされないようにする。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimetableDateToolbar(
    selectedDateState: State<LocalDate>,
    displayMode: OutputDisplayMode,
    onDisplayModeChange: (OutputDisplayMode) -> Unit,
    today: LocalDate,
    defaultWeekFocusDate: LocalDate,
    useExpressiveDesign: Boolean,
    dayTypeForDate: (LocalDate) -> DayType,
    dayTypeEntityForDate: (LocalDate) -> DayTypeEntity?,
    isExamScheduleDate: (LocalDate) -> Boolean,
    examNameForDate: (LocalDate) -> String?,
    onPickDate: (LocalDate) -> Unit,
    onOpenLessonSearch: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val selectedDate = selectedDateState.value
    val isTodayWeekend = today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY
    val currentWeekReferenceDate = if (isTodayWeekend) defaultWeekFocusDate else today
    val shiftUnit = if (displayMode == OutputDisplayMode.DAY) 1L else 7L
    val weekDates = remember(selectedDate) {
        val weekStart = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        (0L..4L).map { weekStart.plusDays(it) }
    }
    val isCurrentRangeToday = remember(displayMode, selectedDate, weekDates, today, useExpressiveDesign) {
        if (displayMode == OutputDisplayMode.DAY) selectedDate == today
        else weekDates.contains(if (useExpressiveDesign) today else currentWeekReferenceDate)
    }
    val displayModeIndicatorOffset by animateDpAsState(
        targetValue = if (displayMode == OutputDisplayMode.DAY) 0.dp else 42.dp,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "DisplayModeIndicatorOffset"
    )
    var showResultDatePicker by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(vertical = 8.dp)
    ) {
        if (showResultDatePicker) {
            val datePickerState = rememberDatePickerState(
                initialSelectedDateMillis = selectedDate.toEpochDay() * 86400000L
            )
            DatePickerDialog(
                onDismissRequest = { showResultDatePicker = false },
                confirmButton = {
                    TextButton(onClick = {
                        datePickerState.selectedDateMillis?.let { onPickDate(LocalDate.ofEpochDay(it / 86400000L)) }
                        showResultDatePicker = false
                    }) { Text(stringResource(R.string.btn_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { showResultDatePicker = false }) { Text(stringResource(R.string.btn_cancel)) }
                }
            ) { DatePicker(state = datePickerState) }
        }
        val dateBarColor = timetableDateBarColor(isCurrentRangeToday)
        AppFloatingToolbar(
            containerColor = dateBarColor,
            contentColor = if (useExpressiveDesign) MaterialTheme.colorScheme.onSurface
            else contentColorFor(dateBarColor)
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
                            .offset { IntOffset(displayModeIndicatorOffset.roundToPx(), 0) }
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
                                onClick = { onDisplayModeChange(mode) },
                                modifier = Modifier.size(40.dp)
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
                val dayType = dayTypeForDate(selectedDate)
                val selectedDayTypeEntity = dayTypeEntityForDate(selectedDate)
                val selectedExamName = if (isExamScheduleDate(selectedDate)) {
                    examNameForDate(selectedDate)
                } else null
                val shortFmt = remember { DateTimeFormatter.ofPattern("MM/dd") }
                TimetableDateNavigation(
                    isWeekRange = displayMode == OutputDisplayMode.WEEK,
                    todayIndicatorDescription = if (useExpressiveDesign && isCurrentRangeToday) {
                        stringResource(
                            if (displayMode == OutputDisplayMode.DAY) R.string.m3e_lesson_today
                            else R.string.a11y_timetable_contains_today
                        )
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
                    onPrevious = { onPickDate(selectedDate.minusDays(shiftUnit)) },
                    onNext = { onPickDate(selectedDate.plusDays(shiftUnit)) },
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

private const val TIMETABLE_PAGE_COUNT = 51
private const val CENTER_PAGE = TIMETABLE_PAGE_COUNT / 2

internal class TimetablePagerPosition(
    val pager: PagerState,
    val selection: TimetableDateSelection,
    private val daysPerPage: Long
) {
    // 復元されたページ番号を選択日から二重に加算しない。
    private var anchor by mutableStateOf(selection.pageDate.minusDays((pager.currentPage - CENTER_PAGE) * daysPerPage))
    var requestedDate by mutableStateOf<LocalDate?>(null)
    val visibleDate = derivedStateOf { dateAt(pager.currentPage) }

    fun dateAt(page: Int): LocalDate = anchor.plusDays((page - CENTER_PAGE) * daysPerPage)

    suspend fun centerOn(date: LocalDate) {
        if (pager.isScrollInProgress) {
            try {
                pager.stopScroll(MutatePriority.UserInput)
            } catch (_: CancellationException) {
                // 次のドラッグが停止処理に割り込んでも、日付の監視は続ける。
                // 画面を離れた場合など、LaunchedEffect 自体のキャンセルは伝播する。
                currentCoroutineContext().ensureActive()
            }
        }
        anchor = date
        pager.requestScrollToPage(CENTER_PAGE)
    }
}

private data class PagerInput(val selected: LocalDate, val requested: LocalDate?, val settledPage: Int?)

@Composable
internal fun rememberTimetablePagerPosition(
    displayMode: OutputDisplayMode,
    today: LocalDate,
    defaultWeekFocusDate: LocalDate,
    selectedDateState: State<LocalDate>,
    onPickDate: (LocalDate) -> Unit
): TimetablePagerPosition {
    val pager = rememberPagerState(initialPage = CENTER_PAGE) { TIMETABLE_PAGE_COUNT }
    val position = remember(pager, displayMode, today, defaultWeekFocusDate) {
        Snapshot.withoutReadObservation {
            val selection = TimetableDateSelection(selectedDateState.value) {
                timetableWeekDisplayReferenceDate(it, displayMode, today, defaultWeekFocusDate)
            }
            TimetablePagerPosition(pager, selection, if (displayMode == OutputDisplayMode.DAY) 1L else 7L)
        }
    }
    val latestOnPickDate by rememberUpdatedState(onPickDate)
    LaunchedEffect(position, selectedDateState) {
        val selection = position.selection
        if (pager.isScrollInProgress || pager.currentPageOffsetFraction != 0f) {
            position.centerOn(selection.pageDate)
        }
        // 入力と着地を同じスナップショットで判定する。移動要求があれば古い着地は破棄する。
        snapshotFlow {
            PagerInput(
                selectedDateState.value,
                position.requestedDate,
                if (pager.isScrollInProgress) null else pager.settledPage
            )
        }.collect { input ->
            if (selection.moveTo(input.selected, input.requested)) {
                position.centerOn(selection.pageDate)
                if (input.requested != null) {
                    if (position.requestedDate == input.requested) position.requestedDate = null
                    latestOnPickDate(input.requested)
                }
                return@collect
            }
            val page = input.settledPage ?: return@collect
            val date = position.dateAt(page)
            if (page == 0 || page == TIMETABLE_PAGE_COUNT - 1) position.centerOn(date)
            if (selection.settle(date)) latestOnPickDate(date)
        }
    }
    return position
}

// 非表示のページを高さ 0 で測定すると、再利用時に Pager 自身のタッチ領域が消える。
// 先読みは Pager に任せ、静止時の高さには表示中のページだけを含める。
@Composable
internal fun TimetablePager(
    state: PagerState,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit
) {
    HorizontalPager(
        state = state,
        pageSpacing = 12.dp,
        verticalAlignment = Alignment.Top,
        modifier = modifier.fillMaxWidth()
    ) { page -> content(page) }
}

/** 選択中レンジに授業が存在するかどうかだけを監視し、チュートリアル判定へ通知する。 */
@Composable
internal fun TimetableLessonVisibilityObserver(
    selectedDateState: State<LocalDate>,
    displayMode: OutputDisplayMode,
    today: LocalDate,
    defaultWeekFocusDate: LocalDate,
    classSlots: List<ClassSlot>,
    dayTypeForDate: (LocalDate) -> DayType,
    isExamScheduleDate: (LocalDate) -> Boolean,
    examSlotsForDate: (LocalDate) -> List<ClassSlot>,
    resolveExamLesson: (LocalDate, Int) -> ResolvedLesson?,
    resolveLesson: (LocalDate, Int) -> ResolvedLesson?,
    onLessonDayVisibilityChanged: (Boolean) -> Unit
) {
    val selectedDate = selectedDateState.value
    val visibleDates = remember(selectedDate, displayMode, today, defaultWeekFocusDate) {
        if (displayMode == OutputDisplayMode.DAY) {
            listOf(selectedDate)
        } else {
            val ref = timetableWeekDisplayReferenceDate(selectedDate, displayMode, today, defaultWeekFocusDate)
            val weekStart = ref.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            (0L..4L).map { weekStart.plusDays(it) }
        }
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
}

/**
 * `BoxWithConstraints`（SubcomposeLayout）を使わずに、日表示コマの科目名と課題・予定・メモ詳細を
 * 1回の測定パスで配置するカスタム Layout。
 */
@Composable
internal fun DayLessonSubjectAndDetailsLayout(
    subjectMinWidthPx: Int,
    subjectPreferredWidthPx: Int,
    detailsPreferredWidthPx: Int,
    isOngoing: Boolean,
    modifier: Modifier = Modifier,
    subjectContent: @Composable () -> Unit,
    detailsContent: @Composable () -> Unit
) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            subjectContent()
            detailsContent()
        }
    ) { measurables, constraints ->
        val contentGapPx = 8.dp.roundToPx()
        val detailsMinWidthPx = 88.dp.roundToPx()
        val detailsNarrowFloorPx = 72.dp.roundToPx()
        val verticalGapPx = 4.dp.roundToPx()
        val maxWidthPx = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            (subjectPreferredWidthPx + contentGapPx + detailsPreferredWidthPx)
                .coerceAtLeast(constraints.minWidth)
        }
        val spec = computeDayLessonBodyLayout(
            maxWidthPx = maxWidthPx,
            contentGapPx = contentGapPx,
            subjectMinWidthPx = subjectMinWidthPx,
            subjectPreferredWidthPx = subjectPreferredWidthPx,
            detailsMinWidthPx = detailsMinWidthPx,
            detailsNarrowFloorPx = detailsNarrowFloorPx,
            detailsPreferredWidthPx = detailsPreferredWidthPx,
            isOngoing = isOngoing
        )
        val subjectPlaceable = measurables[0].measure(
            Constraints(
                minWidth = spec.subjectWidthPx,
                maxWidth = spec.subjectWidthPx,
                minHeight = 0,
                maxHeight = constraints.maxHeight
            )
        )
        val detailsPlaceable = measurables[1].measure(
            Constraints(
                minWidth = spec.detailsWidthPx,
                maxWidth = spec.detailsWidthPx,
                minHeight = 0,
                maxHeight = constraints.maxHeight
            )
        )
        if (spec.stackDetails) {
            val totalHeight = (subjectPlaceable.height + verticalGapPx + detailsPlaceable.height)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(maxWidthPx, totalHeight) {
                subjectPlaceable.placeRelative(0, 0)
                detailsPlaceable.placeRelative(0, subjectPlaceable.height + verticalGapPx)
            }
        } else {
            val totalHeight = maxOf(subjectPlaceable.height, detailsPlaceable.height)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(maxWidthPx, totalHeight) {
                subjectPlaceable.placeRelative(0, totalHeight - subjectPlaceable.height)
                detailsPlaceable.placeRelative(
                    (maxWidthPx - detailsPlaceable.width).coerceAtLeast(0),
                    totalHeight - detailsPlaceable.height
                )
            }
        }
    }
}

internal data class WeekDayHeaderModel(
    val date: LocalDate,
    val dayType: DayType,
    val dayTypeEntity: DayTypeEntity?,
    val isExamDate: Boolean,
    val examName: String?,
    val isToday: Boolean
)

internal data class WeekCellModel(
    val date: LocalDate,
    val dateSlot: ClassSlot,
    val isExamDate: Boolean,
    val examUnset: Boolean,
    val isExamSlot: Boolean,
    val isHoliday: Boolean,
    val lesson: ResolvedLesson?,
    val additionalLessons: List<SktjfVisibleExtra>,
    val extraCount: Int,
    val usesNoLessonAppearance: Boolean,
    val changedLesson: ChangedLessonEntity?,
    val originalLesson: ResolvedLesson?,
    val isChangedLesson: Boolean,
    val hasTask: Boolean,
    val hasPlan: Boolean,
    val lessonMemo: String?,
    val isCancelled: Boolean,
    val electiveOptions: List<SktjfVisibleExtra>
)

internal fun formatTwoDigitTimeRange(start: LocalTime, end: LocalTime): String = buildString(12) {
    appendTwoDigits(start.hour)
    append(':')
    appendTwoDigits(start.minute)
    append("\n–")
    appendTwoDigits(end.hour)
    append(':')
    appendTwoDigits(end.minute)
}

private fun StringBuilder.appendTwoDigits(value: Int) {
    if (value < 10) append('0')
    append(value)
}
