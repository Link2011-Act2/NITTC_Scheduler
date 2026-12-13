package jp.linkserver.nittcsc.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AttachmentConvertersTest {
    private val converters = Converters()

    @Test fun emptyAndPopulatedAttachmentsRoundTrip() {
        assertEquals("[]", converters.fromAttachments(emptyList()))
        assertEquals(emptyList<TaskAttachment>(), converters.toAttachments("[]"))
        assertEquals(emptyList<TaskAttachment>(), converters.toAttachments(" [ ] "))
        val refs = listOf(TaskAttachment("資料.pdf", "application/pdf", 12, "a".repeat(64)))
        assertEquals(refs, converters.toAttachments(converters.fromAttachments(refs)))
    }

    @Test fun invalidEntriesAreNotTreatedAsEmpty() {
        assertThrows(org.json.JSONException::class.java) { converters.toAttachments("[{}]") }
        assertThrows(IllegalArgumentException::class.java) {
            converters.fromAttachments(List(TaskAttachment.MAX_FILES + 1) {
                TaskAttachment("a", "text/plain", 1, "b".repeat(64))
            })
        }
    }
}
