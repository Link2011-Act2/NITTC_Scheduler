package jp.linkserver.nittcsc.ui

import jp.linkserver.nittcsc.R
import org.junit.Assert.assertEquals
import org.junit.Test

class AttachmentFormatTest {
    @Test fun prefersKnownMimeAndFallsBackToTheDisplayExtension() {
        assertEquals(R.string.attach_type_image to "JPEG", attachmentFormat("image/jpeg", "sample.png"))
        assertEquals(R.string.attach_type_document to "PDF", attachmentFormat("application/pdf", "download"))
        assertEquals(R.string.attach_type_sheet to "XLSX", attachmentFormat("application/octet-stream", "list.XLSX"))
        assertEquals(R.string.attach_type_file to "ABC", attachmentFormat("application/octet-stream", "data.abc"))
        assertEquals(R.string.attach_type_file to "", attachmentFormat("application/octet-stream", "download"))
    }
}
