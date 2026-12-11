package jp.linkserver.nittcsc.ui

import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class PdfFlingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun mixedPagesKeepTheirHeightDuringRepeatedFlings() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("mixed-pages", ".pdf", context.cacheDir)
        try {
            val pdf = PdfDocument()
            try {
                for (i in 1..109) {
                    val height = listOf(220, 400, 680)[i % 3]
                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(400, height, i).create())
                    page.canvas.drawText("Page $i", 16f, 48f, android.graphics.Paint().apply { textSize = 22f })
                    pdf.finishPage(page)
                }
                file.outputStream().use(pdf::writeTo)
            } finally { pdf.close() }
            lateinit var list: LazyListState
            val heights = mutableMapOf<Int, Int>()
            val changed = mutableSetOf<Int>()
            compose.setContent {
                list = rememberLazyListState()
                LaunchedEffect(list) {
                    snapshotFlow { list.layoutInfo.visibleItemsInfo.map { it.index to it.size } }.collect { items ->
                        for ((page, size) in items) {
                            val previous = heights.put(page, size)
                            if (previous != null && previous != size) changed.add(page)
                        }
                    }
                }
                PdfContent(file, false, list)
            }
            compose.waitUntil(15000) { list.layoutInfo.totalItemsCount == 109 }
            val pages = compose.onNode(hasScrollToIndexAction())
            fun fling(forward: Boolean) {
                pages.performScrollToIndex(55)
                pages.performTouchInput {
                    val high = center.copy(x = width * 0.18f, y = height * 0.15f)
                    val low = center.copy(x = width * 0.18f, y = height * 0.85f)
                    if (forward) swipe(low, high, 75) else swipe(high, low, 75)
                }
                compose.waitForIdle()
                val index = compose.runOnIdle { list.firstVisibleItemIndex }
                android.util.Log.i("PdfFlingTest", "forward=$forward from=55 to=$index")
                assertTrue("forward=$forward index=$index", if (forward) index > 55 else index < 55)
            }
            repeat(2) { fling(true); fling(false) }
            compose.runOnIdle {
                assertTrue("Page heights changed after layout: $changed", changed.isEmpty())
                heights.clear()
            }
            val originalWidth = compose.runOnIdle { list.layoutInfo.viewportSize.width }
            pages.performTouchInput {
                pinch(center.copy(x = width * 0.38f), center.copy(x = width * 0.62f),
                    center.copy(x = width * 0.2f), center.copy(x = width * 0.8f), 300)
            }
            compose.waitUntil(5000) { list.layoutInfo.viewportSize.width > originalWidth * 1.3f }
            compose.runOnIdle { heights.clear(); changed.clear() }
            fling(true); fling(false)
            compose.runOnIdle { assertTrue("Zoomed page heights changed: $changed", changed.isEmpty()) }
        } finally { file.delete() }
    }
}
