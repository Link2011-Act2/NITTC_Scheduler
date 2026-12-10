package jp.linkserver.nittcsc.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.ui.theme.AppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.UUID

class AttachmentEditorViewerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun imageViewerZoomsPansAndSharesOriginalPng() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val image = android.graphics.Bitmap.createBitmap(4096, 1024, android.graphics.Bitmap.Config.ARGB_8888)
        val bytes = java.io.ByteArrayOutputStream().use { out ->
            image.eraseColor(android.graphics.Color.GREEN)
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            image.recycle()
            out.toByteArray()
        }
        val session = UUID.randomUUID().toString()
        val store = AttachmentStore(context)
        val ref = runBlocking { store.ingest(bytes.inputStream(), session, "板書.png", "image/png", bytes.size.toLong()) }
        var shared: Intent? = null
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_CHOOSER) return null
                @Suppress("DEPRECATION")
                shared = intent.getParcelableExtra(Intent.EXTRA_INTENT)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            compose.setContent { AppTheme(UiDesignMode.MATERIAL_3, dynamicColor = false) { AttachmentViewer(ref) {} } }
            lateinit var viewer: com.github.panpf.zoomimage.ZoomImageView
            compose.waitUntil(10000) {
                runCatching {
                    androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers
                        .isAssignableFrom(com.github.panpf.zoomimage.ZoomImageView::class.java)).check { view, missing ->
                        if (missing != null) throw missing
                        viewer = view as com.github.panpf.zoomimage.ZoomImageView
                    }
                }.isSuccess
            }
            fun matrix() = FloatArray(9).also { values -> instrumentation.runOnMainSync { viewer.imageMatrix.getValues(values) } }
            val before = matrix()
            val root = compose.onNode(isDialog())
            root.performTouchInput {
                down(0, center.copy(x = center.x - 36))
                down(1, center.copy(x = center.x + 36))
                for (step in 1..8) {
                    updatePointerTo(0, center.copy(x = center.x - 36 - step * 10))
                    updatePointerTo(1, center.copy(x = center.x + 36 + step * 10))
                    move()
                }
                up(1); up(0)
            }
            compose.waitUntil(4000) { matrix()[0] > before[0] * 1.1f }
            val zoomed = matrix()
            root.performTouchInput { swipe(center, center.copy(x = center.x + 100f)) }
            compose.waitUntil(4000) { kotlin.math.abs(matrix()[2] - zoomed[2]) > 2f }
            compose.onNodeWithContentDescription(context.getString(R.string.attach_share)).performClick()
            compose.waitUntil(4000) { shared != null }
            assertEquals("image/png", shared!!.type)
            @Suppress("DEPRECATION") val uri = requireNotNull(shared!!.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            assertArrayEquals(bytes, context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
        } finally { instrumentation.removeMonitor(monitor); runBlocking { store.discard(session) } }
    }

    @Test fun pickViewSearchNavigateShareAndRestoreDraft() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val dir = File(context.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val pdf = File(dir, "日本語資料.pdf")
        val text = File(dir, "提出要領.txt").apply { writeText("sample") }
        val source = PdfDocument()
        try {
            for (i in 1..12) {
                val page = source.startPage(PdfDocument.PageInfo.Builder(400, 600, i).create())
                if (i == 1 || i == 12) page.canvas.drawText("数学 Report", 20f, 60f, Paint().apply { textSize = 28f })
                source.finishPage(page)
            }
            pdf.outputStream().use(source::writeTo)
        } finally { source.close() }
        val original = pdf.readBytes()
        fun uri(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val uris = listOf(uri(pdf), uri(text))
        var shared: Intent? = null
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? = when (intent.action) {
                Intent.ACTION_OPEN_DOCUMENT -> Instrumentation.ActivityResult(Activity.RESULT_OK,
                    Intent().apply { clipData = ClipData.newRawUri("pdf", uris[0]).apply { addItem(ClipData.Item(uris[1])) } })
                Intent.ACTION_CHOOSER -> {
                    @Suppress("DEPRECATION")
                    shared = intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                }
                else -> null
            }
        }
        val session = UUID.randomUUID().toString()
        val item = TaskEntity(id = 412, title = "レポート", subject = "数学", dueDate = LocalDate.now(), createdDate = LocalDate.now())
        var saved: TaskEntity? = null
        val restoration = StateRestorationTester(compose)
        instrumentation.addMonitor(monitor)
        try {
            restoration.setContent {
                AppTheme(UiDesignMode.MATERIAL_3, dynamicColor = false) {
                    AddTaskScreen(task = item, attachmentSessionId = session, onBack = {}, onSave = { saved = it })
                }
            }
            compose.onNodeWithText(context.getString(R.string.attach_add)).performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithText(pdf.name).fetchSemanticsNodes().size == 1 }
            pdf.delete(); text.delete()
            compose.onNodeWithText(pdf.name).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.attach_search)).performClick()
            compose.onNodeWithText(context.getString(R.string.attach_search)).performTextInput("数学")
            compose.waitUntil(12000) { compose.onAllNodesWithText("1 / 2 件").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription(context.getString(R.string.attach_next)).performClick()
            compose.waitUntil(8000) { compose.onAllNodesWithText("12 / 12").fetchSemanticsNodes().isNotEmpty() }
            val thumb = compose.onNodeWithContentDescription(context.getString(R.string.attach_page_scroll))
            thumb.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
            compose.onNodeWithText("1 / 12").assertExists()
            val height = compose.onNode(isDialog()).fetchSemanticsNode().size.height.toFloat()
            thumb.performTouchInput { swipe(center, center.copy(y = center.y + height), 450) }
            compose.waitUntil(5000) { compose.onAllNodesWithText("12 / 12").fetchSemanticsNodes().isNotEmpty() }
            thumb.performTouchInput { swipe(center, center.copy(y = center.y - height), 450) }
            compose.waitUntil(5000) { compose.onAllNodesWithText("1 / 12").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription(context.getString(R.string.attach_share)).performClick()
            compose.waitUntil(5000) { shared != null }
            val send = requireNotNull(shared)
            assertEquals("application/pdf", send.type)
            @Suppress("DEPRECATION") val stream = requireNotNull(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            assertEquals("content", stream.scheme)
            assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertArrayEquals(original, context.contentResolver.openInputStream(stream)!!.use { it.readBytes() })
            compose.onAllNodesWithContentDescription(context.getString(R.string.cd_back)).onLast().performClick()
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithContentDescription(context.getString(R.string.attach_remove, text.name)).performClick()
            compose.onNodeWithText("保存").performClick()
            compose.runOnIdle { assertEquals(listOf(pdf.name), saved?.attachments?.map { it.name }); assertTrue(item.attachments.isEmpty()) }
        } finally {
            instrumentation.removeMonitor(monitor)
            runBlocking { AttachmentStore(context).discard(session) }
            dir.deleteRecursively()
        }
    }
}
