package jp.linkserver.nittcsc.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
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
import jp.linkserver.nittcsc.logic.computeDayLessonBodyLayout
import jp.linkserver.nittcsc.sktjf.SktjfVisibleExtra
import jp.linkserver.nittcsc.ui.components.AppFloatingToolbar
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

internal fun timetableDateNavigationBase(
    selectedDate: LocalDate,
    displayMode: OutputDisplayMode,
    today: LocalDate,
    defaultWeekFocusDate: LocalDate
): LocalDate = if (displayMode == OutputDisplayMode.WEEK) {
    timetableWeekDisplayReferenceDate(selectedDate, displayMode, today, defaultWeekFocusDate)
} else {
    selectedDate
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
    val weekDisplayReferenceDate = timetableWeekDisplayReferenceDate(
        selectedDate, displayMode, today, defaultWeekFocusDate
    )
    val dateNavigationBase = if (displayMode == OutputDisplayMode.WEEK) {
        weekDisplayReferenceDate
    } else {
        selectedDate
    }
    val shiftUnit = if (displayMode == OutputDisplayMode.DAY) 1L else 7L
    val weekDates = remember(weekDisplayReferenceDate) {
        val weekStart = weekDisplayReferenceDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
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

/**
 * Pager のスワイプ着地と外部からの日付選択（ボタン・ピッカー・検索）を同期する。
 * 描画ノードを持たず、内部の pending キューも非 Snapshot State とすることで再コンポーズを発生させない。
 */
@Composable
internal fun TimetablePagerDateSync(
    pagerState: PagerState,
    pagerPageCount: Int,
    centerPage: Int,
    displayMode: OutputDisplayMode,
    today: LocalDate,
    defaultWeekFocusDate: LocalDate,
    selectedDateState: State<LocalDate>,
    pagerAnchorDate: LocalDate,
    onPagerAnchorDateChange: (LocalDate) -> Unit,
    pagerDisplayMode: OutputDisplayMode,
    onPagerDisplayModeChange: (OutputDisplayMode) -> Unit,
    onPickDate: (LocalDate) -> Unit
) {
    val selectedDate = selectedDateState.value
    val dateNavigationBase = timetableDateNavigationBase(
        selectedDate, displayMode, today, defaultWeekFocusDate
    )
    val latestSelectedDate by rememberUpdatedState(selectedDate)
    val latestDisplayMode by rememberUpdatedState(displayMode)
    val latestToday by rememberUpdatedState(today)
    val latestDefaultWeekFocusDate by rememberUpdatedState(defaultWeekFocusDate)
    val latestPagerAnchorDate by rememberUpdatedState(pagerAnchorDate)
    val latestOnPickDate by rememberUpdatedState(onPickDate)
    val pendingEpochDays = remember { ArrayDeque<Long>() }

    LaunchedEffect(pagerState.settledPage) {
        val currentMode = latestDisplayMode
        val currentShiftUnit = if (currentMode == OutputDisplayMode.DAY) 1L else 7L
        val pageDelta = pagerState.settledPage.toLong() - centerPage.toLong()
        val settledDate = latestPagerAnchorDate.plusDays(pageDelta * currentShiftUnit)
        val currentToday = latestToday
        val isTodayWeekend = currentToday.dayOfWeek == DayOfWeek.SATURDAY ||
            currentToday.dayOfWeek == DayOfWeek.SUNDAY
        val currentWeekReferenceDate = if (isTodayWeekend) latestDefaultWeekFocusDate else currentToday
        val isWeekendCurrentWeekCenter =
            pageDelta == 0L &&
                currentMode == OutputDisplayMode.WEEK &&
                latestSelectedDate == currentToday &&
                isTodayWeekend &&
                settledDate == currentWeekReferenceDate
        if (isWeekendCurrentWeekCenter) return@LaunchedEffect
        if (settledDate != latestSelectedDate) {
            val settledEpochDay = settledDate.toEpochDay()
            pendingEpochDays.addLast(settledEpochDay)
            while (pendingEpochDays.size > 16) {
                pendingEpochDays.removeFirst()
            }
            latestOnPickDate(settledDate)
        }
        if (pageDelta == 0L) return@LaunchedEffect

        if (
            pagerState.settledPage == 0 ||
            pagerState.settledPage == pagerPageCount - 1
        ) {
            onPagerAnchorDateChange(settledDate)
            pagerState.scrollToPage(centerPage)
        }
    }

    LaunchedEffect(selectedDate, displayMode, dateNavigationBase) {
        if (pagerDisplayMode != displayMode) {
            onPagerDisplayModeChange(displayMode)
            onPagerAnchorDateChange(dateNavigationBase)
            pendingEpochDays.clear()
            if (pagerState.currentPage != centerPage) {
                pagerState.scrollToPage(centerPage)
            }
            return@LaunchedEffect
        }
        val selectedEpochDay = selectedDate.toEpochDay()
        if (pendingEpochDays.remove(selectedEpochDay)) {
            return@LaunchedEffect
        }
        if (pagerAnchorDate != dateNavigationBase) {
            onPagerAnchorDateChange(dateNavigationBase)
        }
        if (pagerState.currentPage != centerPage) {
            pagerState.scrollToPage(centerPage)
        }
    }
}

// 先読みページも通常どおり測定・描画し、縦スクロール範囲には着地した日の高さだけを使う。
internal fun Modifier.timetablePageHeight(pagerState: PagerState, page: Int) =
    layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val height = if (page == pagerState.settledPage) child.height else constraints.minHeight
        layout(child.width, height) { child.placeRelative(0, 0) }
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
