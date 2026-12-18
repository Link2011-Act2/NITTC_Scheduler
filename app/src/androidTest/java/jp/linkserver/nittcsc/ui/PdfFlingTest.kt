package jp.linkserver.nittcsc.ui

import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.launch

class PdfFlingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun jumpDuringDoubleTapStopsPendingScrollAndZoom() {
        lateinit var viewport: PdfViewport
        lateinit var list: LazyListState
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        compose.setContent {
            scope = androidx.compose.runtime.rememberCoroutineScope()
            list = rememberLazyListState()
            viewport = androidx.compose.runtime.remember {
                PdfViewport(FloatArray(109) { 1f }, 400, 0, list,
                    androidx.compose.runtime.mutableFloatStateOf(1f), androidx.compose.runtime.mutableFloatStateOf(0f))
            }
            androidx.compose.foundation.lazy.LazyColumn(state = list) {
                items(109) { androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(400.dp)) }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { viewport.motion = scope.launch { viewport.toggleZoom(Offset(200f,200f), 500) } }
        compose.mainClock.advanceTimeBy(96)
        val width = compose.runOnIdle {
            viewport.stopMotion()
            list.requestScrollToItem(90)
            viewport.geometry.width
        }
        compose.mainClock.advanceTimeBy(500)
        compose.mainClock.autoAdvance = true
        compose.runOnIdle {
            viewport.onGeometryApplied(viewport.geometry)
            assertFalse(viewport.transforming)
            assertEquals(width, viewport.geometry.width)
            assertEquals(90, list.firstVisibleItemIndex)
        }
    }

