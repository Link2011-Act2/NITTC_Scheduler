package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.logic.ClassSlot
import jp.linkserver.nittcsc.logic.UpcomingLessonCandidate
import jp.linkserver.nittcsc.ui.theme.AppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class DayLessonProgressTest {
    @get:Rule val compose = createComposeRule()
    private val date = LocalDate.of(2026, 11, 9)
    private val first = UpcomingLessonCandidate(date, 0, "1/2校時", LocalTime.of(8, 40),
        LocalTime.of(10, 10), ResolvedLesson("数学", "佐藤先生", "第1教室"))
    private val next = UpcomingLessonCandidate(date, 1, "3/4校時", LocalTime.of(10, 20),
        LocalTime.of(11, 0), ResolvedLesson("物理", "田中先生"))
    private val clock = mutableStateOf(first.startsAt)
    private var tableCompositions = 0
    private fun card() = compose.onNodeWithTag("ongoing-lesson-card", useUnmergedTree = true)
    private fun text(value: String) = compose.onNodeWithText(value, useUnmergedTree = true)

    @Composable
    private fun Schedule(
        day: LocalDate = date,
        enabled: Boolean = true,
        cancelled: Boolean = false,
        details: Boolean = false,
        marker: Boolean = false
    ) {
        val slots = listOf(first, next)
        TimetableDayPage(day, if (cancelled) listOf(next) else slots, enabled, first.start.minusMinutes(10), clock) { ongoing ->
            SideEffect { tableCompositions++ }
            DayScheduleTable(
                date = day, today = date, dayType = DayType.A, ongoing = ongoing,
                markerClock = if (marker) clock else null,
                classSlots = slots.map { ClassSlot(it.slotIndex, it.slotLabel, it.start, it.end) },
                resolveLesson = { _, index -> slots[index].content },
                resolveOriginalLesson = { _, _ -> null }, changedLessonForDate = { _, _ -> null },
                dateTasks = if (details) listOf(TaskEntity(subject = "数学", title = "演習",
                    dueDate = date, dueHour = 9, dueMinute = 0, createdDate = date)) else emptyList(),
                datePlans = if (details) listOf(PlanEntity(subject = "数学", title = "発表",
                    dueDate = date, dueHour = 9, dueMinute = 5, createdDate = date)) else emptyList(),
                lessonNotes = listOf(LessonNoteEntity(date, 0, "持ち物")), lessonNotesEnabled = true,
                onOpenTask = {}, onOpenPlan = {}, onSetLessonCancelled = { _, _, _ -> },
                onEditChangedLesson = { _, _ -> }, onSaveLessonNote = { _, _, _ -> },
                onDeleteLessonNote = { _, _ -> }, onSaveExamMemo = { _, _, _ -> },
                isLessonCancelled = { _, slot -> cancelled && slot == 0 }
            )
        }
    }

    @Test fun countdownMovesIntoSlotAndOnlyProgressChangesOnMinuteTicks() {
        clock.value = first.startsAt.minusMinutes(1)
        compose.setContent { AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE) { Schedule() } }
        text("次の授業").assertIsDisplayed()
        card().assertDoesNotExist()
        compose.runOnIdle { clock.value = first.startsAt }
        compose.onNodeWithTag("upcoming-lesson-card").assertDoesNotExist()
        text("あと90分").assertIsDisplayed()
        text("持ち物").assertIsDisplayed()
        val initial = compose.runOnIdle { tableCompositions }
        val strip = text("あと90分").getUnclippedBoundsInRoot()
        for (minute in listOf(30L, 45L, 80L, 89L)) {
            compose.runOnIdle { clock.value = first.startsAt.plusMinutes(minute) }
            assertEquals(strip, text("あと${90 - minute}分").getUnclippedBoundsInRoot())
            compose.runOnIdle { assertEquals(initial, tableCompositions) }
        }
        compose.runOnIdle { clock.value = first.endsAt }
        card().assertDoesNotExist()
        text("次の授業").assertIsDisplayed()
        compose.runOnIdle { clock.value = next.startsAt }
        text("あと40分").assertIsDisplayed()
        compose.runOnIdle { clock.value = next.endsAt }
        card().assertDoesNotExist()
        compose.onNodeWithTag("upcoming-lesson-card").assertDoesNotExist()
    }

    @Test fun halfHeightGradientAndLargeTextWithDetailsAcrossThemes() {
        var dark by mutableStateOf(false)
        var dynamic by mutableStateOf(false)
        var large by mutableStateOf(false)
        clock.value = first.startsAt.plusMinutes(45)
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, darkTheme = dark, dynamicColor = dynamic) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, if (large) 2f else 1f)) {
                    Box(Modifier.width(if (large) 320.dp else 380.dp)) { Schedule(details = true, marker = true) }
                }
            }
        }
        for (night in listOf(false, true)) for (wallpaper in listOf(false, true)) {
            compose.runOnIdle { dark = night; dynamic = wallpaper; large = wallpaper }
            val label = text("あと45分").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertEquals(card().getUnclippedBoundsInRoot().bottom, label.bottom)
            text("あと45分").assertWidthIsEqualTo(18.dp)
            listOf(first.slotLabel, "課題", "予定", "数学").forEach {
                assertTrue(text(it).assertIsDisplayed().getUnclippedBoundsInRoot().left >= label.left + 12.dp)
            }
            listOf("演習", "発表", "佐藤先生", "第1教室").forEach { text(it).assertIsDisplayed() }
            val pixels = card().captureToImage().toPixelMap()
            val y = pixels.height / 4
            fun x(dp: Int) = with(compose.density) { dp.dp.roundToPx() }
            // 文字拡大時は折り返した「予定」バッジが18dpから始まる。上半分の背景は帯の内側で採る。
            val background = pixels[x(1), y]
            assertEquals(background, pixels[x(17), y])
            assertNotEquals(pixels[x(1), y], pixels[x(1), 3 * y])
            val filled = pixels.height * 3 / 5
            assertEquals(pixels[x(1), filled], pixels[x(11), filled])
            assertNotEquals(pixels[x(11), filled], pixels[x(15), filled])
            assertNotEquals(pixels[x(15), filled], pixels[x(18), filled])
            assertEquals(background, pixels[x(18), filled])
        }
    }

    @Test fun rotatedLabelStaysAtBottomAndChangesInkAcrossTheBoundary() {
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, darkTheme = false, dynamicColor = false) { Schedule() }
        }
        val density = compose.density
        val left = with(density) { 1.dp.roundToPx() }
        val right = with(density) { 11.dp.roundToPx() }
        val inset = with(density) { 10.dp.roundToPx() }
        val bottoms = listOf(90, 30, 20, 1).map { remaining ->
            compose.runOnIdle { clock.value = first.endsAt.minusMinutes(remaining.toLong()) }
            val pixels = card().captureToImage().toPixelMap()
            val boundary = pixels.height * (1f - remaining / 90f)
            val rows = (inset until pixels.height - inset).filter { y ->
                val background = pixels[left, y].luminance()
                (left until right).any { x ->
                    val contrast = pixels[x, y].luminance() - background
                    if (y < boundary) contrast < -0.15f else contrast > 0.15f
                }
            }
            // 残り20分では、細字のラベルの中央付近をバーの境界が通る。
            if (remaining == 20) {
                assertTrue(rows.any { it < boundary - inset })
                assertTrue(rows.any { it > boundary + inset })
            }
            rows.last()
        }
        assertTrue(bottoms.max() - bottoms.min() <= 1)
    }

    @Test fun cancelledOrdinaryAndOtherPagesNeverGetProgress() {
        lateinit var pager: PagerState
        var cancelled by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        compose.setContent {
            AppTheme(if (enabled) UiDesignMode.MATERIAL_3_EXPRESSIVE else UiDesignMode.MATERIAL_3) {
                pager = rememberPagerState(pageCount = { 2 })
                HorizontalPager(state = pager, beyondViewportPageCount = 1) { index ->
                    Schedule(date.plusDays(index.toLong()), enabled, cancelled)
                }
            }
        }
        card().assertIsDisplayed()
        compose.runOnIdle { runBlocking { pager.scrollToPage(1) } }
        card().assertIsNotDisplayed()
        compose.runOnIdle { runBlocking { pager.scrollToPage(0) } }
        card().assertIsDisplayed()
        compose.runOnIdle { cancelled = true }
        card().assertDoesNotExist()
        text("次の授業").assertIsDisplayed()
        compose.runOnIdle { cancelled = false; enabled = false }
        card().assertDoesNotExist()
        compose.onNodeWithTag("upcoming-lesson-card").assertDoesNotExist()
    }
}
