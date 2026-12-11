package jp.linkserver.nittcsc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.os.ParcelFileDescriptor
import io.legere.pdfiumandroid.PdfiumCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlin.math.roundToInt

internal data class PdfHit(val page: Int, val areas: List<RectF>)
internal data class PdfSearch(val hits: List<PdfHit>, val hasText: Boolean)
internal data class PdfPreview(val image: Bitmap, val aspect: Float)

internal class AttachmentPdfDocument(context: Context, file: File) {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val document = try { PdfiumCore(context).newDocument(descriptor) } catch (e: Exception) { descriptor.close(); throw e }
    private val mutex = Mutex()
    val count = document.getPageCount()

    suspend fun pageAspects(): FloatArray = withContext(Dispatchers.IO) {
        mutex.withLock {
            currentCoroutineContext().ensureActive()
            val sizes = document.getPageSizes(72)
            require(sizes.size == count && count > 0)
            FloatArray(count) { i ->
                val size = sizes[i]
                require(size.width > 0 && size.height > 0)
                size.width.toFloat() / size.height
            }
        }
    }

    suspend fun render(index: Int, width: Int, maxHeight: Int = 2560): PdfPreview = withContext(Dispatchers.IO) {
        mutex.withLock {
            currentCoroutineContext().ensureActive()
            requireNotNull(document.openPage(index)).use { page ->
                val pageWidth = page.getPageWidthPoint()
                val pageHeight = page.getPageHeightPoint()
                require(pageWidth > 0 && pageHeight > 0)
                val aspect = pageWidth.toFloat() / pageHeight
                val scale = minOf(width.coerceIn(64, 2048).toFloat() / pageWidth, maxHeight.toFloat() / pageHeight)
                val image = Bitmap.createBitmap((pageWidth * scale).roundToInt().coerceAtLeast(1),
                    (pageHeight * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                image.eraseColor(Color.WHITE)
                page.renderPageBitmap(image, 0, 0, image.width, image.height, true, false)
                PdfPreview(image, aspect)
            }
        }
    }

    suspend fun close() = mutex.withLock { try { document.close() } finally { descriptor.close() } }
}

/** Search on a separate descriptor so page rendering can continue while scanning. */
internal suspend fun searchAttachmentPdf(context: Context, file: File, query: String): PdfSearch = withContext(Dispatchers.IO) {
    val hits = mutableListOf<PdfHit>()
    var hasText = false
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfiumCore(context).newDocument(descriptor).use { document ->
            for (index in 0 until document.getPageCount()) {
                currentCoroutineContext().ensureActive()
                document.openPage(index)?.use { page ->
                    page.openTextPage().use { text ->
                        if (text.textPageCountChars() == 0) return@use
                        hasText = true
                        text.findStart(query, emptySet(), 0)?.use { search ->
                            while (search.findNext()) {
                                currentCoroutineContext().ensureActive()
                                val rects = text.textPageCountRects(search.getSchResultIndex(), search.getSchCount())
                                val areas = (0 until rects).mapNotNull { r ->
                                    text.textPageGetRect(r)?.let { box ->
                                        val rect = page.mapRectToDevice(0, 0, 16384, 16384, 0, box)
                                        RectF(rect).apply {
                                            sort()
                                            left /= 16384f; right /= 16384f
                                            top /= 16384f; bottom /= 16384f
                                        }
                                    }
                                }
                                hits += PdfHit(index, areas)
                                require(hits.size <= 100_000)
                            }
                        }
                    }
                }
            }
        }
    }
    PdfSearch(hits, hasText)
}
