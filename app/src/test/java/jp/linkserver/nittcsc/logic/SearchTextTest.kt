package jp.linkserver.nittcsc.logic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {
    @Test fun numbersAreWholeEvenWhenSubjectNameIsPartial() {
        val names = listOf("英語Ⅰ", "英語I", "英語1", "英語II", "英語III", "英語10", "英語21")
        for (name in names) {
            assertTrue(subjectContains(name, "英語"))
            for (query in listOf("英語I", "英語１", "\"英語Ⅰ\"", "＂英語ｉ＂")) {
                assertTrue("$name / $query", subjectContains(name, query) == (name in names.take(3)))
            }
        }
        assertTrue(subjectContains("応用数学Ⅰ演習", "数学1"))
        assertFalse(subjectContains("応用数学Ⅰ演習", "\"数学1\""))
        assertFalse(subjectContains("数学10", "数学1"))
        assertFalse(subjectContains("数学21", "1"))
        assertFalse(subjectContains("数学Ⅳ", "数学I"))
    }

    @Test fun romanNumeralsAndDigitsMatchInEitherDirection() {
        for ((number, roman) in listOf(
            1 to "ⅰ", 2 to "Ｉｉ", 3 to "III", 3 to "Ⅲ", 4 to "Ⅳ", 5 to "v", 6 to "VI",
            8 to "Ⅷ", 9 to "ix", 10 to "Ⅹ", 12 to "Ⅻ", 14 to "XIV", 21 to "XXI", 42 to "XLII"
        )) {
            assertTrue(roman, subjectContains("情報$number", "情報$roman"))
            assertTrue(roman, subjectContains("情報$roman", "\"情報$number\""))
        }
        assertTrue(subjectContains("EnglishⅡ", "\"English 2\""))
        assertTrue(subjectContains("English II", "\"English２\""))
        assertFalse(subjectContains("情報IIII", "情報4"))
    }

    @Test fun wordsKeepTheirLettersAndOtherFieldsKeepPartialNumbers() {
        for (word in listOf("English", "IT", "Visual", "Civil", "Excel", "VLSI", "MIX", "C言語")) {
            assertTrue(subjectContains(word, word.lowercase()))
            for (query in listOf("1", "5", "10", "100", "1009")) {
                assertFalse("$word / $query", subjectContains(word, query))
            }
        }
        assertTrue(subjectContains("Civil Engineering", "iv"))
        assertFalse(subjectContains("英語IT演習", "英語I"))
        val row = SearchText("英語II", "第１０１教室", "Room IV", "山田I")
        assertTrue(row.matches(tokenizeSearchQuery("第1 Room 山田")))
        assertFalse(row.matches(tokenizeSearchQuery("第I")))
        assertFalse(row.matches(tokenizeSearchQuery("\"Room 4\"")))
        assertFalse(row.matches(tokenizeSearchQuery("山田1")))
    }

    @Test fun quotesGroupSpacesAndUnfinishedInputStaysSearchable() {
        val row = SearchText("英語Ⅰ", "山田 太郎", "第1教室")
        assertTrue(row.matches(tokenizeSearchQuery("＂英語１＂　\"山田 太郎\" 教室")))
        assertTrue(row.matches(tokenizeSearchQuery("\"英語1\" \"山田")))
        assertTrue(row.matches(tokenizeSearchQuery("\"英")))
        assertTrue(tokenizeSearchQuery("\"").isEmpty())
        assertTrue(tokenizeSearchQuery("＂＂ \"  \"").isEmpty())
        assertFalse(row.matches(tokenizeSearchQuery("\"英語I 山田 太郎\"")))
        assertFalse(row.matches(tokenizeSearchQuery("\"英語I\" \"山田\"")))
    }
}