    @Test fun singlePageZoomAndSearchNavigateTheSameDocument() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val file = File.createTempFile("search-zoom", ".pdf", context.cacheDir)
        val search = androidx.compose.runtime.mutableStateOf(false)
        lateinit var list: LazyListState
        try {
            instrumentation.context.assets.open("pdf-search-text.pdf").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            compose.setContent {
                list = rememberLazyListState()
                PdfContent(file, search.value, list)
            }
            compose.waitUntil(15000) { list.layoutInfo.totalItemsCount == 1 }
            val normal = compose.runOnIdle { list.layoutInfo.visibleItemsInfo.first().size }
            compose.onRoot().performTouchInput { doubleClick(Offset(width * .8f, height * .25f)) }
            compose.mainClock.advanceTimeBy(500)
            compose.runOnIdle { search.value = true }
            compose.onNode(hasSetTextAction()).performTextInput("Report")
            val next = compose.onNodeWithContentDescription(context.getString(R.string.attach_next))
            compose.waitUntil(15000) {
                compose.onAllNodesWithText(context.getString(R.string.attach_matches, 1, 2)).fetchSemanticsNodes().isNotEmpty()
            }
            next.performClick()
            compose.onNodeWithText(context.getString(R.string.attach_matches, 2, 2)).assertExists()
            compose.runOnIdle { search.value = false }
            compose.waitForIdle()
            compose.runOnIdle {
                assertEquals(0, list.firstVisibleItemIndex)
                assertEquals(2f * normal, list.layoutInfo.visibleItemsInfo.first().size.toFloat(), 2f)
            }
            compose.onRoot().performTouchInput { doubleClick(center) }
            compose.mainClock.advanceTimeBy(500)
            compose.runOnIdle { assertEquals(normal, list.layoutInfo.visibleItemsInfo.first().size) }
        } finally { file.delete() }
    }

    private fun withMixedPages(test: (File) -> Unit) {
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
            test(file)
        } finally { file.delete() }
    }

    @Test fun doubleTapAnchorsAndRestoresMixedPages() = withMixedPages { file ->
        lateinit var list: LazyListState
        compose.setContent {
            list = rememberLazyListState(57)
            PdfContent(file, false, list)
        }
        compose.waitUntil(15000) { list.layoutInfo.totalItemsCount == 109 }
        val root = compose.onRoot()
        val height = compose.runOnIdle { list.layoutInfo.visibleItemsInfo.first().size }
        root.performTouchInput { doubleClick(Offset(width * .7f, height * .4f)) }
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle {
            assertEquals(57, list.firstVisibleItemIndex)
            assertEquals(height * .4f, list.firstVisibleItemScrollOffset.toFloat(), 4f)
        }
        root.performTouchInput { doubleClick(Offset(width * .7f, height * .4f)) }
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle {
            assertEquals(57, list.firstVisibleItemIndex)
            assertEquals(height, list.layoutInfo.visibleItemsInfo.first().size)
            assertTrue(list.firstVisibleItemScrollOffset < 4)
        }
    }

    @Test fun movingPinchAcrossPagesContinuesAsDiagonalDrag() = withMixedPages { file ->
        lateinit var list: LazyListState
        compose.setContent {
            list = rememberLazyListState()
            PdfContent(file, false, list)
        }
        compose.waitUntil(15000) { list.layoutInfo.totalItemsCount == 109 }
        val root = compose.onRoot()
        val size = compose.runOnIdle { list.layoutInfo.viewportSize }
        val unit = minOf(size.width, size.height).toFloat()
        // 1ページ目の下端を画面内に残し、2ページ目の上でピンチする。
        compose.runOnIdle { list.requestScrollToItem(0, size.width - (unit * 0.25f).toInt()) }
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.attach_page, 2)
        val page = compose.onNodeWithContentDescription(label)
        compose.waitUntil(10000) { compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
        fun origin() = page.fetchSemanticsNode().positionInRoot
        fun checkPosition(expected: Offset) {
            val actual = origin()
            assertEquals("horizontal", expected.x, actual.x, 3f)
            assertEquals("vertical", expected.y, actual.y, 3f)
        }
        val start = Offset(unit * 0.4f, unit * 0.48f)
        val end = start + Offset(unit * 0.06f, unit * 0.04f)
        val span = Offset(unit * 0.1f, 0f)
        val before = origin()
        root.performTouchInput {
            down(0, start - span)
            down(1, start + span)
            updatePointerTo(0, end - span * 2f)
            updatePointerTo(1, end + span * 2f)
            move()
        }
        val after = end - (start - before) * 2f
        checkPosition(after)
        root.performTouchInput { up(1) }
        checkPosition(after)
        val pan = Offset(-unit * 0.08f, -unit * 0.07f)
        root.performTouchInput { moveBy(0, pan) }
        checkPosition(after + pan)
        root.performTouchInput {
            down(1, end + span)
            up(1)
            up(0)
        }
        checkPosition(after + pan)
    }

    @Test fun zoomLimitsAndDiagonalFlingKeepContentInsideViewport() = withMixedPages { file ->
        lateinit var list: LazyListState
        compose.setContent {
            list = rememberLazyListState()
            PdfContent(file, false, list)
        }
        compose.waitUntil(15000) { list.layoutInfo.totalItemsCount == 109 }
        val root = compose.onRoot()
        val size = compose.runOnIdle { list.layoutInfo.viewportSize }
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.attach_page, 1)
        val page = compose.onNodeWithContentDescription(label)
        compose.waitUntil(10000) { compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
        val unit = minOf(size.width, size.height).toFloat()
        val focus = Offset(unit * 0.4f, unit * 0.3f)
        fun pinchBy(from: Float, to: Float) {
            val initial = Offset(unit * from, 0f)
            val final = Offset(unit * to, 0f)
            root.performTouchInput {
                pinch(start0 = focus - initial, end0 = focus - final,
                    start1 = focus + initial, end1 = focus + final, durationMillis = 240)
            }
        }
        pinchBy(0.05f, 0.32f)
        val before = page.fetchSemanticsNode().positionInRoot
        assertEquals(size.width * 4, list.layoutInfo.viewportSize.width)
        assertEquals(-focus.x * 3, before.x, 4f)
        assertEquals(-focus.y * 3, before.y, 4f)
        val drag = Offset(unit * 0.14f, unit * 0.12f)
        root.performTouchInput { swipe(focus, focus + drag, 110) }
        val after = page.fetchSemanticsNode().positionInRoot
        assertTrue("Horizontal fling: $before -> $after", after.x > before.x + drag.x && after.x <= 0f)
        assertTrue("Vertical fling: $before -> $after", after.y > before.y + drag.y && after.y <= 0f)
        pinchBy(0.32f, 0.05f)
        assertEquals(size.width, list.layoutInfo.viewportSize.width)
        assertEquals(Offset.Zero, page.fetchSemanticsNode().positionInRoot)
    }

    @Test fun mixedPagesKeepTheirHeightDuringRepeatedFlings() = withMixedPages { file ->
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
            pinch(start0 = center.copy(x = width * 0.38f), end0 = center.copy(x = width * 0.2f),
                start1 = center.copy(x = width * 0.62f), end1 = center.copy(x = width * 0.8f), durationMillis = 300)
        }
        compose.waitUntil(5000) { list.layoutInfo.viewportSize.width > originalWidth * 1.3f }
        compose.runOnIdle { heights.clear(); changed.clear() }
        fling(true); fling(false)
        compose.runOnIdle { assertTrue("Zoomed page heights changed: $changed", changed.isEmpty()) }
    }
}
