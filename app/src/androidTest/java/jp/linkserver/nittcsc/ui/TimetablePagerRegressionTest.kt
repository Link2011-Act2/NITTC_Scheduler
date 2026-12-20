package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.data.AppDatabase
import jp.linkserver.nittcsc.data.ChangedLessonEntity
import jp.linkserver.nittcsc.data.DayType
import jp.linkserver.nittcsc.data.SchedulerRepository
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.data.UiDesignPreferences
import jp.linkserver.nittcsc.ui.theme.AppTheme
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import kotlinx.coroutines.runBlocking

class TimetablePagerRegressionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tallerAdjacentDayOnlyExpandsPagerAfterSwipe() {
        compose.setContent {
            val state = rememberPagerState { 2 }
            HorizontalPager(state, Modifier.testTag("pager"), beyondViewportPageCount = 1) { page ->
                Box(Modifier.timetablePageHeight(state, page).height(if (page == 0) 120.dp else 260.dp))
            }
        }
        val pager = compose.onNodeWithTag("pager")
        pager.assertHeightIsEqualTo(120.dp).performTouchInput { swipeLeft() }
        pager.assertHeightIsEqualTo(260.dp).performTouchInput { swipeRight() }
        pager.assertHeightIsEqualTo(120.dp)
    }

    @Test fun changedLessonRefreshesWithoutLeavingTheSelectedDay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val repo = SchedulerRepository(db, UiDesignPreferences(context))
        val dao = db.schedulerDao()
        val store = ViewModelStore()
        val today = LocalDate.now()
        val prefs = context.getSharedPreferences("tutorial_hints", 0)
        val hintKey = "lesson_long_press_hint_shown"
        val original = prefs.all[hintKey] as? Boolean
        try {
            prefs.edit().putBoolean(hintKey, true).commit()
            runBlocking {
                repo.initialize(today)
                repo.setUsageMode(SchedulerUsageMode.GENERIC)
                dao.upsertSettings(dao.getSettings()!!.copy(initialSetupCompleted = true))
                repo.upsertDayType(today, DayType.A)
                dao.upsertChangedLesson(ChangedLessonEntity(today, 0, "数学", ""))
            }
            val model = compose.runOnIdle { SchedulerViewModel(repo).also { store.put("pager", it) } }
            compose.setContent {
                AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) { NittcSchedulerApp(model) }
            }
            fun assertSubject(subject: String) {
                compose.waitUntil(15_000) {
                    compose.onAllNodesWithText(subject).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("timetable-slot-$today-0").assertTextContains(subject)
            }
            assertSubject("数学")
            runBlocking { dao.upsertChangedLesson(ChangedLessonEntity(today, 0, "英語", "")) }
            assertSubject("英語")
        } finally {
            compose.runOnIdle { store.clear() }
            db.close()
            val editor = prefs.edit()
            if (original == null) editor.remove(hintKey) else editor.putBoolean(hintKey, original)
            editor.commit()
        }
    }
}
