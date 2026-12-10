package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.TaskEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TaskDuplicateTest {
    @Test fun preservesAllContentAndClearsDeviceIds() {
        val date = LocalDate.of(2026, 3, 31)
        val original = TaskEntity(id = 77, lessonId = 19, extraLessonId = "extra-1", subject = "数学", teacher = "教員",
            title = "レポート", description = "説明", dueDate = date, isCompleted = true, completedDate = date,
            createdDate = date, updatedAt = 123, priority = 1, useTeacherMatching = true, calendarEventId = 42,
            reminderEnabled = true, reminderDate = date, reminderCalendarEventId = 43, submissionUrl = "https://example.edu/")
        val today = date.plusDays(1)
        val result = original.forDuplicate("レポートのコピー", today)
        assertEquals(original.copy(id = 0, title = "レポートのコピー", createdDate = today, updatedAt = 0,
            calendarEventId = null, reminderCalendarEventId = null), result)
        assertEquals(77L, original.id)
    }
}
