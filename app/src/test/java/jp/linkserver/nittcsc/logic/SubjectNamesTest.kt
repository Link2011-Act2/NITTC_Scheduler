package jp.linkserver.nittcsc.logic

import org.junit.Assert.*
import org.junit.Test
import java.text.Normalizer

class SubjectNamesTest {
    @Test fun onlyRomanNumeralGlyphsAreNormalizedWithinMixedText() {
        val prefix = "Ａ１🐧㍍"
        val numerals = ('\u2160'..'\u217f').joinToString("")
        assertEquals(prefix, normalizeSubjectRomanNumerals(prefix))
        assertEquals(prefix + Normalizer.normalize(numerals, Normalizer.Form.NFKC) + prefix,
            normalizeSubjectRomanNumerals(prefix + numerals + prefix))
    }

    @Test fun romanGlyphsCompareWithoutChangingOtherCharacters() {
        assertTrue(sameSubject("英語II", "英語Ⅱ"))
        assertTrue(sameSubject("数学IV", "数学Ⅳ"))
        assertTrue(sameSubject("保体I", "保体Ⅰ"))
        assertFalse(sameSubject("英語I", "英語II"))
        assertFalse(sameSubject("数学１", "数学1"))
        assertTrue(subjectContains("数学Ⅳ演習", "数学IV"))
    }
}
