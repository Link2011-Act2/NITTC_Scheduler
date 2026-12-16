package jp.linkserver.nittcsc.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.ui.theme.AppTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class TaskActionsTest {
    @get:Rule val compose = createComposeRule()
    private val date = LocalDate.now()
    private val task = TaskEntity(id = 11, subject = "数学", title = "レポート", dueDate = date, createdDate = date,
        submissionUrl = "https://example.org/submit?test=%2B#report")

    private val ref = TaskAttachment("資料.txt", "text/plain", 12, "a".repeat(64))

    @Test fun removingLastAttachmentKeepsEditorUntilSavedAndUpdatesCard() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = AttachmentStore(context)
        val session = java.util.UUID.randomUUID().toString()
        val file = kotlinx.coroutines.runBlocking {
            store.ingest(byteArrayOf(1).inputStream(), session, ref.name, ref.mime, 1)
        }
        val original = task.copy(isCompleted = true, completedDate = date, attachments = listOf(file))
        var item by mutableStateOf(original)
        var editing by mutableStateOf(false)
        var blocked by mutableStateOf(false)
        try {
            compose.setContent {
                AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE) {
                    SchedulerScreenTransition(schedulerScreens(taskEditor = editing), blocked, { editing = false }) { screen ->
                        if (screen == TASK_EDITOR) AddTaskScreen(task = item, attachmentsOnly = true, isPlan = true,
                            attachmentSessionId = session, onBackBlockedChange = { blocked = it },
                            onBack = { editing = false }, onSave = { item = it; editing = false })
                        else TaskCard(task = item, showWeekdayOnDates = false, isCompleted = true,
                            onEdit = {}, onDelete = {}, onDuplicate = {}, onFiles = { editing = true })
                    }
                }
            }
            val action = compose.onNodeWithContentDescription(context.getString(R.string.attachment_action))
            action.performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.attach_remove, ref.name)).performClick()
            compose.onNodeWithText(context.getString(R.string.attach_add)).assertIsEnabled()
            compose.runOnIdle { assertTrue(blocked) }
            androidx.test.espresso.Espresso.pressBack()
            compose.onNodeWithText(context.getString(R.string.btn_save_and_back)).performClick()
            action.assertDoesNotExist()
            compose.runOnIdle { assertEquals(original.copy(attachments = emptyList()), item) }
        } finally {
            kotlinx.coroutines.runBlocking { store.discard(session) }
        }
    }

    @Test fun fileAndSubmissionActionsAreIndependentAndOrdered() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var mode by mutableStateOf(UiDesignMode.MATERIAL_3)
        var item by mutableStateOf(task)
        var opened: TaskEntity? = null
        compose.setContent {
            AppTheme(mode, dynamicColor = false) {
                TaskScreen(tasks = listOf(item), completedTasks = emptyList(),
                    onOpenTaskEditor = { fail("Unexpected edit") }, onOpenAttachments = { t, _ -> opened = t },
                    onDeleteTask = {}, onDuplicateTask = {}, onMarkComplete = {}, onMarkIncomplete = {},
                    showCreateAction = false)
            }
        }
        val files = compose.onAllNodesWithContentDescription(context.getString(R.string.attachment_action))
        val urls = compose.onAllNodesWithContentDescription(context.getString(R.string.submission_action))
        for (design in UiDesignMode.entries) for (count in 0..2) for (url in listOf(false, true)) {
            compose.runOnIdle {
                mode = design
                item = task.copy(submissionUrl = task.submissionUrl.takeIf { url }, attachments = List(count) { ref })
            }
            val cards = if (design == UiDesignMode.MATERIAL_3_EXPRESSIVE) 2 else 1
            if (cards == 2) compose.waitUntil(5000) {
                compose.onAllNodesWithContentDescription(context.getString(R.string.m3e_task_complete_description))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            files.assertCountEquals(if (count > 0) cards else 0)
            urls.assertCountEquals(if (url) cards else 0)
            compose.onNodeWithText(context.getString(R.string.attachment_action)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.submission_action)).assertDoesNotExist()
            if (count == 0) continue
            for (i in 0 until cards) {
                val bounds = files[i].fetchSemanticsNode().boundsInRoot
                val hero = i == 0 && cards == 2
                val mark = if (hero) R.string.m3e_task_complete_description else R.string.btn_mark_complete
                val button = compose.onNodeWithContentDescription(context.getString(mark)).fetchSemanticsNode().boundsInRoot
                if (hero) assertTrue(bounds.right <= button.left) else assertTrue(bounds.top >= button.bottom)
                if (url) {
                    val link = urls[i].fetchSemanticsNode().boundsInRoot
                    if (hero) assertTrue(bounds.right <= link.left && link.right <= button.left)
                    else assertTrue(bounds.bottom <= link.top)
                }
                opened = null
                files[i].performClick()
                compose.runOnIdle { assertEquals(item, opened) }
            }
        }
    }

    @Test fun submissionOpensExternallyWithoutCompletingOrEditingAndCopyIsBelowDelete() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val launches = java.util.concurrent.CopyOnWriteArrayList<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
                if (intent.action == Intent.ACTION_VIEW) {
                    launches += intent
                    Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                } else null
        }
        var mode by mutableStateOf(UiDesignMode.MATERIAL_3)
        var plan by mutableStateOf(false)
        var edited = 0
        var completed = 0
        var copied = 0
        var removed = 0
        instrumentation.addMonitor(monitor)
        try {
            compose.setContent {
                AppTheme(mode, dynamicColor = false) {
                    key(mode, plan) {
                        TaskScreen(tasks = listOf(task), completedTasks = emptyList(), isPlan = plan,
                            onOpenTaskEditor = { edited++ }, onDeleteTask = { removed++ }, onDuplicateTask = { copied++ },
                            onMarkComplete = { completed++ }, onMarkIncomplete = {}, showCreateAction = false)
                    }
                }
            }
            for (design in UiDesignMode.entries) for (isPlan in listOf(false, true)) {
                compose.runOnIdle { mode = design; plan = isPlan }
                val actions = compose.onAllNodesWithContentDescription(context.getString(R.string.submission_action))
                compose.waitUntil(8000) { actions.fetchSemanticsNodes().isNotEmpty() }
                val count = actions.fetchSemanticsNodes().size
                for (index in 0 until count) actions[index].performClick()
                compose.runOnIdle {
                    assertTrue(launches.size >= count)
                    assertEquals(task.submissionUrl, launches.last().dataString)
                    assertTrue(launches.last().hasCategory(Intent.CATEGORY_BROWSABLE))
                    assertEquals(0, completed); assertEquals(0, edited); assertEquals(0, removed)
                }
            }
            compose.runOnIdle { mode = UiDesignMode.MATERIAL_3; plan = false }
            compose.onNodeWithText(task.title).performTouchInput { swipeLeft() }
            val copy = compose.onNodeWithContentDescription(context.getString(R.string.task_duplicate))
            val delete = compose.onNodeWithContentDescription(context.getString(R.string.btn_delete))
            assertTrue(copy.fetchSemanticsNode().boundsInRoot.top >= delete.fetchSemanticsNode().boundsInRoot.bottom)
            copy.performClick()
            compose.runOnIdle { assertEquals(1, copied); assertEquals(0, removed); assertEquals(0, edited) }
            compose.onNodeWithContentDescription(context.getString(R.string.btn_mark_complete)).performClick()
            compose.waitUntil(5000) { completed == 1 }
        } finally { instrumentation.removeMonitor(monitor) }
    }

    @Test fun completedItemsKeepTheirOwnerAndSubmissionActionInUnifiedView() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val done = task.copy(isCompleted = true, completedDate = date, attachments = listOf(ref))
        val plan = done.copy(title = "完了済みの予定").toPlanEntityLike()
        var tab by mutableIntStateOf(0)
        var design by mutableStateOf(UiDesignMode.MATERIAL_3)
        var school by mutableStateOf(SchedulerUsageMode.NITTC)
        var copiedPlan: Boolean? = null
        var fileOwner: Boolean? = null
        compose.setContent {
            AppTheme(design, dynamicColor = false) {
                key(school, design, tab) {
                    UnifiedTaskPlanScreen(uiState = jp.linkserver.nittcsc.viewmodel.SchedulerUiState(
                        usageMode = UsageModeEntity(mode = school.name), tasks = listOf(done), plans = listOf(plan)
                    ), selectedTabIndex = tab, onSelectedTabIndexChange = { tab = it },
                        onOpenAttachments = { _, planOwner -> fileOwner = planOwner },
                        onOpenTask = {}, onCreateTask = {}, onDuplicate = { copy, isPlan ->
                            assertTrue(copy.isCompleted); assertEquals(task.submissionUrl, copy.submissionUrl)
                            copiedPlan = isPlan
                        }, showNaturalLanguageTaskAdd = false, onOpenNaturalLanguageTaskAdd = {},
                        onDeleteTask = {}, onMarkTaskComplete = {}, onMarkTaskIncomplete = {},
                        onOpenPlan = {}, onCreatePlan = {}, onDeletePlan = {}, onMarkPlanComplete = {}, onMarkPlanIncomplete = {},
                        showCreateAction = false)
                }
            }
        }
        for (usage in listOf(SchedulerUsageMode.NITTC, SchedulerUsageMode.GENERIC)) for (theme in UiDesignMode.entries) {
            for (index in 0..1) {
                compose.runOnIdle { school = usage; design = theme; tab = index; copiedPlan = null }
                val header = if (index == 1) R.string.section_completed_plans_count else R.string.section_completed_tasks_count
                compose.onNodeWithText(context.getString(header, 1)).performClick()
                compose.onNodeWithContentDescription(context.getString(R.string.attachment_action)).performClick()
                compose.runOnIdle { assertEquals(index == 1, fileOwner); fileOwner = null }
                compose.onNodeWithContentDescription(context.getString(R.string.submission_action)).assertHasClickAction()
                compose.onNodeWithText(if (index == 1) plan.title else done.title).performTouchInput { swipeLeft() }
                compose.onNodeWithContentDescription(context.getString(R.string.task_duplicate)).performClick()
                compose.runOnIdle { assertEquals(index == 1, copiedPlan) }
            }
        }
    }

    @Test fun naturalLanguageActionIsIndependentAndOnlyAppearsForTasks() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var plan by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        var creates = 0
        var natural = 0
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) {
                TaskScreen(tasks = emptyList(), completedTasks = emptyList(), isPlan = plan,
                    onOpenTaskEditor = { creates++ }, onDeleteTask = {}, onDuplicateTask = {},
                    onMarkComplete = {}, onMarkIncomplete = {}, showNaturalLanguageTaskAdd = enabled,
                    onOpenNaturalLanguageTaskAdd = { natural++ })
            }
        }
        val action = compose.onNodeWithText(context.getString(R.string.btn_add_task_from_natural_language))
        action.performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.cd_add_task)).performClick()
        compose.runOnIdle { assertEquals(1, natural); assertEquals(1, creates); enabled = false }
        action.assertDoesNotExist()
        compose.runOnIdle { plan = true; enabled = true }
        action.assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.cd_add_plan)).performClick()
        compose.runOnIdle { assertEquals(2, creates) }
    }

    @Test fun editorRetainsUnsavedUrlOnRecreation() {
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        var saved: TaskEntity? = null
        restoration.setContent {
            AppTheme(UiDesignMode.MATERIAL_3, dynamicColor = false) {
                AddTaskScreen(task = task, onSave = { saved = it }, onBack = {})
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val url = compose.onNodeWithText(context.getString(R.string.submission_url))
        url.performScrollTo().performTextReplacement("file:///private")
        compose.onNodeWithText(context.getString(R.string.submission_url_invalid)).assertExists()
        compose.onNodeWithText("保存").assertIsNotEnabled()
        url.performTextReplacement("")
        compose.onNodeWithText("保存").assertIsEnabled()
        url.performTextReplacement("https://example.edu/draft#2")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle { assertEquals("https://example.edu/draft#2", saved?.submissionUrl) }
    }
}
