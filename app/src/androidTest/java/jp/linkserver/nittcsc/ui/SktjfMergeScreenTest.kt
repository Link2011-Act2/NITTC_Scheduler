package jp.linkserver.nittcsc.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.logic.LessonWeekRange
import jp.linkserver.nittcsc.sktjf.*
import jp.linkserver.nittcsc.ui.theme.AppTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate

class SktjfMergeScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val choices = mutableStateMapOf<String, SktjfConflictChoice>()
    private val dates = mutableStateMapOf<LocalDate, SktjfConflictChoice>()
    private val math = SktjfLessonContent(1, 2, SktjfCycle.WEEKLY, "応用数学", listOf("佐藤"), listOf("301教室"),
        SktjfConditions(emptySet(), emptySet()), SktjfLessonKind.NORMAL, null)
    private val date = LocalDate.of(2026, 12, 14)
    private val document = SktjfDocument(2026, "F", date, date, "3I", "2026.F.1",
        emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    private val snapshot = SktjfApplySnapshot(null, null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())

    private fun preview(): SktjfApplyPreview {
        val subjects = listOf("英語 物理 国語 数学 英語", "応用数学 電子回路 体育 英語 物理",
            "国語 数学 実験 情報理論 体育", "物理 実験 実験 数学 実験")
        val items = subjects.flatMapIndexed { index, row ->
            row.split(" ").mapIndexed { column, title ->
                val lesson = math.copy(dayOfWeek = column + 1, period = index + 1, subject = title)
                val next = when (title) {
                    "応用数学" -> lesson.copy(rooms = listOf("302教室"))
                    "情報理論" -> lesson.copy(subject = "通信工学", teachers = listOf("高橋"))
                    else -> lesson
                }
                val status = when (title) {
                    "応用数学" -> SktjfLessonReviewStatus.CONFLICT
                    "情報理論" -> SktjfLessonReviewStatus.AUTOMATIC
                    else -> SktjfLessonReviewStatus.UNCHANGED
                }
                SktjfLessonReview("$column-$index", column + 1, index + 1, lesson.cycle, lesson, next, status)
            }
        }
        return SktjfApplyPreview(document, snapshot, emptyList(), emptyList(), lessonReview = items)
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("captureMerge") != "true") return
        val image = compose.onNodeWithTag("viewport").captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun exercise(mode: UiDesignMode, dark: Boolean, dynamic: Boolean, width: Int, height: Int, scale: Float) {
        val preview = preview()
        choices["0-1"] = SktjfConflictChoice.KEEP_LOCAL
        choices["3-2"] = SktjfConflictChoice.APPLY_INCOMING
        var applied = false
        compose.setContent {
            BoxWithConstraints {
                val density = minOf(constraints.maxWidth.toFloat() / width, constraints.maxHeight.toFloat() / height)
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    AppTheme(mode, darkTheme = dark, dynamicColor = dynamic) {
                        // アプリの表示領域だけを指定。実機の縦画面のシステムバーを横画面に持ち込まない。
                        Box(Modifier.requiredSize(width.dp, height.dp).consumeWindowInsets(WindowInsets.safeDrawing).testTag("viewport")) {
                            SktjfMergeContent(preview, choices, dates, false, 0, 0, { applied = true }, {})
                        }
                    }
                }
            }
        }
        val apply = compose.onNodeWithText(context.getString(R.string.sktjf_merge_selected_apply))
        val anchor = apply.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val name = "merge-$mode-$dark-$dynamic-$width-$scale"
        capture(name)
        compose.onAllNodes(isSelected()).assertCountEquals(0)
        compose.onNodeWithTag("merge-current").assertDoesNotExist()
        compose.onNodeWithTag("merge-incoming").assertDoesNotExist()
        compose.onNodeWithTag("sktjf-merge-1-2").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("merge-current").assertIsSelected()
        compose.onNodeWithTag("sktjf-merge-4-3").performScrollTo().performClick()
        compose.onNodeWithTag("sktjf-merge-4-3").assertIsSelected()
        compose.onNodeWithTag("merge-incoming").assertIsSelected().assertTextContains("通信工学")
        compose.onNodeWithTag("merge-current").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("sktjf-merge-4-3").assertTextContains("情報理論")
        compose.onNodeWithText(context.getString(R.string.sktjf_merge_next)).performScrollTo().performClick()
        compose.onNodeWithTag("sktjf-merge-1-2").assertIsSelected()
        compose.onNodeWithTag("merge-incoming").performScrollTo().assertIsDisplayed().performClick()
        capture("$name-selected")
        assertEquals(anchor, apply.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription(context.getString(R.string.sktjf_merge_bulk)).performClick()
        compose.onNodeWithText(context.getString(R.string.sktjf_keep_all)).performClick()
        compose.onNodeWithTag("merge-current").assertIsSelected()
        assertEquals(setOf("0-1", "3-2"), choices.keys.toSet())
        assertTrue(choices.values.all { it == SktjfConflictChoice.KEEP_LOCAL })
        assertFalse(applied)
        apply.performClick()
        compose.runOnIdle { assertTrue(applied) }
    }

    @Test fun light() = exercise(UiDesignMode.MATERIAL_3, false, false, 390, 844, 1f)
    @Test fun darkDynamic() = exercise(UiDesignMode.MATERIAL_3, true, true, 390, 844, 1f)
    @Test fun expressiveDynamic() = exercise(UiDesignMode.MATERIAL_3_EXPRESSIVE, false, true, 390, 844, 1f)
    @Test fun expressiveDark() = exercise(UiDesignMode.MATERIAL_3_EXPRESSIVE, true, false, 390, 844, 1f)
    @Test fun small() = exercise(UiDesignMode.MATERIAL_3, false, true, 320, 568, 1.5f)
    @Test fun smallExpressive() = exercise(UiDesignMode.MATERIAL_3_EXPRESSIVE, true, false, 320, 568, 1.5f)
    @Test fun landscape() = exercise(UiDesignMode.MATERIAL_3, true, false, 780, 360, 1.5f)
    @Test fun landscapeExpressive() = exercise(UiDesignMode.MATERIAL_3_EXPRESSIVE, false, true, 780, 360, 1f)

    @Test fun unchangedTimetableStartsUnselectedAndRepeatedTapKeepsSelection() {
        val original = preview()
        val unchanged = original.copy(lessonReview = original.lessonReview.filter {
            it.status == SktjfLessonReviewStatus.UNCHANGED
        })
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3) {
                SktjfMergeScreen(unchanged, choices, dates, false, 0, 0, {}, {})
            }
        }
        val first = compose.onNodeWithTag("sktjf-merge-1-1")
        first.assertIsNotSelected()
        compose.onAllNodes(isSelected()).assertCountEquals(0)
        first.performClick().assertIsSelected()
        first.performScrollTo().performClick().assertIsSelected()
    }

    @Test fun bulkSelectionOnlyChangesSupportedDatesInLocalFiles() {
        val conflicts = listOf(SktjfDayType.B, null).mapIndexed { index, type ->
            val day = date.plusDays(index.toLong())
            val value = SktjfCalendarDay(day, type, null, null, null, emptyList())
            SktjfCalendarConflict(day, null, null, value.content(), SktjfCalendarConflictReason.BOTH_CHANGED,
                projectSktjfCalendarDay(value))
        }
        val preview = preview().copy(calendarConflicts = conflicts, localFile = true)
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3) {
                SktjfMergeScreen(preview, choices, dates, false, 0, 0, {}, {})
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.sktjf_merge_bulk)).performClick()
        compose.onNodeWithText(context.getString(R.string.sktjf_apply_all)).performClick()
        compose.runOnIdle {
            assertEquals(SktjfConflictChoice.APPLY_INCOMING, dates[date])
            assertEquals(SktjfConflictChoice.KEEP_LOCAL, dates[date.plusDays(1)])
        }
    }

    @Test fun additionDeletionAndConditions() {
        val addition = math.copy(cycle = SktjfCycle.A, conditions = SktjfConditions(setOf("DD"), setOf("INTERNATIONAL")),
            weekRange = SktjfV2Range(LessonWeekRange(start = 9), "9週～"))
        val items = listOf(
            SktjfLessonReview("new", 1, 2, addition.cycle, null, addition, SktjfLessonReviewStatus.AUTOMATIC),
            SktjfLessonReview("old", 2, 2, math.cycle, math.copy(dayOfWeek = 2), null, SktjfLessonReviewStatus.CONFLICT))
        val preview = SktjfApplyPreview(document, snapshot, emptyList(), emptyList(), lessonReview = items)
        choices.putAll(initialSktjfLessonChoices(preview, false))
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3) {
                SktjfMergeScreen(preview, choices, dates, false, 0, 0, {}, {})
            }
        }
        compose.onNodeWithTag("sktjf-merge-1-2").performClick()
        compose.onNodeWithTag("merge-current").assertTextContains("授業なし")
        compose.onNodeWithTag("merge-incoming").assertTextContains("9回目以降：応用数学")
            .assertTextContains("対象: DD生", substring = true).assertTextContains("対象外: 留学生", substring = true)
        compose.onNodeWithText("A週").assertExists()
        compose.onNodeWithTag("sktjf-merge-2-2").performClick()
        compose.onNodeWithTag("merge-incoming").assertTextContains("授業を削除")
        compose.onNodeWithTag("merge-current").performClick()
        compose.onNodeWithTag("sktjf-merge-2-2").assertTextContains("応用数学")
        compose.runOnIdle { assertEquals(SktjfConflictChoice.KEEP_LOCAL, choices["old"]) }
    }
}
