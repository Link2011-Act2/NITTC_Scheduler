package jp.linkserver.nittcsc.ui

import android.os.SystemClock
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.ui.theme.AppTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class StartupContentTest {
    @get:Rule val compose = createComposeRule()
    private val loading = SemanticsMatcher.expectValue(
        SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate
    )

    @Test
    fun expressiveIndicatorAnimatesWhileFirstScreenIsBeingComposed() {
        var ready by mutableStateOf(false)
        val started = AtomicInteger()
        // 自動進行中は Compose テストが無限アニメーションを開始時にキャンセルする。
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) {
                StartupContent(ready) {
                    SlowScreen(started, depth = 20)
                    Text("Ready")
                }
            }
        }
        val indicator = compose.onNode(loading)
        indicator.assertIsDisplayed()
        compose.mainClock.advanceTimeBy(48)
        compose.runOnIdle { ready = true }
        compose.mainClock.advanceTimeUntil(1_000) { started.get() > 0 }
        val before = indicator.captureToImage().asAndroidBitmap()
        compose.mainClock.advanceTimeBy(96)
        val after = indicator.captureToImage().asAndroidBitmap()
        assertTrue(started.get() in 1..19)
        assertFalse(before.sameAs(after))
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Ready").assertIsDisplayed()
        indicator.assertDoesNotExist()
    }

    @Test
    fun interruptedPreparationCanRestartWithUpdatedContent() {
        var ready by mutableStateOf(false)
        var title by mutableStateOf("Old")
        val started = AtomicInteger()
        compose.setContent {
            StartupContent(ready) {
                Text(title)
                SlowScreen(started, depth = 5)
            }
        }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { ready = true }
        compose.mainClock.advanceTimeUntil(1_000) { started.get() > 0 }
        compose.runOnIdle { ready = false }
        compose.mainClock.advanceTimeBy(64)
        compose.onNode(loading).assertIsDisplayed()
        compose.runOnIdle {
            title = "New"
            ready = true
        }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("New").assertIsDisplayed()
        compose.onNodeWithText("Old").assertDoesNotExist()
    }

    @Test
    fun alreadyReadyShowsScreenOnFirstFrame() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3, dynamicColor = false) {
                StartupContent(ready = true) { Text("Ready") }
            }
        }
        compose.onNodeWithText("Ready").assertIsDisplayed()
        compose.onNode(loading).assertDoesNotExist()
    }
}

@Composable
private fun SlowScreen(started: AtomicInteger, depth: Int) {
    // 同じ階層で中断した兄弟は一度に再開されるため、画面の階層ごとに負荷をかける。
    remember {
        SystemClock.sleep(5)
        started.incrementAndGet()
    }
    if (depth > 1) SlowScreen(started, depth - 1)
}
