package jp.linkserver.nittcsc.ui

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 34)
class PredictiveNavigationTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var dispatcher: OnBackPressedDispatcher

    private fun startGesture() {
        compose.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 100f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(180f, 112f, .6f, BackEventCompat.EDGE_LEFT))
        }
    }

    @Test fun settingsCancelThenCommitOnlyPopsTheInnerHostOnce() {
        var page by mutableStateOf(SettingsDestination.OVERVIEW)
        var pops = 0
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE) {
                dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                androidx.activity.compose.BackHandler { error("Unexpected outer back") }
                SettingsNavigationHost(page, { pops++; page = it }) { screen, _ ->
                    Text(screen.name, Modifier.fillMaxSize())
                }
            }
        }
        compose.runOnIdle { page = SettingsDestination.LESSON_NOTIFICATIONS }
        startGesture()
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.onNodeWithText("LESSON_NOTIFICATIONS").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, pops) }
        startGesture()
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.onNodeWithText("OVERVIEW").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, pops) }
    }

    @Test fun draftChangesRequireConfirmationEvenAfterBackCommit() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var visible by mutableStateOf(false)
        var blocked by mutableStateOf(false)
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE) {
                dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                TaskEditorTransition(visible, blocked, onBack = { visible = false }) { editor ->
                    if (editor) AddTaskScreen(
                        onBackBlockedChange = { blocked = it },
                        onSave = {},
                        onBack = { visible = false }
                    ) else Text("list", Modifier.fillMaxSize())
                }
            }
        }
        compose.runOnIdle { visible = true }
        compose.onNodeWithText(context.getString(R.string.submission_url))
            .performScrollTo().performTextReplacement("https://example.edu/draft")
        Espresso.closeSoftKeyboard()
        startGesture()
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.onNodeWithText(context.getString(R.string.dialog_unsaved_task_changes_title)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(true, visible) }
    }
}
