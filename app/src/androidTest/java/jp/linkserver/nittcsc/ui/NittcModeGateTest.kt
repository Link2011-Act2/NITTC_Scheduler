package jp.linkserver.nittcsc.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class NittcModeGateTest {
    @get:Rule val compose = createComposeRule()

    @Test fun unsetModeRequiresChoiceAndPreservesExistingTask() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val repository = SchedulerRepository(db, UiDesignPreferences(context))
        val store = ViewModelStore()
        val today = LocalDate.now()
        val visible = mutableStateOf(true)
        try {
            runBlocking {
                repository.initialize(today)
                // 初期設定済みで利用モードだけが未選択の既存利用者（旧版からの更新）を再現する。
                db.schedulerDao().upsertSettings(db.schedulerDao().getSettings()!!.copy(initialSetupCompleted = true))
                db.schedulerDao().upsertTask(TaskEntity(id = 42, subject = "数学", title = "課題", dueDate = today, createdDate = today))
            }
            lateinit var model: SchedulerViewModel
            compose.runOnIdle { model = SchedulerViewModel(repository); store.put("mode-gate", model) }
            compose.setContent { MaterialTheme { if (visible.value) NittcSchedulerApp(model) } }
            fun waitForText(id: Int) {
                val text = context.getString(id)
                compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
            }
            waitForText(R.string.migration_title)
            val start = context.getString(R.string.migration_start)
            compose.onNodeWithText(start).assertDoesNotExist()
            compose.onNodeWithText("キャンセル").assertDoesNotExist()
            runBlocking { assertNull(db.schedulerDao().getUsageMode()) }
            compose.onNodeWithText(context.getString(R.string.setup_school_other)).performClick()
            waitForText(R.string.migration_other_ready)
            runBlocking { assertNull(db.schedulerDao().getUsageMode()) }
            compose.onNodeWithText(start).performClick()
            compose.waitUntil(15_000) { runBlocking { db.schedulerDao().getUsageMode()?.mode == "GENERIC" } }
            runBlocking {
                assertEquals(UsageModeEntity(mode = "GENERIC", migratedFromLegacy = false), db.schedulerDao().getUsageMode())
                assertEquals("課題", db.schedulerDao().getTaskById(42)?.title)
            }
        } finally {
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            compose.runOnIdle { store.clear() }
            runBlocking { db.withTransaction { } }
            db.close()
        }
    }
}
