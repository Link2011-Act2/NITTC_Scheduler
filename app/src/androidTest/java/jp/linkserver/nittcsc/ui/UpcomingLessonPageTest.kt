package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.data.ResolvedLesson
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.logic.*
import jp.linkserver.nittcsc.ui.theme.AppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class UpcomingLessonPageTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 11, 9)
    private val now = today.atTime(8, 10)
    private val clock = mutableStateOf(now)
    private val arrival = LocalTime.of(8, 10)
    private val selection = UpcomingLessonSelection(UpcomingLessonCandidate(today, 0, "1/2校時",
        LocalTime.of(8, 40), LocalTime.of(10, 10), ResolvedLesson("数学", "先生")), UpcomingLessonPhase.UPCOMING)

    @Test fun cardTravelsWithTodayPageAndOtherPageStartsAtTop() {
        lateinit var pager: PagerState
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE) {
                pager = rememberPagerState(pageCount = { 2 })
                HorizontalPager(pager, verticalAlignment = androidx.compose.ui.Alignment.Top,
                    beyondViewportPageCount = 1, modifier = Modifier.width(320.dp)) { index ->
                    TimetableDayPage(today.plusDays(index.toLong()), listOf(selection.candidate), true, arrival, clock) {
                        Text("時間割", Modifier.fillMaxWidth().height(80.dp).testTag("day-$index"))
                    }
                }
            }
        }
        val initialLeft = compose.onNodeWithTag("upcoming-lesson-card").getUnclippedBoundsInRoot().left
        compose.runOnIdle { runBlocking { pager.scrollToPage(0, 0.4f) } }
        val duringLeft = compose.onNodeWithTag("upcoming-lesson-card").getUnclippedBoundsInRoot().left
        assertTrue(duringLeft < initialLeft)
        compose.runOnIdle { runBlocking { pager.scrollToPage(1) } }
        compose.onNodeWithTag("upcoming-lesson-card").assertIsNotDisplayed()
        val otherTop = compose.onNodeWithTag("day-1").fetchSemanticsNode().boundsInRoot.top
        assertEquals(0f, otherTop, 1f)
        compose.runOnIdle { runBlocking { pager.scrollToPage(0) } }
        compose.onNodeWithTag("upcoming-lesson-card").assertIsDisplayed()
    }

    @Test fun firstPeriodAppearsAtArrivalWithoutLeavingSpaceBeforehand() {
        clock.value = today.atTime(arrival).minusMinutes(1)
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE) {
                TimetableDayPage(today, listOf(selection.candidate), true, arrival, clock) {
                    Text("時間割", Modifier.testTag("table"))
                }
            }
        }
        compose.onNodeWithTag("upcoming-lesson-card").assertDoesNotExist()
        assertEquals(0f, compose.onNodeWithTag("table").fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.runOnIdle { clock.value = today.atTime(arrival) }
        compose.onNodeWithText("次の授業").assertIsDisplayed()
        compose.runOnIdle { clock.value = selection.candidate.startsAt }
        compose.onNodeWithTag("upcoming-lesson-card").assertDoesNotExist()
        assertEquals(0f, compose.onNodeWithTag("table").fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test fun largeFontDarkCardKeepsSubjectAndCountdownWithoutScheduleLine() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, darkTheme = true, dynamicColor = true) {
                    Box(Modifier.width(280.dp)) { ExpressiveUpcomingLessonHero(selection.candidate, clock) }
                }
            }
        }
        compose.onNodeWithText("数学").assertIsDisplayed()
        compose.onNodeWithText("今日", substring = true).assertDoesNotExist()
        compose.onNodeWithText("1/2校時", substring = true).assertDoesNotExist()
        compose.onNodeWithText("8:40", substring = true).assertDoesNotExist()
        compose.onNodeWithText("30分", substring = true).assertIsDisplayed()
    }

    @Test fun standardModeAndFinishedDayDoNotReserveHeroSpace() {
        compose.setContent {
            Column {
                TimetableDayPage(today, listOf(selection.candidate), false, arrival, clock) { Text("通常M3") }
                TimetableDayPage(today, emptyList(), true, arrival, clock) { Text("全授業終了") }
            }
        }
        compose.onNodeWithTag("upcoming-lesson-card").assertDoesNotExist()
    }
}
