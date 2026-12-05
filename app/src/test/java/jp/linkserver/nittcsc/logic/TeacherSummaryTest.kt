package jp.linkserver.nittcsc.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class TeacherSummaryTest {
    private val others = { shown: String, hidden: Int -> "$shown 他${hidden}名" }

    @Test fun splitsJapaneseAndAsciiSeparators() {
        assertEquals(listOf("佐藤", "鈴木", "高橋", "田中"), splitTeacherNames(" 佐藤、鈴木，高橋, 田中、 "))
    }

    @Test fun singleOrBlankTeacherHasOnlyOneCandidate() {
        assertEquals(listOf("佐藤"), teacherSummaryCandidates("佐藤", others))
        assertEquals(listOf(""), teacherSummaryCandidates("  ", others))
    }

    @Test fun candidatesStartWithEveryoneAndHideOneMoreEachStep() {
        assertEquals(
            listOf("佐藤、鈴木、高橋", "佐藤、鈴木 他1名", "佐藤 他2名"),
            teacherSummaryCandidates("佐藤、鈴木、高橋", others)
        )
    }

    @Test fun twoTeachersCanAlsoBeShortenedWhenTooLong() {
        assertEquals(listOf("佐藤、鈴木", "佐藤 他1名"), teacherSummaryCandidates("佐藤,鈴木", others))
    }
}
