package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.AppDatabase
import jp.linkserver.nittcsc.data.ChangedLessonEntity
import jp.linkserver.nittcsc.data.DayType
import jp.linkserver.nittcsc.data.DayTypeEntity
import jp.linkserver.nittcsc.data.LessonMode
import jp.linkserver.nittcsc.data.LessonNoteEntity
import jp.linkserver.nittcsc.data.PlanEntity
import jp.linkserver.nittcsc.data.ResolvedLesson
import jp.linkserver.nittcsc.data.SchedulerRepository
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.data.UiDesignPreferences
import jp.linkserver.nittcsc.logic.CLASS_SLOTS
import jp.linkserver.nittcsc.ui.theme.AppTheme
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class TimetablePagerRegressionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tallerAdjacentDayOnlyExpandsPagerAfterSwipe() {
        compose.setContent {
            val state = rememberPagerState { 2 }
            TimetablePager(state, Modifier.testTag("pager")) { page ->
                Box(Modifier.height(if (page == 0) 120.dp else 260.dp))
            }
        }
        val pager = compose.onNodeWithTag("pager")
        pager.assertHeightIsEqualTo(120.dp).performTouchInput { swipeLeft() }
        pager.assertHeightIsEqualTo(260.dp).performTouchInput { swipeRight() }
        pager.assertHeightIsEqualTo(120.dp)
    }

    @Composable
    private fun TestDay(
        date: LocalDate,
        plans: List<PlanEntity> = emptyList(),
        requestedSlot: Int? = null,
        onHandled: () -> Unit = {}
    ) {
        DayScheduleTable(
            date = date, today = date, dayType = DayType.A,
            resolveLesson = { _, slot -> ResolvedLesson("授業$slot", "教員") },
            resolveOriginalLesson = { _, _ -> null }, changedLessonForDate = { _, _ -> null },
            dateTasks = emptyList(), datePlans = plans, lessonNotes = emptyList(),
            arrivalMin = 8 * 60 + 30,
            onOpenTask = {}, onOpenPlan = {}, onSetLessonCancelled = { _, _, _ -> },
            onEditChangedLesson = { _, _ -> }, onSaveLessonNote = { _, _, _ -> },
            onDeleteLessonNote = { _, _ -> }, onSaveExamMemo = { _, _, _ -> },
            isLessonCancelled = { _, _ -> false },
            requestedSlotIndex = requestedSlot, onRequestedSlotHandled = onHandled
        )
    }

    @Test fun plansNearSlotBoundariesLeaveRoomForTheNextTimeLabel() {
        val date = LocalDate.of(2026, 12, 23)
        val scale = mutableStateOf(1f)
        val plans = listOf(8 to 0, 8 to 30, 10 to 4, 10 to 5).mapIndexed { i, (hour, minute) ->
            PlanEntity(
                id = i + 1L, subject = "その他", title = "予定$i", dueDate = date,
                createdDate = date, dueHour = hour, dueMinute = minute
            )
        }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale.value)) {
                AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) {
                    Box(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                        TestDay(date, plans)
                    }
                }
            }
        }
        for (fontScale in listOf(1f, 1.8f)) {
            compose.runOnIdle { scale.value = fontScale }
            val labels = listOf("10:04", "10:05", "10:10", "10:20")
            for ((a, b) in labels.zipWithNext() + ("8:30" to "8:40")) {
                val first = compose.onNodeWithText(a).getUnclippedBoundsInRoot()
                val next = compose.onNodeWithText(b).getUnclippedBoundsInRoot()
                assertTrue("$fontScale / $a $first / $b $next", first.bottom <= next.top)
            }
        }
    }

    @Test fun requestingASlotAfterLayoutBringsTheLastLessonIntoView() {
        val date = LocalDate.of(2026, 12, 23)
        val requested = mutableStateOf<Int?>(null)
        val last = CLASS_SLOTS.last().index
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) {
                Box(Modifier.height(200.dp).verticalScroll(rememberScrollState())) {
                    TestDay(date, requestedSlot = requested.value) { requested.value = null }
                }
            }
        }
        compose.runOnIdle { requested.value = last }
        compose.waitUntil(5_000) { requested.value == null }
        compose.onNodeWithTag("timetable-slot-$date-$last").assertIsDisplayed()
    }

    @Test fun returningToTheFirstDayAfterThreeSwipesKeepsTheNextSwipeUsable() {
        val start = LocalDate.of(2026, 12, 20)
        val selected = mutableStateOf(start)
        compose.setContent {
            val position = rememberTimetablePagerPosition(
                OutputDisplayMode.DAY, start, start.plusDays(1), selected
            ) { selected.value = it }
            TimetablePager(position.pager, Modifier.testTag("pager")) { page ->
                val date = position.dateAt(page)
                Box(Modifier.height(if (date == start) 120.dp else 260.dp).testTag(date.toString()))
            }
        }
        val pager = compose.onNodeWithTag("pager")
        repeat(3) { pager.performTouchInput { swipeLeft() } }
        repeat(3) { pager.performTouchInput { swipeRight() } }
        pager.assertHeightIsEqualTo(120.dp)
        compose.runOnIdle { assertEquals(start, selected.value) }
        pager.performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals(start.plusDays(1), selected.value) }
        pager.assertHeightIsEqualTo(260.dp)
    }

    @Test fun crossingSeveralPagesBeforeSettlingKeepsContentAndAcceptsDateButton() {
        val start = LocalDate.of(2026, 12, 20)
        val selected = mutableStateOf(start)
        lateinit var position: TimetablePagerPosition
        lateinit var scope: CoroutineScope
        compose.setContent {
            scope = rememberCoroutineScope()
            position = rememberTimetablePagerPosition(
                OutputDisplayMode.DAY, start, start.plusDays(1), selected
            ) { selected.value = it }
            TimetablePager(position.pager, Modifier.testTag("pager")) { page ->
                Box(Modifier.height(120.dp).testTag(position.dateAt(page).toString()))
            }
        }
        val release = CompletableDeferred<Unit>()
        try {
            compose.runOnIdle {
                val pager = position.pager
                scope.launch {
                    pager.scroll(MutatePriority.UserInput) {
                        val stride = pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing
                        repeat(3) { scrollBy(stride.toFloat()) }
                        release.await()
                    }
                }
            }
            compose.waitUntil { position.pager.currentPage == position.pager.settledPage + 3 }
            val pager = compose.onNodeWithTag("pager")
            pager.assertHeightIsEqualTo(120.dp)
            compose.runOnIdle {
                assertEquals(start.plusDays(3), position.visibleDate.value)
                assertEquals(start, selected.value)
                position.requestedDate = start.plusDays(2)
            }
            compose.runOnIdle {
                assertFalse(position.pager.isScrollInProgress)
                assertEquals(start.plusDays(2), selected.value)
                assertEquals(selected.value, position.visibleDate.value)
            }
            pager.performTouchInput { swipeLeft() }.assertHeightIsEqualTo(120.dp)
            compose.runOnIdle {
                assertEquals(start.plusDays(3), selected.value)
                assertEquals(selected.value, position.visibleDate.value)
            }
        } finally {
            release.complete(Unit)
        }
    }

    @Test fun interruptingAButtonScrollWithAnotherDragKeepsDateSyncAlive() {
        val start = LocalDate.of(2026, 12, 20)
        val selected = mutableStateOf(start)
        lateinit var position: TimetablePagerPosition
        lateinit var scope: CoroutineScope
        compose.setContent {
            scope = rememberCoroutineScope()
            position = rememberTimetablePagerPosition(
                OutputDisplayMode.DAY, start, start.plusDays(1), selected
            ) { selected.value = it }
            TimetablePager(position.pager, Modifier.testTag("pager")) {
                Box(Modifier.height(120.dp))
            }
        }
        val finishing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        try {
            compose.runOnIdle {
                val pager = position.pager
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    pager.scroll(MutatePriority.UserInput) {
                        scrollBy((pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing) * 0.55f)
                        try {
                            awaitCancellation()
                        } finally {
                            // 最初のドラッグがロックを解放する前に次の入力を届ける。
                            finishing.complete(Unit)
                            withContext(NonCancellable) { release.await() }
                        }
                    }
                }
                position.requestedDate = start.plusDays(2)
            }
            compose.waitUntil(3_000) { finishing.isCompleted }
            compose.runOnIdle {
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    position.pager.scroll(MutatePriority.UserInput) { scrollBy(4f) }
                }
                release.complete(Unit)
            }
            compose.runOnIdle { position.requestedDate = start.plusDays(8) }
            compose.runOnIdle {
                assertEquals(start.plusDays(8), position.visibleDate.value)
                assertEquals(position.visibleDate.value, selected.value)
            }
            compose.onNodeWithTag("pager").performTouchInput { swipeLeft() }
            compose.runOnIdle {
                assertEquals(start.plusDays(9), selected.value)
                assertEquals(selected.value, position.visibleDate.value)
            }
        } finally {
            release.complete(Unit)
        }
    }

    @Test fun recenteringAtBothEndsAndPickingADateKeepTheToolbarAndPageTogether() {
        val start = LocalDate.of(2026, 12, 20)
        val selected = mutableStateOf(start)
        val mode = mutableStateOf(OutputDisplayMode.DAY)
        lateinit var position: TimetablePagerPosition
        compose.setContent {
            position = rememberTimetablePagerPosition(mode.value, start, start.plusDays(1), selected) {
                selected.value = it
            }
            TimetablePager(position.pager) { page ->
                Box(Modifier.height(120.dp).testTag(position.dateAt(page).toString()))
            }
        }
        fun assertPage(expected: LocalDate) {
            compose.runOnIdle { assertEquals(expected, position.visibleDate.value) }
            compose.onNodeWithTag(expected.toString()).assertHeightIsEqualTo(120.dp)
        }
        val center = compose.runOnIdle { position.pager.currentPage }
        compose.runOnIdle { position.pager.requestScrollToPage(position.pager.pageCount - 1) }
        assertPage(start.plusDays(center.toLong()))
        compose.runOnIdle {
            assertEquals(center, position.pager.currentPage)
            position.pager.requestScrollToPage(0)
        }
        assertPage(start)
        compose.runOnIdle { mode.value = OutputDisplayMode.WEEK }
        assertPage(start.plusDays(1))
        compose.runOnIdle {
            assertEquals(start, selected.value)
            mode.value = OutputDisplayMode.DAY
        }
        assertPage(start)
        compose.runOnIdle { selected.value = start.plusDays(3) }
        assertPage(start.plusDays(3))
    }

    @Test fun changedLessonRefreshesWithoutLeavingTheSelectedDay() = checkLessonUpdates(week = false)

    @Test fun weekCellRefreshesAfterEditsAndSwitchingBackFromBadges() = checkLessonUpdates(week = true)

    private fun checkLessonUpdates(week: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val repo = SchedulerRepository(db, UiDesignPreferences(context))
        val dao = db.schedulerDao()
        val store = ViewModelStore()
        val today = LocalDate.now()
        val date = if (week) today.plusDays(8L - today.dayOfWeek.value) else today
        val prefs = context.getSharedPreferences("tutorial_hints", 0)
        val hintKey = "lesson_long_press_hint_shown"
        val original = prefs.all[hintKey] as? Boolean
        try {
            prefs.edit().putBoolean(hintKey, true).commit()
            runBlocking {
                repo.initialize(today)
                repo.setUsageMode(SchedulerUsageMode.GENERIC)
                dao.upsertSettings(dao.getSettings()!!.copy(initialSetupCompleted = true))
                dao.getLessonsOnce().filter { it.dayOfWeek == 1 && it.slotIndex == 0 }.forEach {
                    dao.upsertLesson(it.copy(mode = LessonMode.ALTERNATING, aSubject = "物理", bSubject = "化学"))
                }
                dao.upsertDayType(DayTypeEntity(date, DayType.A, overrideLessonDayOfWeek = 1))
                dao.upsertChangedLesson(ChangedLessonEntity(date, 0, "数学", ""))
            }
            val model = compose.runOnIdle { SchedulerViewModel(repo).also { store.put("pager", it) } }
            compose.setContent {
                AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) { NittcSchedulerApp(model) }
            }
            val slot = hasTestTag("timetable-slot-$date-0")
            fun assertSlotText(text: String) {
                compose.waitUntil(15_000) {
                    compose.onAllNodes(slot and hasText(text)).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNode(slot).assertTextContains(text)
            }
            if (week) {
                compose.waitUntil(15_000) {
                    compose.onAllNodes(hasTestTag("timetable-slot-$today-0")).fetchSemanticsNodes().isNotEmpty()
                }
                compose.runOnIdle { model.setResultDate(date) }
                assertSlotText("数学")
                compose.onNodeWithContentDescription(context.getString(R.string.display_mode_week)).performClick()
                compose.waitUntil(15_000) {
                    compose.onAllNodes(hasTestTag("timetable-slot-${date.plusDays(1)}-0")).fetchSemanticsNodes().isNotEmpty()
                }
            }
            assertSlotText("数学")
            runBlocking { dao.upsertChangedLesson(ChangedLessonEntity(date, 0, "英語", "")) }
            assertSlotText("英語")
            runBlocking { dao.deleteChangedLesson(date, 0) }
            assertSlotText("物理")
            runBlocking { repo.upsertDayType(date, DayType.B) }
            assertSlotText("化学")
            if (week) {
                runBlocking { dao.upsertLessonNote(LessonNoteEntity(date, 0, "実験の準備")) }
                assertSlotText("実験の準備")
                runBlocking { dao.deleteLessonNote(date, 0) }
                compose.waitUntil(15_000) {
                    compose.onAllNodes(slot and hasText("実験の準備")).fetchSemanticsNodes().isEmpty()
                }
                assertSlotText("化学")
            }
            runBlocking { repo.upsertDayType(date, DayType.HOLIDAY) }
            compose.waitUntil(15_000) {
                compose.onAllNodes(slot and hasText("化学")).fetchSemanticsNodes().isEmpty()
            }
            runBlocking { repo.upsertDayType(date, DayType.A) }
            assertSlotText("物理")
        } finally {
            compose.runOnIdle { store.clear() }
            db.close()
            val editor = prefs.edit()
            if (original == null) editor.remove(hintKey) else editor.putBoolean(hintKey, original)
            editor.commit()
        }
    }
}
