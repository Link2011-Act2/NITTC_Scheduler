package jp.linkserver.nittcsc.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AttachmentViewerTest {
    @Test fun malformedAndImageOnlyDocumentsHaveRecoverableResults(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File.createTempFile("viewer-errors-", ".pdf", context.cacheDir)
        try {
            file.writeText("%PDF-1.4 damaged")
            assertTrue(runCatching { AttachmentPdfDocument(context, file).close() }.isFailure)
            val scan = PdfDocument()
            try {
                val page = scan.startPage(PdfDocument.PageInfo.Builder(200, 200, 1).create())
                page.canvas.drawRect(4f, 4f, 50f, 40f, Paint())
                scan.finishPage(page)
                file.outputStream().use(scan::writeTo)
            } finally { scan.close() }
            val result = searchAttachmentPdf(context, file, "数学")
            assertFalse(result.hasText)
            assertTrue(result.hits.isEmpty())
            // The fixture has an explicit Unicode map. Device fonts can encode 日 as the radical ⽇.
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets
                .open("pdf-search-text.pdf").use { input -> file.outputStream().use { input.copyTo(it) } }
            val reopened = AttachmentPdfDocument(context, file)
            try {
                assertEquals(1, reopened.pageAspects().size)
                assertTrue(reopened.render(0, 400).image.height > 0)
            } finally { reopened.close() }
            val matches = searchAttachmentPdf(context, file, "Report").hits
            assertEquals(listOf(0, 0), matches.map { it.page })
            assertTrue(matches.first().areas.first().centerY() < matches.last().areas.first().centerY())
            assertEquals(1, searchAttachmentPdf(context, file, "日本語").hits.size)
        } finally { file.delete() }
    }

    @Test fun rendersLastPageAndFindsTextInSeparatePages() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File.createTempFile("viewer-test", ".pdf", context.cacheDir)
        try {
            val output = PdfDocument()
            try {
                for (i in 1..101) {
                    val page = output.startPage(PdfDocument.PageInfo.Builder(400, 600, i).create())
                    if (i == 1 || i == 101) {
                        page.canvas.drawText("数学 Report", 40f, 80f, Paint().apply { textSize = 28f })
                    }
                    output.finishPage(page)
                }
                file.outputStream().use(output::writeTo)
            } finally { output.close() }
            val pdf = AttachmentPdfDocument(context, file)
            try {
                assertEquals(101, pdf.count)
                assertEquals(400, pdf.render(100, 400).image.width)
            } finally { pdf.close() }
            for (query in listOf("Report", "数学")) {
                val result = searchAttachmentPdf(context, file, query)
                assertEquals(listOf(0, 100), result.hits.map { it.page })
                assertTrue(result.hits.all { hit -> hit.areas.any {
                    it.width() > 0f && it.height() > 0f && it.centerX() in 0f..1f && it.centerY() in 0f..1f
                } })
            }
        } finally { file.delete() }
    }
}
