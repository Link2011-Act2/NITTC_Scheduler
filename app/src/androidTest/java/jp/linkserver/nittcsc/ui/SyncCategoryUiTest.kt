package jp.linkserver.nittcsc.ui

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.*
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.sync.*
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

class SyncCategoryUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int) = compose.onNodeWithText(context.getString(id))
    private fun noExtraUi() {
        for (word in listOf("移行", "UUID", "ブートストラップ", "共通基準", "初期化")) {
            compose.onAllNodes(hasText(word, substring = true), useUnmergedTree = true).assertCountEquals(0)
        }
    }

    @Test fun recordConflictFollowsTheDisplayedLanguage() {
        val language = mutableStateOf(Locale.US)
        val row = SyncRecordSummary("数学", false, null, 0, 1 to 2, emptyList(), false, null)
        val conflict = SyncConflict("tasks/1", "課題", 1, 1, "A", "B", localRecord = row)
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply { setLocale(language.value) }
            CompositionLocalProvider(LocalConfiguration provides configuration) { SyncRecordDetails(conflict) }
        }
        for (locale in listOf(Locale.US, Locale.JAPAN)) {
            compose.runOnIdle { language.value = locale }
            val day = DayOfWeek.MONDAY.getDisplayName(TextStyle.SHORT, locale)
            compose.onNodeWithText(context.getString(R.string.sync_record_slot, day, 2), substring = true).assertExists()
            noExtraUi()
        }
    }

    @Test fun equalSnapshotsNeedNoSelectionAndRetryUsesStandardScreen() = scenario(true)
    @Test fun differentSnapshotsUseOnlyTheUsualCategoryDialog() = scenario(false)

    private fun scenario(equal: Boolean) {
        fun db() = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        db().useDatabase { left -> db().useDatabase { right -> db().useDatabase { third ->
            val a = SchedulerRepository(left, UiDesignPreferences(context))
            val second = SchedulerRepository(right, UiDesignPreferences(context))
            val c = SchedulerRepository(third, UiDesignPreferences(context))
            var b = second
            val engine = SyncPayloadCoordinator()
            val date = LocalDate.of(2026, 5, 1)
            runBlocking {
                for (repo in listOf(a,b,c)) {
                    if (equal || repo !== second) {
                        repo.upsertTask(TaskEntity(title = "課題A", subject = "", dueDate = date, createdDate = date))
                    }
                    repo.importAllData(JSONObject(repo.exportAllData()).put("version",32).toString())
                }
            }
            val applied = AtomicInteger()
            val failure = java.util.concurrent.atomic.AtomicReference<Throwable>()
            suspend fun checked(action: suspend () -> SyncResult): SyncResult = try { action() } catch (e: Throwable) {
                failure.set(e)
                throw e
            }
            val target = DiscoveredSyncDevice("B","B","B","",0,true)
            val state = SchedulerUiState(registeredDevices = listOf(SyncRegisteredDeviceEntity("B", deviceName = "B")))
            compose.setContent {
                SyncScreen(state, {}, { _,_,_,_,_ -> }, {}, {}, onPrepareTrustedSync = { checked {
                    val local = a.exportSyncPayload()
                    val remote = b.exportSyncPayload()
                    val conflicts = engine.detectConflicts(local,remote,null,true)
                    SyncResult(true, "", conflicts, PreparedSyncSession(target,"","",remote.toString(),conflicts))
                } }, onApplyPreparedSync = { session, choices -> checked {
                    val x = a.exportSyncPayload()
                    val y = JSONObject(session.remotePayload)
                    val merged = engine.buildMergedPayload(x,y,"B",choices)
                    a.applySyncPayload(merged,x.ownerDigests())
                    if (equal && applied.get() == 0) {
                        applied.incrementAndGet()
                        SyncResult(false, context.getString(R.string.sync_files_failed))
                    } else {
                        b.applySyncPayload(merged,y.ownerDigests())
                        val proof = a.exportSyncPayload().syncProof()
                        assertTrue(proof.matchesOwnerDigests(b.exportSyncPayload().syncProof()))
                        a.confirmSync(merged,proof)
                        b.confirmSync(merged,proof)
                        applied.incrementAndGet()
                        SyncResult(true, context.recordSyncResult(x,merged))
                    }
                } }, onDeleteRegisteredDevice = { error("unexpected delete") })
            }
            val last = if (equal) 3 else 2
            repeat(last + 1) { step ->
                if (step == last) compose.runOnIdle { b = c }
                text(R.string.sync_btn_manual_sync).performScrollTo().performClick()
                if (!equal && step == 0) {
                    compose.waitUntil(10000) {
                        compose.onAllNodesWithText(context.getString(R.string.sync_dialog_conflict_title)).fetchSemanticsNodes().isNotEmpty()
                    }
                    noExtraUi()
                    for ((name, count) in listOf("この端末" to 1, "相手端末" to 0)) {
                        val number = context.getString(R.string.sync_category_count, count)
                        compose.onNode(isToggleable() and hasText(name) and hasText(number)).assertExists()
                        val label = compose.onNode(hasText(name) and hasAnyAncestor(isToggleable()), useUnmergedTree = true)
                        val amount = compose.onNodeWithText(number, useUnmergedTree = true)
                        assertTrue(amount.fetchSemanticsNode().boundsInRoot.top >= label.fetchSemanticsNode().boundsInRoot.bottom)
                    }
                    text(R.string.sync_btn_apply_with_choices).assertIsNotEnabled()
                    text(R.string.sync_btn_conflict_use_local_all).performClick()
                    text(R.string.sync_btn_apply_with_choices).performClick()
                }
                compose.waitUntil(15000) {
                    failure.get()?.let { throw it }
                    compose.onAllNodesWithText("閉じる").fetchSemanticsNodes().isNotEmpty()
                }
                failure.get()?.let { throw it }
                assertEquals(step + 1, applied.get())
                compose.onNodeWithText(if (equal && step == 0) "同期失敗" else "同期完了").assertExists()
                noExtraUi()
                text(R.string.sync_dialog_conflict_title).assertDoesNotExist()
                compose.onNodeWithText("閉じる").performClick()
            }
            runBlocking {
                assertEquals("課題A", right.schedulerDao().getTasksOnce().single().title)
                assertEquals(a.exportSyncPayload().getJSONArray("tasks").recordHash(), b.exportSyncPayload().getJSONArray("tasks").recordHash())
            }
        } } }
    }
}
