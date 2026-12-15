package jp.linkserver.nittcsc.ui

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.MainActivity
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.AppDatabase
import jp.linkserver.nittcsc.data.SchedulerRepository
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UiDesignPreferences
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.update.ApkUpdateProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GoldyNavigationRecoveryTest {
    @get:Rule val compose=createEmptyComposeRule()
    @Test fun notificationOpensCenterAndRecreationPreservesBackNavigation() {
        assertTrue("Disposable emulator only",android.os.Build.MODEL.contains("sdk",true)||android.os.Build.FINGERPRINT.contains("generic"))
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val title=context.getString(R.string.goldy_update_title)
        val back=context.getString(R.string.goldy_update_back)
        val db = AppDatabase.getInstance(context)
        val dao = db.schedulerDao()
        val (originalMode, originalSettings) = runBlocking(Dispatchers.IO) {
            // 通知から更新画面を開く利用者は初期設定を完了している。
            SchedulerRepository(db, UiDesignPreferences(context)).initialize()
            val settings = checkNotNull(dao.getSettings())
            val mode = dao.getUsageMode()
            dao.upsertSettings(settings.copy(initialSetupCompleted = true))
            dao.upsertUsageMode(UsageModeEntity(mode = SchedulerUsageMode.GENERIC.name))
            mode to settings
        }
        try {
            val intent = Intent(context, MainActivity::class.java).setAction(ApkUpdateProfile.ACTION_VIEW_TRANSFER)
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                fun awaitCenter() = compose.waitUntil(20_000) {
                    compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
                }
                awaitCenter()
                scenario.recreate()
                awaitCenter()
                compose.onNodeWithContentDescription(back).performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty() }
                scenario.recreate()
                compose.waitForIdle()
                compose.onNodeWithText(title).assertDoesNotExist()
            }
        } finally {
            runBlocking(Dispatchers.IO) {
                dao.upsertSettings(originalSettings)
                if (originalMode == null) dao.deleteUsageMode() else dao.upsertUsageMode(originalMode)
            }
        }
    }
}
