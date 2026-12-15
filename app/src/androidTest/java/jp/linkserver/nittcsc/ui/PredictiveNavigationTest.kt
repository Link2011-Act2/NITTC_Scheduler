package jp.linkserver.nittcsc.ui

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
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
                SchedulerScreenTransition(schedulerScreens(taskEditor = visible), blocked, onBack = { visible = false }) { screen ->
                    if (screen == TASK_EDITOR) AddTaskScreen(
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

    @Test fun ordinaryEditorMotionMatchesTheOriginalSlideInBothDirections() {
        var editing by mutableStateOf(false)
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE) {
                Row {
                    Box(Modifier.size(140.dp).testTag("host")) {
                        SchedulerScreenTransition(schedulerScreens(taskEditor = editing), false, {}) { screen ->
                            Text(screen, Modifier.fillMaxSize().testTag("host-${screen == TASK_EDITOR}"))
                        }
                    }
                    Box(Modifier.size(140.dp).testTag("reference")) {
                        AnimatedContent(targetState = editing, transitionSpec = {
                            if (targetState) {
                                slideInHorizontally { it } + fadeIn() togetherWith
                                    slideOutHorizontally { -it / 3 } + fadeOut()
                            } else {
                                slideInHorizontally { -it / 3 } + fadeIn() togetherWith
                                    slideOutHorizontally { it } + fadeOut()
                            }
                        }) { editor ->
                            Text("reference", Modifier.fillMaxSize().testTag("reference-$editor"))
                        }
                    }
                }
            }
        }
        fun left(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.left
        compose.mainClock.autoAdvance = false
        for (open in listOf(true, false)) {
            compose.runOnIdle { editing = open }
            compose.mainClock.advanceTimeByFrame()
            repeat(3) {
                compose.mainClock.advanceTimeBy(32)
                val reference = left("reference-true") - left("reference")
                assertEquals(reference, left("host-true") - left("host"), 1f)
            }
            compose.mainClock.advanceTimeBy(2_000)
        }
    }

    @Test fun interruptedEditorKeepsItsDraftUntilTheSessionEnds() {
        var editing by mutableStateOf(false)
        var update by mutableStateOf(false)
        var closes = 0
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE) {
                dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                SchedulerScreenTransition(
                    schedulerScreens(update = update, taskEditor = editing),
                    backBlocked = false,
                    onBack = {
                        if (update) update = false
                        else {
                            editing = false
                            closes++
                        }
                    }
                ) { screen ->
                    Box(Modifier.fillMaxSize()) {
                        when (screen) {
                            TASK_EDITOR -> {
                                var draft by rememberSaveable { mutableStateOf("empty") }
                                Button(onClick = { draft = "draft" }) { Text(draft) }
                            }
                            else -> Text(screen)
                        }
                    }
                }
            }
        }
        compose.runOnIdle { editing = true }
        compose.onNodeWithText("empty").performClick()
        startGesture()
        compose.runOnIdle { update = true }
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.onNodeWithText("update").assertIsDisplayed()
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.onNodeWithText("draft").assertIsDisplayed()
        startGesture()
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.onNodeWithText("draft").assertIsDisplayed()
        startGesture()
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.onNodeWithText("main").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, closes)
            editing = true
        }
        compose.onNodeWithText("empty").assertIsDisplayed()
    }
}
