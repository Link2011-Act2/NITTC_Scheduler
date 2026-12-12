package jp.linkserver.nittcsc.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.TaskEntity
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.ui.components.AppFabMenu
import jp.linkserver.nittcsc.ui.components.AppFabMenuAction
import jp.linkserver.nittcsc.ui.theme.AppTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

class TaskCardAppearanceTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = LocalDate.of(2026, 12, 11)
    private val task = TaskEntity(id = 1, subject = "数学", title = "レポート", dueDate = date,
        createdDate = date, submissionUrl = "https://example.org/report")

    private fun snapshot(node: SemanticsNodeInteraction, name: String): Bitmap {
        val bitmap = if (android.os.Build.VERSION.SDK_INT >= 28) node.captureToImage().asAndroidBitmap()
            else requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        val dir = File(context.getExternalFilesDir(null), "sherum-ui").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    @Test fun directExpressiveFabMatchesTheClosedMenuAndExposesOnlyAButton() {
        var legacy by mutableStateOf(true)
        var created = 0
        val label = context.getString(R.string.cd_add_task)
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) {
                Surface(Modifier.size(240.dp, 160.dp).testTag("comparison")) {
                    Box {
                        Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
                            if (legacy) AppFabMenu(
                                actions = listOf(AppFabMenuAction(label, Icons.Filled.Add) {}),
                                expanded = false, onExpandedChange = {}, expandContentDescription = label,
                                collapseContentDescription = label)
                            else TaskCreateFab(true, label) { created++ }
                        }
                    }
                }
            }
        }
        val button = compose.onNodeWithContentDescription(label)
        val reference = button.getUnclippedBoundsInRoot()
        val before = snapshot(compose.onNodeWithTag("comparison"), "fab-0661410-closed")
        compose.runOnIdle { legacy = false }
        assertEquals(reference, button.getUnclippedBoundsInRoot())
        val after = snapshot(compose.onNodeWithTag("comparison"), "fab-direct")
        if (android.os.Build.VERSION.SDK_INT >= 28) assertTrue("Closed FAB pixels differ", before.sameAs(after))
        button.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        button.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState))
        button.performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, created) }
    }

    @Test fun submissionStaysAtTheLowerCornerOfShortAndTallCards() {
        var tall by mutableStateOf(false)
        var complete by mutableStateOf(false)
        var hasUrl by mutableStateOf(true)
        var scale by mutableFloatStateOf(1f)
        var design by mutableStateOf(UiDesignMode.MATERIAL_3)
        compose.setContent {
            AppTheme(design, darkTheme = design == UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                    Surface(Modifier.width(300.dp)) {
                        Box(Modifier.testTag("card")) {
                            TaskCard(task.copy(title = if (tall) "来週のレポートと資料をまとめて提出する" else task.title,
                                description = if (tall) "説明と提出物の一覧を確認してください。".repeat(3) else null,
                                completedDate = if (complete) date else null,
                                submissionUrl = task.submissionUrl.takeIf { hasUrl }), true, {}, {}, {},
                                isCompleted = complete, showMarkIncomplete = complete)
                        }
                    }
                }
            }
        }
        val card = compose.onNodeWithTag("card")
        val name = context.getString(R.string.submission_action)
        for (mode in UiDesignMode.entries) for (font in listOf(1f, 1.5f)) {
            var previousHeight = 0.dp
            for (isTall in listOf(false, true)) {
                compose.runOnIdle { design = mode; scale = font; tall = isTall; complete = isTall; hasUrl = true }
                val bounds = card.getUnclippedBoundsInRoot()
                val text = compose.onNodeWithText(name, useUnmergedTree = true).getUnclippedBoundsInRoot()
                val side = text.left - bounds.left
                val bottom = bounds.bottom - text.bottom
                assertTrue(side > 0.dp && bottom > 0.dp)
                val tap = compose.onNodeWithText(name).getUnclippedBoundsInRoot()
                val check = compose.onNodeWithContentDescription(context.getString(
                    if (isTall) R.string.btn_mark_incomplete else R.string.btn_mark_complete)).getUnclippedBoundsInRoot()
                assertTrue(tap.bottom - tap.top >= 47.5.dp && tap.right - tap.left >= 47.5.dp)
                assertTrue(check.bottom <= tap.top && check.bottom - check.top >= 47.5.dp)
                assertTrue(bounds.bottom - bounds.top > previousHeight)
                previousHeight = bounds.bottom - bounds.top
                android.util.Log.i("TaskCardInsets", "$mode font=$font tall=$isTall left=$side bottom=$bottom height=$previousHeight")
                val image = snapshot(card, "card-$mode-$font-$isTall")
                if (android.os.Build.VERSION.SDK_INT >= 28) {
                    // Compare actual ink to the outer wall, excluding the rounded border and checkbox.
                    val pxPerDp = image.width / (bounds.right - bounds.left).value
                    fun px(dp: Int) = (dp * pxPerDp).toInt()
                    val background = image.getPixel(px(28), image.height - px(6))
                    var leftInk = image.width
                    var lastInk = -1
                    for (x in px(5)..px(51)) for (y in image.height - px(50) until image.height - px(5)) {
                        val pixel = image.getPixel(x, y)
                        if (listOf(0, 8, 16).any { shift ->
                            kotlin.math.abs(((pixel shr shift) and 255) - ((background shr shift) and 255)) > 60
                        }) {
                            leftInk = minOf(leftInk, x)
                            lastInk = maxOf(lastInk, y)
                        }
                    }
                    val bottomInk = image.height - 1 - lastInk
                    assertTrue(lastInk >= 0 && kotlin.math.abs(leftInk - bottomInk) <= 2 * pxPerDp)
                }
            }
            compose.runOnIdle { hasUrl = false }
            compose.onNodeWithText(name).assertDoesNotExist()
        }
        compose.runOnIdle { hasUrl = true }
        card.performTouchInput { swipeLeft() }
        val deleteNode = compose.onNodeWithContentDescription(context.getString(R.string.btn_delete)).fetchSemanticsNode()
        val copyNode = compose.onNodeWithContentDescription(context.getString(R.string.task_duplicate)).fetchSemanticsNode()
        for ((delete, copy) in listOf(deleteNode.boundsInRoot to copyNode.boundsInRoot,
                deleteNode.touchBoundsInRoot to copyNode.touchBoundsInRoot)) {
            assertEquals(delete.left.roundToInt(), copy.left.roundToInt())
            assertEquals(delete.right.roundToInt(), copy.right.roundToInt())
            assertEquals(delete.height.roundToInt(), copy.height.roundToInt())
            assertTrue(delete.bottom <= copy.top)
        }
        snapshot(card, "card-swipe")
    }

    @Test fun discardDialogUsesTheEditorsSecondaryButton() {
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, darkTheme = true, dynamicColor = false) {
                AddTaskScreen(task = task, onSave = {}, onBack = {})
            }
        }
        compose.onNodeWithText(context.getString(R.string.submission_url)).performScrollTo().performTextReplacement("")
        compose.onNodeWithContentDescription(context.getString(R.string.cd_back)).performClick()
        compose.onNodeWithText(context.getString(R.string.btn_discard_changes)).assertIsEnabled()
        snapshot(compose.onNode(isDialog()), "discard-dialog")
    }
}
