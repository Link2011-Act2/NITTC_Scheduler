package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.ChangedLessonEntity
import jp.linkserver.nittcsc.data.ResolvedLesson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LessonSearchTest {
    private val monday = LocalDate.of(2026, 4, 6)

    @Test fun searchesInTimetableOrderWithoutResolvingAgain() = runBlocking {
        val tuesday = monday.plusDays(1)
        val changed = ChangedLessonEntity(tuesday, 0, "情報Ⅲ", "山田")
        var calls = 0
        val rows = collectSearchableLessons(monday, tuesday, CLASS_SLOTS.take(3),
            isCancelled = { date, index -> date == monday && index == 1 },
            resolve = { date, index ->
                calls++
                when {
                    index == 2 -> ResolvedLesson(" ", "山田")
                    date == tuesday && index == 1 -> null
                    else -> ResolvedLesson("情報Ⅲ", "山田", "第１実験室")
                }
            },
            change = { date, index -> changed.takeIf { date == tuesday && index == 0 } })
        assertEquals(listOf(monday, tuesday), rows.map { it.date })
        assertFalse(rows.first().isChanged)
        assertTrue(rows.last().isChanged)
        fun matches(query: String) = rows.filter { it.matches(tokenizeSearchQuery(query)) }
        assertEquals(rows, matches("情報III 山田 第1実験室"))
        assertEquals(rows, matches("\"情報3\" 山"))
        assertEquals(rows, matches("情報3 \"山田\" \"第1実験室\""))
        assertTrue(matches("情報I").isEmpty())
        assertTrue(matches("\"情報III 山田\"").isEmpty())
        assertTrue(matches("\"第1\"").isEmpty())
        assertEquals(listOf(rows.last()), matches("\"火曜日\" \"2026-04-07\""))
        assertEquals(listOf(rows.first()), matches("月曜 2026/04/06 1/2校時"))
        assertTrue(matches("火曜 数学").isEmpty())
        assertTrue(matches("　").isEmpty())
        assertEquals(5, calls)
    }

    @Test fun searchIsLimitedToTheFirst730DaysAndNewSnapshotsUseNewValues() = runBlocking {
        suspend fun search(subject: String) = collectSearchableLessons(
            monday, monday.plusYears(3), CLASS_SLOTS.take(1), { _, _ -> false },
            { _, _ -> ResolvedLesson(subject, "") }, { _, _ -> null }
        )
        val rows = search("前")
        assertEquals(730, rows.size)
        assertEquals(monday.plusDays(729), rows.last().date)
        assertTrue(search("後").none { it.matches(tokenizeSearchQuery("前")) })
    }
}
