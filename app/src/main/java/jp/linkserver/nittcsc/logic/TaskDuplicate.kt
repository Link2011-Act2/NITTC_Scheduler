package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.TaskEntity
import java.time.LocalDate

internal fun TaskEntity.forDuplicate(copyTitle: String, today: LocalDate = LocalDate.now()) = copy(
    id = 0,
    title = copyTitle,
    createdDate = today,
    updatedAt = 0,
    calendarEventId = null,
    reminderCalendarEventId = null
)
