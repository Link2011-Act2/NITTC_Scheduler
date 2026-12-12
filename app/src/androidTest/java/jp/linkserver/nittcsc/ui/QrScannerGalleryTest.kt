package jp.linkserver.nittcsc.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.runtime.*
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.logic.LargeQrFrames
import jp.linkserver.nittcsc.qr.QrShareMedia
import jp.linkserver.nittcsc.qr.qrWorkDirectory
import jp.linkserver.nittcsc.ui.theme.AppTheme
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class QrScannerGalleryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun largeGifGoesStraightToReviewAndDismissalReleasesTheReceiveFile() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val repository = SchedulerRepository(db, UiDesignPreferences(context))
        val models = ViewModelStore()
        val store = AttachmentStore(context)
        val lease = UUID.randomUUID().toString()
        val ref = runBlocking {
            store.ingest(ByteArray(1600) { it.toByte() }.inputStream(), lease, "report.bin", "application/octet-stream", 1600)
        }
        val date = LocalDate.of(2026, 12, 11)
        val item = QrSharedItem("数学", null, "レポート", null, date, 8, 40, false, null, date, 0, false, attachments = listOf(ref))
        val payload = QrSharePayload(2026, setOf(QrShareSection.TASKS), 10, 1, tasks = listOf(item), formatVersion = 6)
        val shared = runBlocking { QrShareMedia.createImage(context, payload, "1年") }
        val count = LargeQrFrames.count(LargeQrPackage.layout(payload.copy(classLabel = "1年")).size)
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
                if (intent.action in setOf(Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT, Intent.ACTION_OPEN_DOCUMENT,
                        "android.provider.action.PICK_IMAGES", "androidx.activity.result.contract.action.PICK_IMAGES"))
                    Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(shared.uri)) else null
        }
        fun partials() = qrWorkDirectory(context).listFiles().orEmpty().filter { it.extension == "part" }.toSet()
        val original = partials()
        val feedback = mutableListOf<HapticFeedbackType>()
        val visible = mutableStateOf(true)
        instrumentation.addMonitor(monitor)
        try {
            lateinit var model: SchedulerViewModel
            compose.runOnIdle { model = SchedulerViewModel(repository); models.put("scanner", model) }
            compose.setContent {
                AppTheme(UiDesignMode.MATERIAL_3, dynamicColor = false) {
                    CompositionLocalProvider(LocalHapticFeedback provides remember {
                        object : HapticFeedback {
                            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { feedback += hapticFeedbackType }
                        }
                    }) {
                        if (visible.value) QrShareScanner(SchedulerUiState(), model, {}, {})
                    }
                }
            }
            compose.onNodeWithContentDescription(context.getString(R.string.qr_read_image)).performClick()
            compose.waitUntil(20000) {
                compose.onAllNodesWithText(context.getString(R.string.qr_import_title)).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(List(count) { HapticFeedbackType.LongPress }, feedback)
            assertTrue(runBlocking { db.schedulerDao().getTasksOnce() }.isEmpty())
            androidx.test.espresso.Espresso.pressBack()
            compose.waitUntil(5000) { partials() == original }
            assertTrue(runBlocking { db.schedulerDao().getTasksOnce() }.isEmpty())
        } finally {
            instrumentation.removeMonitor(monitor)
            compose.runOnIdle { visible.value = false }
            compose.runOnIdle { models.clear() }
            runBlocking { store.discard(lease) }
            context.contentResolver.delete(shared.uri, null, null)
            db.close()
        }
    }
}
