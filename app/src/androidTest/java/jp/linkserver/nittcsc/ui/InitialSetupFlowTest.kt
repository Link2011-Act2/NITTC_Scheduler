package jp.linkserver.nittcsc.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.Manifest
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.content.FileProvider
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.AppDatabase
import jp.linkserver.nittcsc.data.LessonStartNotificationChipMode
import jp.linkserver.nittcsc.data.TaskEntity
import jp.linkserver.nittcsc.data.CancelledLessonEntity
import jp.linkserver.nittcsc.data.ChangedLessonEntity
import jp.linkserver.nittcsc.data.ExamDayScheduleEntity
import jp.linkserver.nittcsc.data.ExamLessonEntity
import jp.linkserver.nittcsc.data.LessonNoteEntity
import jp.linkserver.nittcsc.data.SyncRegisteredDeviceEntity
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.data.LessonEntity
import jp.linkserver.nittcsc.data.LessonMode
import jp.linkserver.nittcsc.data.PlanEntity
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.data.LessonNotificationExclusionEntity
import jp.linkserver.nittcsc.data.SettingsEntity
import jp.linkserver.nittcsc.data.SchedulerRepository
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.SktjfSourceStateEntity
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.data.UiDesignPreferences
import jp.linkserver.nittcsc.logic.currentSchoolTerm
import jp.linkserver.nittcsc.sktjf.*
import jp.linkserver.nittcsc.ui.theme.AppTheme
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/** 標準のM3Eと、明示的に選んだ通常M3の両方で同じ手順を確認する。 */
@RunWith(Parameterized::class)
class InitialSetupFlowTest(private val designMode: UiDesignMode) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun modes() = listOf(UiDesignMode.MATERIAL_3_EXPRESSIVE, UiDesignMode.MATERIAL_3)
    }

    @get:Rule val compose = createComposeRule()

    private class Fixture(val context: Context, val db: AppDatabase, val repository: SchedulerRepository,
        val prefs: android.content.SharedPreferences, val restart: () -> Unit)

    private class SetupPermissions(private val grant: Boolean) : ActivityResultRegistry(), ActivityResultRegistryOwner {
        override val activityResultRegistry get() = this
        private val granted = mutableSetOf<String>()
        val requests = mutableListOf<Set<String>>()

        fun wrap(context: Context) = object : ContextWrapper(context) {
            override fun checkSelfPermission(permission: String): Int =
                checkPermission(permission, android.os.Process.myPid(), android.os.Process.myUid())

            override fun checkPermission(permission: String, pid: Int, uid: Int): Int = when (permission) {
                Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR ->
                    if (permission in granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
                else -> super.checkPermission(permission, pid, uid)
            }
        }

        override fun <I, O> onLaunch(
            requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?
        ) {
            val names = when (input) {
                is String -> setOf(input)
                is Array<*> -> input.filterIsInstance<String>().toSet()
                else -> error("Unexpected permission request: ${contract.javaClass.simpleName}")
            }
            requests += names
            if (grant) granted += names
            Handler(Looper.getMainLooper()).post {
                if (input is String) dispatchResult(requestCode, grant)
                else dispatchResult(requestCode, names.associateWith { grant })
            }
        }
    }

    private fun withFixture(
        prepare: suspend (SchedulerRepository, AppDatabase) -> Unit = { _, _ -> },
        permissions: SetupPermissions? = null,
        restoration: StateRestorationTester? = null,
        testMigration: Boolean = false,
        discover: suspend (Int, String) -> SktjfDiscoveryResult = { _, _ -> error("Unexpected distribution discovery") },
        fetch: suspend (String, String) -> SktjfFetchResult = { _, _ -> error("Unexpected distribution fetch") },
        test: (Fixture) -> Unit
    ) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val fileRoot = File(context.cacheDir, "setup-files-${UUID.randomUUID()}")
        val attachmentContext = object : ContextWrapper(context) {
            override fun getApplicationContext() = this
            override fun getFilesDir() = fileRoot
        }
        val repository = SchedulerRepository(db, UiDesignPreferences(context), attachmentContext)
        runBlocking { repository.initialize(); prepare(repository, db) }
        val prefsName = "setup-test-${UUID.randomUUID()}"
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val store = ViewModelStore()
        lateinit var model: SchedulerViewModel
        compose.runOnIdle { model = SchedulerViewModel(repository); store.put("model", model) }
        val generation = mutableIntStateOf(0)
        val content: @Composable () -> Unit = { key(generation.intValue) {
            AppTheme(uiDesignMode = designMode, darkTheme = false, dynamicColor = false) {
                val state by model.uiState.collectAsState()
                val migration = remember { SchoolMigration(prefs) }
                val setup = startupSchoolSetup(state, migration.pending)
                if (setup == StartupSchoolSetup.NEW || (testMigration && setup == StartupSchoolSetup.MIGRATION)) {
                    val screen: @Composable () -> Unit = {
                        InitialSetupScreen(model, state, onFinished = {}, noticePreferences = prefs,
                            migration = migration.takeIf { setup == StartupSchoolSetup.MIGRATION },
                            discoverSktjf = discover, fetchSktjf = fetch)
                    }
                    if (permissions == null) screen() else {
                        val activityContext = LocalContext.current
                        val wrapped = remember(activityContext) { permissions.wrap(activityContext) }
                        CompositionLocalProvider(LocalContext provides wrapped,
                            LocalActivityResultRegistryOwner provides permissions) { screen() }
                    }
                } else if (state.initialized) Text("setup-finished")
            }
        } }
        if (restoration == null) compose.setContent(content) else restoration.setContent(content)
        try { test(Fixture(context, db, repository, prefs) { compose.runOnIdle { generation.intValue++ } }) }
        finally { compose.runOnIdle { store.clear() }; db.close(); fileRoot.deleteRecursively(); context.deleteSharedPreferences(prefsName) }
    }

    private fun waitForText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun advance(context: Context, title: Int) {
        compose.onNodeWithText(context.getString(R.string.setup_next)).performClick()
        waitForText(context.getString(title))
        compose.waitForIdle()
    }

    private fun openConvenience(context: Context, nittc: Boolean = false) {
        val choice = context.getString(if (nittc) R.string.setup_school_nittc else R.string.setup_school_other)
        waitForText(choice)
        compose.onNodeWithText(choice).performClick()
        if (nittc) {
            waitForText(context.getString(R.string.setup_affiliation_title))
            compose.onNodeWithContentDescription(context.getString(R.string.nittc_class_group)).performClick()
            compose.onNodeWithContentDescription("3").performClick()
        } else {
            waitForText(context.getString(R.string.setup_patterns_title))
            advance(context, R.string.setup_regular_title)
            advance(context, R.string.setup_exam_title)
        }
        advance(context, R.string.setup_convenient_features)
    }

    private fun convenienceSwitch(index: Int) = compose.onAllNodes(isToggleable())[index]

    @Test fun restoresAttachmentZipFromSchoolChoice() = withFixture { fixture ->
        val context = fixture.context
        val root = File(context.cacheDir, "setup-zip-${UUID.randomUUID()}").apply { mkdirs() }
        val sourceContext = object : ContextWrapper(context) {
            override fun getApplicationContext() = this
            override fun getFilesDir() = File(root, "source")
        }
        val sourceDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val source = SchedulerRepository(sourceDb, UiDesignPreferences(context), sourceContext)
        val bytes = "提出要領".toByteArray()
        val session = UUID.randomUUID().toString()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val date = LocalDate.now()
        try {
            val zip = runBlocking {
                sourceDb.schedulerDao().upsertSettings(SettingsEntity(termStart = date, termEnd = date.plusMonths(1),
                    initialSetupCompleted = true))
                val ref = requireNotNull(source.attachmentStore).ingest(bytes.inputStream(), session,
                    "提出要領.txt", "text/plain", bytes.size.toLong())
                source.upsertTask(TaskEntity(title = "取り込み課題", subject = "数学", dueDate = date,
                    createdDate = date, submissionUrl = "https://example.org/submit", attachments = listOf(ref)))
                source.backup().export(File(root, "out"))
            }
            assertEquals("zip", zip.extension)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", zip)
            val monitor = object : Instrumentation.ActivityMonitor() {
                override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
                    if (intent.action == Intent.ACTION_OPEN_DOCUMENT) {
                        assertTrue("application/zip" in intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES).orEmpty())
                        Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri))
                    } else null
            }
            instrumentation.addMonitor(monitor)
            try {
                waitForText(context.getString(R.string.setup_restore))
                compose.onNodeWithText(context.getString(R.string.setup_restore)).performScrollTo().performClick()
                waitForText("setup-finished")
                val task = runBlocking { fixture.db.schedulerDao().getTasksOnce().single() }
                assertEquals("https://example.org/submit", task.submissionUrl)
                assertArrayEquals(bytes, requireNotNull(fixture.repository.attachmentStore).file(task.attachments.single()).readBytes())
            } finally { instrumentation.removeMonitor(monitor) }
        } finally {
            runBlocking { requireNotNull(source.attachmentStore).discard(session) }
            sourceDb.close()
            root.deleteRecursively()
        }
    }

    @Test fun newInstallStartsWithSchoolChoice() = withFixture { fixture ->
        assertFalse(runBlocking { fixture.db.schedulerDao().getSettings() }!!.initialSetupCompleted)
        waitForText(fixture.context.getString(R.string.setup_school_title))
        compose.onNodeWithText(fixture.context.getString(R.string.setup_restore)).assertExists()
        // 学校はカードを押して直接選ぶため、確定用の「次へ」は表示しない。
        assertTrue(compose.onAllNodesWithText(fixture.context.getString(R.string.setup_next)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun schoolCardsAdvanceOnceAndCanBeChosenAgainAfterBack() = withFixture { fixture ->
        fun text(id: Int) = fixture.context.getString(id)
        waitForText(text(R.string.setup_school_nittc))
        // 画面が切り替わる前に連続で押しても、所属の画面へ一度だけ進む。
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(text(R.string.setup_school_nittc)).performClick()
        compose.onNodeWithText(text(R.string.setup_school_nittc)).performClick()
        compose.mainClock.autoAdvance = true
        waitForText(text(R.string.setup_affiliation_title))
        compose.onNodeWithText(fixture.context.getString(R.string.setup_progress, 2, 4)).assertExists()
        assertTrue(compose.onAllNodesWithText(text(R.string.setup_auto_fill_title)).fetchSemanticsNodes().isEmpty())
        // 戻って別の学校を選び直せる。学校を選んだだけでは完了にならない。
        compose.onNodeWithText(text(R.string.setup_back)).performClick()
        waitForText(text(R.string.setup_school_title))
        compose.onNodeWithText(text(R.string.setup_school_other)).performClick()
        waitForText(text(R.string.setup_patterns_title))
        compose.onNodeWithText(fixture.context.getString(R.string.setup_progress, 2, 6)).assertExists()
        assertFalse(runBlocking { fixture.db.schedulerDao().getSettings() }!!.initialSetupCompleted)
    }

    /** 表示中（切り取られていない）のテキストの上端。 */
    private fun visibleTops(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true)
        .fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.height > 0f }.map { it.top }

    /** 操作から1フレームずつ進め、遷移元・遷移先の基準テキストが縦に動かないことを確かめる。 */
    private fun assertHorizontalOnly(fromAnchor: String, toAnchor: String, expectedTop: Float, action: () -> Unit) {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        action()
        repeat(40) { frame ->
            (visibleTops(fromAnchor) + visibleTops(toAnchor)).forEach {
                assertEquals("frame $frame", expectedTop, it, 1f)
            }
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.autoAdvance = true
        waitForText(toAnchor)
    }

    // 下部の操作ボタンの高さが変わる遷移でも、ページは横にだけ動く（縦にずれない）。
    @Test fun stepTransitionsDoNotMovePagesVertically() = withFixture { fixture ->
        fun text(id: Int) = fixture.context.getString(id)
        val school = text(R.string.setup_school_title)
        val affiliation = text(R.string.setup_affiliation_title)
        waitForText(school)
        compose.waitForIdle()
        val titleTop = visibleTops(school).single()
        assertHorizontalOnly(school, affiliation, titleTop) { compose.onNodeWithText(text(R.string.setup_school_nittc)).performClick() }
        assertHorizontalOnly(affiliation, school, titleTop) { compose.onNodeWithText(text(R.string.setup_back)).performClick() }
        assertHorizontalOnly(school, affiliation, titleTop) { compose.onNodeWithText(text(R.string.setup_school_nittc)).performClick() }
        compose.onNode(hasContentDescription(text(R.string.nittc_class_group))).performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription("3")).performClick()
        val convenience = text(R.string.setup_convenient_features)
        assertHorizontalOnly(affiliation, convenience, titleTop) {
            compose.onNodeWithText(text(R.string.setup_next)).performClick()
        }
        assertHorizontalOnly(convenience, text(R.string.setup_auto_fill_title), titleTop) {
            compose.onNodeWithText(text(R.string.setup_next)).performClick()
        }
    }

    // スクロールしたページから進んでも、退出中のページはスクロール位置を保ったまま去る。
    @Test fun scrolledPageKeepsPositionWhileLeaving() = withFixture { fixture ->
        fun text(id: Int) = fixture.context.getString(id)
        waitForText(text(R.string.setup_school_other))
        compose.onNodeWithText(text(R.string.setup_school_other)).performClick()
        waitForText(text(R.string.setup_patterns_title))
        compose.onNodeWithText(text(R.string.setup_next)).performClick()
        waitForText(text(R.string.setup_regular_title))
        val bottomText = text(R.string.setup_arrival_description)
        compose.onNodeWithText(bottomText).performScrollTo()
        compose.waitForIdle()
        val scrolledTop = visibleTops(bottomText).single()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(text(R.string.setup_next)).performClick()
        repeat(6) { frame ->
            // 退出中もスクロール位置のまま見えている（先頭へ戻ると画面外へ消える）。
            val tops = visibleTops(bottomText)
            assertTrue("frame $frame", tops.isNotEmpty())
            tops.forEach { assertEquals("frame $frame", scrolledTop, it, 1f) }
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.autoAdvance = true
        waitForText(text(R.string.setup_exam_title))
        // 戻ったページは先頭から表示する。
        compose.onNodeWithText(text(R.string.setup_back)).performClick()
        waitForText(text(R.string.setup_regular_title))
        compose.waitForIdle()
        assertEquals(1, visibleTops(text(R.string.setup_regular_title)).size)
    }

    @Test fun declinedAutoFillCompletesSchoolSetupWithoutTimetable() = withFixture { fixture ->
        val context = fixture.context
        waitForText(context.getString(R.string.setup_school_nittc))
        compose.onNodeWithText(context.getString(R.string.setup_school_nittc)).performClick()
        waitForText(context.getString(R.string.setup_affiliation_title))
        compose.onNode(hasContentDescription(context.getString(R.string.nittc_class_group))).performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription("3")).performClick()
        compose.onNodeWithText(context.getString(R.string.nittc_dd)).performClick()
        advance(context, R.string.setup_convenient_features)
        compose.onNodeWithText(context.getString(R.string.setup_progress, 3, 4)).assertExists()
        repeat(3) { convenienceSwitch(it).assertIsOff() }
        advance(context, R.string.setup_auto_fill_title)
        compose.onNodeWithText(context.getString(R.string.setup_progress, 4, 4)).assertExists()
        compose.onNodeWithText(context.getString(R.string.setup_back)).performClick()
        waitForText(context.getString(R.string.setup_convenient_features))
        advance(context, R.string.setup_auto_fill_title)
        // 「手動で入力する」を押すだけで開始し、配信時間割は適用しない。
        compose.onNodeWithText(context.getString(R.string.setup_manual_input)).performClick()
        waitForText("setup-finished")
        val dao = fixture.db.schedulerDao()
        val settings = runBlocking { dao.getSettings() }!!
        assertTrue(settings.initialSetupCompleted)
        assertTrue(settings.enableSemesterTimetables && settings.enableAbTimetable && settings.enableExamTimetable)
        assertTrue(settings.showCurrentTimeMarker && settings.showWeekdayOnDates)
        assertFalse(settings.lessonStartNotificationEnabled || settings.syncLessonsToCalendar || settings.addTasksToCalendar)
        assertEquals(SchedulerUsageMode.NITTC.name, runBlocking { dao.getUsageMode() }?.mode)
        val term = currentSchoolTerm(settings)
        val profile = runBlocking { dao.getNittcProfilesOnce() }.single()
        assertEquals(term.academicYear, profile.academicYear)
        assertEquals("1-3", profile.classId)
        assertTrue(profile.isDd)
        assertTrue(fixture.prefs.getBoolean(sktjfInitialImportDeclinedKey(term.academicYear, term.sktjfCode, "1-3"), false))
        assertTrue(fixture.prefs.getBoolean(SKTJF_SILENT_INITIAL_APPLY_DISABLED, false))
        assertTrue(runBlocking { dao.getLessonsOnce() }.all { it.weeklySubject.isBlank() })
    }

    @Test fun genericSetupKeepsDisabledSpecialTimetablesAfterRestart() = withFixture { fixture ->
        val context = fixture.context
        waitForText(context.getString(R.string.setup_school_other))
        compose.onNodeWithText(context.getString(R.string.setup_school_other)).performClick()
        waitForText(context.getString(R.string.setup_patterns_title))
        compose.onNodeWithText(context.getString(R.string.setup_next)).performClick()
        waitForText(context.getString(R.string.setup_regular_title))
        compose.onNodeWithText(context.getString(R.string.setup_next)).performClick()
        waitForText(context.getString(R.string.setup_exam_title))
        advance(context, R.string.setup_convenient_features)
        compose.onNodeWithText(context.getString(R.string.setup_progress, 5, 6)).assertExists()
        advance(context, R.string.setup_review_title)
        compose.onNodeWithText(context.getString(R.string.setup_progress, 6, 6)).assertExists()
        compose.onNodeWithText(context.getString(R.string.setup_back)).performClick()
        waitForText(context.getString(R.string.setup_convenient_features))
        advance(context, R.string.setup_review_title)
        compose.onNodeWithText(context.getString(R.string.setup_start)).performClick()
        waitForText("setup-finished")
        val dao = fixture.db.schedulerDao()
        fun check() {
            val settings = runBlocking { dao.getSettings() }!!
            assertTrue(settings.initialSetupCompleted)
            assertFalse(settings.enableSemesterTimetables)
            assertFalse(settings.enableAbTimetable)
            assertFalse(settings.enableExamTimetable)
            assertTrue(settings.showCurrentTimeMarker && settings.showWeekdayOnDates)
            assertFalse(settings.lessonStartNotificationEnabled || settings.syncLessonsToCalendar || settings.addTasksToCalendar)
            assertEquals(SchedulerUsageMode.GENERIC.name, runBlocking { dao.getUsageMode() }?.mode)
        }
        check()
        // 再起動時の初期化で特殊時間割が強制的に有効へ戻らない。
        runBlocking { SchedulerRepository(fixture.db, UiDesignPreferences(context)).initialize() }
        check()
    }

    // 所属を保存した後に中断し、再起動した状態から始める。
    @Test fun interruptedSchoolSetupIsNotCompletedAndResumesWithSavedAffiliation() = withFixture(prepare = { repository, db ->
        val term = currentSchoolTerm(db.schedulerDao().getSettings())
        val profile = jp.linkserver.nittcsc.data.NittcProfileEntity(term.academicYear, "UNDERGRADUATE", 2, "2E", false, true)
        assertTrue(repository.saveInitialNittcSetup(profile))
        repository.initialize()
    }) { fixture ->
        val term = currentSchoolTerm(runBlocking { fixture.db.schedulerDao().getSettings() })
        // 所属を保存しただけでは完了扱いにならない。
        assertFalse(runBlocking { fixture.db.schedulerDao().getSettings() }!!.initialSetupCompleted)
        waitForText(fixture.context.getString(R.string.setup_school_title))
        compose.onNodeWithText(fixture.context.getString(R.string.setup_school_nittc)).performClick()
        waitForText(fixture.context.getString(R.string.setup_affiliation_title))
        advance(fixture.context, R.string.setup_convenient_features)
        advance(fixture.context, R.string.setup_auto_fill_title)
        compose.onNodeWithText(fixture.context.getString(R.string.setup_auto_fill_description)).assertExists()
        compose.onNodeWithText(fixture.context.getString(R.string.setup_auto_fill_yes)).assertExists()
        compose.onNodeWithText(fixture.context.getString(R.string.setup_manual_input)).assertExists()
        // 選択を挟まずに開始するため「この設定で始める」は出さない。
        assertTrue(compose.onAllNodesWithText(fixture.context.getString(R.string.setup_start)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun notificationDetailsAndCalendarSelectionsSurviveRestoration() {
        assumeTrue(Build.VERSION.SDK_INT >= 33)
        val permissions = SetupPermissions(grant = true)
        val restoration = StateRestorationTester(compose)
        withFixture(permissions = permissions, restoration = restoration) { fixture ->
            val context = fixture.context
            openConvenience(context)
            assertTrue(permissions.requests.isEmpty())
            val label = context.getString(R.string.label_lesson_start_notification)
            compose.onNodeWithText(label).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(context.getString(R.string.setup_convenient_features))
                    .fetchSemanticsNodes().isEmpty()
            }
            assertTrue(permissions.requests.isEmpty())
            Espresso.pressBack()
            waitForText(context.getString(R.string.setup_convenient_features))
            convenienceSwitch(0).performClick().assertIsOn()
            compose.onNodeWithText(context.getString(R.string.setup_progress, 5, 6)).assertExists()

            compose.onNodeWithText(label).performClick()
            val minutes = context.getString(R.string.label_lesson_start_notification_minutes)
            waitForText(minutes)
            if (designMode == UiDesignMode.MATERIAL_3_EXPRESSIVE) {
                compose.onNodeWithText(minutes).performScrollTo().performClick()
            }
            compose.onNode(hasSetTextAction() and hasText("10")).performTextReplacement("17")
            Espresso.closeSoftKeyboard()
            if (designMode == UiDesignMode.MATERIAL_3_EXPRESSIVE) {
                compose.onNodeWithText(context.getString(R.string.btn_save)).performClick()
            }
            restoration.emulateSavedInstanceStateRestore()
            waitForText(minutes)
            if (designMode == UiDesignMode.MATERIAL_3) {
                compose.onNode(hasSetTextAction() and hasText("17")).assertExists()
            } else {
                compose.onNodeWithText(minutes).performScrollTo().performClick()
                compose.onNode(hasSetTextAction()).assertTextContains("17")
                compose.onNodeWithText(context.getString(R.string.btn_cancel)).performClick()
            }
            if (Build.VERSION.SDK_INT >= 36) {
                changeLiveUpdateDisplay(context)
            } else {
                compose.onNodeWithText(context.getString(R.string.desc_lesson_start_live_updates_unavailable))
                    .performScrollTo().assertExists()
            }
            Espresso.pressBack()
            waitForText(context.getString(R.string.setup_convenient_features))
            convenienceSwitch(0).assertIsOn()

            convenienceSwitch(1).performScrollTo().performClick()
            waitForText(context.getString(R.string.dialog_lesson_calendar_sync_title))
            assertEquals(1, permissions.requests.size)
            compose.onNodeWithText(context.getString(R.string.btn_enable_sync)).performClick()
            convenienceSwitch(1).assertIsOn()
            convenienceSwitch(2).performScrollTo().performClick().assertIsOn()
            assertEquals(listOf(setOf(Manifest.permission.POST_NOTIFICATIONS),
                setOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)), permissions.requests)
            restoration.emulateSavedInstanceStateRestore()
            waitForText(context.getString(R.string.setup_convenient_features))
            repeat(3) { convenienceSwitch(it).assertIsOn() }

            val before = runBlocking { fixture.db.schedulerDao().getSettings() }!!
            assertFalse(before.initialSetupCompleted || before.lessonStartNotificationEnabled ||
                before.syncLessonsToCalendar || before.addTasksToCalendar)
            advance(context, R.string.setup_review_title)
            compose.onNodeWithText(context.getString(R.string.setup_start)).performClick()
            waitForText("setup-finished")
            val saved = runBlocking { fixture.db.schedulerDao().getSettings() }!!
            assertTrue(saved.lessonStartNotificationEnabled && saved.syncLessonsToCalendar && saved.addTasksToCalendar)
            assertEquals(17, saved.lessonStartNotificationMinutesBefore)
            if (Build.VERSION.SDK_INT >= 36) {
                assertTrue(saved.lessonStartNotificationLiveUpdatesEnabled)
                assertTrue(saved.lessonStartNotificationProgressCountsDown)
                assertEquals(LessonStartNotificationChipMode.CHRONOMETER, saved.lessonStartNotificationChipMode)
            }
            assertEquals(before.termStart, saved.lessonCalendarSyncStart)
            assertEquals(before.termEnd, saved.lessonCalendarSyncEnd)
        }
    }

    private fun changeLiveUpdateDisplay(context: Context) {
        fun select(label: Int) = compose.onNodeWithText(context.getString(label)).performScrollTo().performClick()
        val switches = compose.onAllNodes(isToggleable())
        assertEquals(2, switches.fetchSemanticsNodes().size)
        val liveToggle = switches[1]
        liveToggle.performScrollTo().performClick().assertIsOff()
        liveToggle.performClick().assertIsOn()
        if (designMode == UiDesignMode.MATERIAL_3_EXPRESSIVE) {
            select(R.string.label_lesson_start_progress_direction)
        } else {
            select(R.string.label_lesson_start_live_update_display_details)
        }
        select(R.string.label_lesson_start_progress_decreasing)
        if (designMode == UiDesignMode.MATERIAL_3_EXPRESSIVE) select(R.string.label_lesson_start_chip_mode)
        select(R.string.label_lesson_start_chip_mode_chronometer)
    }

    @Test fun deniedPermissionsKeepFeaturesOffAndDoNotBlockCompletion() {
        assumeTrue(Build.VERSION.SDK_INT >= 33)
        val permissions = SetupPermissions(grant = false)
        withFixture(permissions = permissions) { fixture ->
            val context = fixture.context
            openConvenience(context)
            convenienceSwitch(0).performClick().assertIsOff()
            waitForText(context.getString(R.string.warning_notifications_disabled))
            convenienceSwitch(2).performScrollTo().performClick().assertIsOff()
            waitForText(context.getString(R.string.msg_task_calendar_auto_disabled))
            convenienceSwitch(1).performScrollTo().performClick()
            compose.onNodeWithText(context.getString(R.string.btn_enable_sync)).performClick()
            convenienceSwitch(1).assertIsOff()
            assertEquals(2, permissions.requests.size)
            advance(context, R.string.setup_review_title)
            compose.onNodeWithText(context.getString(R.string.setup_start)).performClick()
            waitForText("setup-finished")
            val saved = runBlocking { fixture.db.schedulerDao().getSettings() }!!
            assertFalse(saved.lessonStartNotificationEnabled || saved.syncLessonsToCalendar || saved.addTasksToCalendar)
        }
    }

    @Test fun unpublishedScheduleKeepsConvenienceChoiceWhenStartingWithoutTimetable() {
        schoolKeepsCalendarChoice(discover = { _, _ -> SktjfDiscoveryResult.NotPublished }) { context ->
            waitForText(context.getString(R.string.sktjf_not_published))
            compose.onNodeWithText(context.getString(R.string.setup_start_without_timetable)).performClick()
        }
    }

    @Test fun offlineScheduleKeepsConvenienceChoiceWhenStartingWithoutTimetable() {
        schoolKeepsCalendarChoice(discover = { _, _ -> SktjfDiscoveryResult.NetworkFailure }) { context ->
            waitForText(context.getString(R.string.sktjf_network_error))
            compose.onNodeWithText(context.getString(R.string.setup_start_without_timetable)).performClick()
        }
    }

    @Test fun alreadyAppliedScheduleKeepsConvenienceChoice() {
        schoolKeepsCalendarChoice(prepare = { _, db ->
            val term = currentSchoolTerm(db.schedulerDao().getSettings())
            db.schedulerDao().upsertSktjfSourceStates(listOf(SktjfSourceStateEntity(
                term.academicYear, term.sktjfCode, "1-3", "${term.academicYear}.${term.sktjfCode}.0", "{}"
            )))
        }) { }
    }

    @Test fun retriedAutoFillAppliesTimetableAndKeepsConvenienceChoice() {
        var attempt = 0
        schoolKeepsCalendarChoice(
            discover = { year, term ->
                if (++attempt == 1) SktjfDiscoveryResult.NetworkFailure
                else SktjfDiscoveryResult.Found("$year.$term.0")
            },
            fetch = ::sampleDistribution,
            afterStarting = { context ->
                waitForText(context.getString(R.string.sktjf_network_error))
                compose.onNodeWithText(context.getString(R.string.setup_retry)).performClick()
            },
            afterFinishing = { fixture ->
                assertEquals(2, attempt)
                assertTrue(runBlocking { fixture.db.schedulerDao().getLessonsOnce() }.any { it.weeklySubject == "配信授業" })
            }
        )
    }

    private fun schoolKeepsCalendarChoice(
        prepare: suspend (SchedulerRepository, AppDatabase) -> Unit = { _, _ -> },
        discover: suspend (Int, String) -> SktjfDiscoveryResult = { _, _ -> error("Unexpected discovery") },
        fetch: suspend (String, String) -> SktjfFetchResult = { _, _ -> error("Unexpected fetch") },
        afterFinishing: (Fixture) -> Unit = {},
        afterStarting: (Context) -> Unit
    ) = withFixture(prepare, permissions = SetupPermissions(grant = true), discover = discover, fetch = fetch) { fixture ->
        val context = fixture.context
        openConvenience(context, nittc = true)
        convenienceSwitch(2).performScrollTo().performClick().assertIsOn()
        advance(context, R.string.setup_auto_fill_title)
        compose.onNodeWithText(context.getString(R.string.setup_auto_fill_yes)).performClick()
        afterStarting(context)
        waitForText("setup-finished")
        val saved = runBlocking { fixture.db.schedulerDao().getSettings() }!!
        assertTrue(saved.initialSetupCompleted && saved.addTasksToCalendar)
        assertFalse(saved.syncLessonsToCalendar)
        afterFinishing(fixture)
    }

    private fun sampleDistribution(revision: String, classId: String): SktjfFetchResult.Success {
        val year = revision.substringBefore('.').toInt()
        val term = revision.split('.')[1]
        val date = LocalDate.of(year, if (term == "S") 4 else 10, 8)
        val source = SktjfReference("src", 1, null)
        val document = SktjfDocument(year, term, date, date, classId, revision,
            listOf(SktjfSource("src", "test.pdf", "a".repeat(64), null)),
            listOf(SktjfPeriod(1, LocalTime.of(8, 40), LocalTime.of(10, 10))),
            listOf(SktjfSlot(1, 1, SktjfSlotState.PRESENT, false, listOf(source))),
            listOf(SktjfLesson("lesson-1", 1, 1, SktjfCycle.WEEKLY, "配信授業", listOf("先生"), emptyList(),
                SktjfConditions(emptySet(), emptySet()), SktjfLessonKind.NORMAL, null, listOf(source))),
            listOf(SktjfCalendarDay(date, SktjfDayType.A, null, null, null, listOf(source))))
        return SktjfFetchResult.Success(SktjfManifest(year, term, revision, Instant.EPOCH, emptyList()), document)
    }

    private val legacyBytes = "旧版の添付".toByteArray()
    private val legacyUrl = "https://example.edu/work?a=%2B#submit"

    private suspend fun prepareMigration(repository: SchedulerRepository, db: AppDatabase) {
        val dao = db.schedulerDao()
        val settings = dao.getSettings()!!.copy(initialSetupCompleted = true, enableSemesterTimetables = false,
            showCurrentTimeMarker = false, showWeekdayOnDates = false, lessonStartNotificationEnabled = true,
            lessonStartNotificationMinutesBefore = 23, syncLessonsToCalendar = true, addTasksToCalendar = true,
            breakBetweenPeriodsMin = 17)
        dao.upsertSettings(settings)
        dao.upsertUsageMode(UsageModeEntity(migratedFromLegacy = true))
        val year = currentSchoolTerm(settings).academicYear
        dao.upsertNittcProfiles(listOf(NittcProfileEntity(year, "UNDERGRADUATE", 1, "1-3", true, false, "[ \"extra\" ]")))
        suspend fun seedLesson(academicYear: Int, term: TimetableTerm, subject: String): LessonEntity {
            val slot = dao.getLesson(academicYear, term, 1, 0)
            dao.upsertLesson(LessonEntity(id = slot?.id ?: 0, academicYear = academicYear, timetableTerm = term,
                dayOfWeek = 1, slotIndex = 0, mode = LessonMode.WEEKLY, weeklySubject = subject,
                weeklyTeacher = "", aSubject = "", aTeacher = "", bSubject = "", bTeacher = ""))
            return requireNotNull(dao.getLesson(academicYear, term, 1, 0))
        }
        val lesson = seedLesson(year, TimetableTerm.FIRST, "旧時間割")
        seedLesson(year - 1, TimetableTerm.FIRST, "昨年度")
        seedLesson(year, TimetableTerm.SECOND, "後期")
        val existingDate = LocalDate.now()
        dao.upsertCancelledLesson(CancelledLessonEntity(existingDate, 1))
        dao.upsertChangedLesson(ChangedLessonEntity(existingDate, 2, "授業変更", "担当"))
        dao.upsertLessonNote(LessonNoteEntity(existingDate, 0, "授業メモ"))
        dao.upsertExamDaySchedule(ExamDayScheduleEntity(existingDate, examName = "定期試験"))
        dao.upsertExamLessons(listOf(ExamLessonEntity(existingDate, 0, 9, 10, 10, 0, subject = "試験科目")))
        dao.upsertSyncRegisteredDevice(SyncRegisteredDeviceEntity("migration-fixture", userNickname = "テスト端末"))
        dao.upsertLessonNotificationExclusion(LessonNotificationExclusionEntity(subject = "旧時間割"))
        val session = UUID.randomUUID().toString()
        val store = requireNotNull(repository.attachmentStore)
        try {
            val ref = store.ingest(legacyBytes.inputStream(), session, "提出.txt", "text/plain", legacyBytes.size.toLong())
            val date = LocalDate.now()
            repository.upsertTask(TaskEntity(title = "課題", subject = "旧時間割", lessonId = lesson.id,
                createdDate = date, dueDate = date, submissionUrl = legacyUrl, attachments = listOf(ref)))
            repository.upsertPlan(PlanEntity(title = "予定", subject = "旧時間割", lessonId = lesson.id,
                createdDate = date, dueDate = date, submissionUrl = legacyUrl, attachments = listOf(ref)))
        } finally { store.discard(session) }
    }

    private fun migrationData(fixture: Fixture) = runBlocking {
        val dao = fixture.db.schedulerDao()
        val task = dao.getTasksOnce().single()
        assertEquals(dao.getLessonsOnce().single { it.weeklySubject == "旧時間割" }.id, task.lessonId)
        assertEquals(legacyUrl, task.submissionUrl)
        val ref = task.attachments.single()
        assertArrayEquals(legacyBytes, requireNotNull(fixture.repository.attachmentStore).file(ref).readBytes())
        listOf(dao.getSettings(), dao.getLessonsOnce(), dao.getDayTypesOnce(), dao.getTasksOnce(), dao.getPlansOnce(),
            dao.getLessonNotificationExclusionsOnce(), dao.getNittcProfilesOnce(), dao.getCancelledLessonsOnce(),
            dao.getChangedLessonsOnce(), dao.getLessonNotesOnce(), dao.getExamDaySchedulesOnce(), dao.getExamLessonsOnce(),
            dao.getSyncProfile(), dao.getSyncRegisteredDevices())
    }

    @Test fun migrationSchoolChoiceAndGenericCompletionPreserveExistingData() {
        val restoration = StateRestorationTester(compose)
        withFixture(prepare = ::prepareMigration, testMigration = true, restoration = restoration) { fixture ->
            val c = fixture.context
            val before = migrationData(fixture)
            waitForText(c.getString(R.string.migration_title))
            compose.onNodeWithText(c.getString(R.string.setup_restore)).assertDoesNotExist()
            compose.onNodeWithText(c.getString(R.string.setup_school_nittc)).performClick()
            waitForText(c.getString(R.string.setup_affiliation_title))
            compose.onNodeWithText(c.getString(R.string.setup_progress, 2, 3)).assertExists()
            restoration.emulateSavedInstanceStateRestore()
            advance(c, R.string.migration_ready)
            compose.onNodeWithText(c.getString(R.string.setup_progress, 3, 3)).assertExists()
            compose.onNodeWithText(c.getString(R.string.setup_back)).performClick()
            waitForText(c.getString(R.string.setup_affiliation_title))
            Espresso.pressBack()
            waitForText(c.getString(R.string.setup_school_title))
            compose.onNodeWithText(c.getString(R.string.setup_school_other)).performClick()
            waitForText(c.getString(R.string.migration_other_ready))
            compose.onNodeWithText(c.getString(R.string.setup_progress, 2, 2)).assertExists()
            compose.onNodeWithText(c.getString(R.string.setup_convenient_features)).assertDoesNotExist()
            compose.onNodeWithText(c.getString(R.string.migration_start)).performClick()
            waitForText("setup-finished")
            fixture.restart()
            waitForText("setup-finished")
            assertEquals(UsageModeEntity(mode = "GENERIC", migratedFromLegacy = true), runBlocking { fixture.db.schedulerDao().getUsageMode() })
            assertEquals(before, migrationData(fixture))
        }
    }

    @Test fun interruptedMigrationResumesAfterAffiliationAndCanRetryOrKeepTimetable() {
        var calls = 0
        withFixture(prepare = ::prepareMigration, testMigration = true, discover = { _, term ->
            assertEquals("S", term)
            if (++calls == 1) SktjfDiscoveryResult.NetworkFailure else SktjfDiscoveryResult.NotPublished
        }) { fixture ->
            val c = fixture.context
            val before = migrationData(fixture)
            waitForText(c.getString(R.string.migration_title))
            compose.onNodeWithText(c.getString(R.string.setup_school_nittc)).performClick()
            waitForText(c.getString(R.string.setup_affiliation_title))
            advance(c, R.string.migration_ready)
            compose.onNodeWithText(c.getString(R.string.migration_import)).performClick()
            waitForText(c.getString(R.string.sktjf_network_error))
            assertTrue(SchoolMigration(fixture.prefs).pending)
            assertEquals("NITTC", runBlocking { fixture.db.schedulerDao().getUsageMode() }?.mode)
            compose.onNodeWithText(c.getString(R.string.setup_retry)).performClick()
            waitForText(c.getString(R.string.sktjf_not_published))
            fixture.restart()
            waitForText(c.getString(R.string.migration_ready))
            compose.onNodeWithText(c.getString(R.string.migration_keep)).performClick()
            waitForText("setup-finished")
            fixture.restart()
            waitForText("setup-finished")
            val year = currentSchoolTerm(runBlocking { fixture.db.schedulerDao().getSettings() }).academicYear
            assertTrue(fixture.prefs.getBoolean(sktjfInitialImportDeclinedKey(year, "S", "1-3"), false))
            assertFalse(SchoolMigration(fixture.prefs).pending)
            assertEquals(2, calls)
            assertEquals(before, migrationData(fixture))
        }
    }

    @Test fun migrationReviewsExistingTimetableAndCancelKeepsAllRows() {
        val restoration = StateRestorationTester(compose)
        withFixture(prepare = ::prepareMigration, testMigration = true, restoration = restoration, discover = { year, term ->
            SktjfDiscoveryResult.Found("$year.$term.0")
        }, fetch = ::sampleDistribution
        ) { fixture ->
            val c = fixture.context
            val before = migrationData(fixture)
            val originalLessonId = runBlocking { requireNotNull(fixture.db.schedulerDao().getTasksOnce().single().lessonId) }
            waitForText(c.getString(R.string.setup_school_nittc))
            compose.onNodeWithText(c.getString(R.string.setup_school_nittc)).performClick()
            waitForText(c.getString(R.string.setup_affiliation_title))
            advance(c, R.string.migration_ready)
            compose.onNodeWithText(c.getString(R.string.migration_import)).performClick()
            waitForText(c.getString(R.string.sktjf_merge_title))
            restoration.emulateSavedInstanceStateRestore()
            waitForText(c.getString(R.string.sktjf_merge_title))
            assertEquals(before, migrationData(fixture))
            compose.onNodeWithText(c.getString(R.string.nittc_cancel)).performClick()
            waitForText(c.getString(R.string.migration_import_cancelled))
            assertEquals(before, migrationData(fixture))
            compose.onNodeWithText(c.getString(R.string.setup_retry)).performClick()
            waitForText(c.getString(R.string.sktjf_merge_title))
            compose.onNodeWithText(c.getString(R.string.sktjf_merge_selected_apply)).performClick()
            waitForText("setup-finished")
            val dao = fixture.db.schedulerDao()
            runBlocking {
                assertEquals(before.first(), dao.getSettings())
                assertEquals("旧時間割", dao.getLessonsOnce().single { it.id == originalLessonId }.weeklySubject)
                assertEquals(originalLessonId, dao.getPlansOnce().single().lessonId)
                assertEquals("1-3", dao.getSktjfSourceStates().single().classId)
            }
            migrationData(fixture)
        }
    }

    @Test fun conflictingAffiliationSaveKeepsTheNewerProfileAndSetupOpen() =
        withFixture(prepare = ::prepareMigration, testMigration = true) { fixture ->
            val c = fixture.context
            val dao = fixture.db.schedulerDao()
            waitForText(c.getString(R.string.setup_school_nittc))
            compose.onNodeWithText(c.getString(R.string.setup_school_nittc)).performClick()
            waitForText(c.getString(R.string.setup_affiliation_title))
            advance(c, R.string.migration_ready)
            val newer = runBlocking {
                dao.getNittcProfilesOnce().single().copy(classId = "1-4").also { dao.upsertNittcProfiles(listOf(it)) }
            }
            compose.onNodeWithText(c.getString(R.string.migration_keep)).performClick()
            waitForText(c.getString(R.string.migration_changed))
            assertEquals(newer, runBlocking { dao.getNittcProfilesOnce().single() })
            assertNull(runBlocking { dao.getUsageMode()?.mode })
            compose.onNodeWithText("setup-finished").assertDoesNotExist()
            compose.onNodeWithText(c.getString(R.string.setup_back)).performClick()
            waitForText(c.getString(R.string.setup_affiliation_title))
            Espresso.pressBack()
            waitForText(c.getString(R.string.setup_school_nittc))
            compose.onNodeWithText(c.getString(R.string.setup_school_nittc)).performClick()
            waitForText(c.getString(R.string.setup_affiliation_title))
            advance(c, R.string.migration_ready)
            compose.onNodeWithText(c.getString(R.string.migration_keep)).performClick()
            waitForText("setup-finished")
            assertEquals(newer, runBlocking { dao.getNittcProfilesOnce().single() })
        }

    @Test fun oldBackupWithoutModeOpensMigrationAndAppliedRevisionIsNotFetchedAgain() {
        var downloads = 0
        withFixture(prepare = { repository, db ->
            val backup = JSONObject(repository.exportAllData()).apply { remove("nittcProfile"); put("version", 30) }
            repository.importAllData(backup.toString(), requireSettings = true)
            val dao = db.schedulerDao()
            assertTrue(dao.getSettings()!!.initialSetupCompleted)
            assertNull(dao.getUsageMode()?.mode)
            val term = currentSchoolTerm(dao.getSettings())
            dao.upsertNittcProfiles(listOf(NittcProfileEntity(term.academicYear, "UNDERGRADUATE", 1, "1-3", false, false)))
            dao.upsertSktjfSourceStates(listOf(SktjfSourceStateEntity(term.academicYear, term.sktjfCode,
                "1-3", "${term.academicYear}.${term.sktjfCode}.0", "{}", requiresRelinking = false)))
        }, testMigration = true, discover = { year, term -> SktjfDiscoveryResult.Found("$year.$term.0") },
            fetch = { revision, id -> downloads++; sampleDistribution(revision, id) }) { fixture ->
            val c = fixture.context
            waitForText(c.getString(R.string.migration_title))
            compose.onNodeWithText(c.getString(R.string.setup_school_nittc)).performClick()
            waitForText(c.getString(R.string.setup_affiliation_title))
            advance(c, R.string.migration_ready)
            compose.onNodeWithText(c.getString(R.string.migration_import)).performClick()
            waitForText("setup-finished")
            assertEquals(0, downloads)
        }
    }

    @Test fun existingAndRestoredDisplayPreferencesArePreserved() = withFixture(prepare = { repository, db ->
        val dao = db.schedulerDao()
        dao.upsertSettings(dao.getSettings()!!.copy(initialSetupCompleted = true,
            showCurrentTimeMarker = false, showWeekdayOnDates = false))
        repository.initialize()
    }) { fixture ->
        runBlocking {
            val dao = fixture.db.schedulerDao()
            assertFalse(dao.getSettings()!!.showCurrentTimeMarker || dao.getSettings()!!.showWeekdayOnDates)
            val backup = JSONObject(fixture.repository.exportAllData())
            val settings = backup.getJSONObject("settings")
            settings.put("showCurrentTimeMarker", true)
            settings.put("showWeekdayOnDates", false)
            fixture.repository.importAllData(backup.toString(), requireSettings = true)
            assertTrue(dao.getSettings()!!.showCurrentTimeMarker)
            assertFalse(dao.getSettings()!!.showWeekdayOnDates)
            settings.remove("showCurrentTimeMarker")
            settings.remove("showWeekdayOnDates")
            fixture.repository.importAllData(backup.toString(), requireSettings = true)
            assertFalse(dao.getSettings()!!.showCurrentTimeMarker || dao.getSettings()!!.showWeekdayOnDates)
        }
    }
}
