package jp.linkserver.nittcsc.logic

import org.junit.Assert.*
import org.junit.Test

class SubmissionUrlTest {
    @Test fun preservesPathQueryAndFragment() {
        val url = "https://example.edu:8443/提出?a=%2F+b&b=1#page"
        assertEquals(url, validSubmissionUrl("  $url  "))
        assertEquals("http://localhost/file", validSubmissionUrl("http://localhost/file"))
        val international = "https://例え.テスト:8443/提出?key=%2F#項目"
        assertEquals(international, validSubmissionUrl(international))
    }

    @Test fun acceptsEmptyAndRejectsInvalidExternalTargets() {
        assertNull(parseSubmissionUrl(null))
        assertNull(parseSubmissionUrl("  "))
        listOf("javascript:alert(1)", "file:///a", "https:///a", "https://x:65536",
            "https://bad host/a", "https://x/%XZ", "example.edu", "intent://example.edu").forEach {
            assertNull(it, validSubmissionUrl(it))
            assertThrows(IllegalArgumentException::class.java) { parseSubmissionUrl(it) }
        }
    }
}
