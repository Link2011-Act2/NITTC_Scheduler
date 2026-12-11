package jp.linkserver.nittcsc.data

import jp.linkserver.nittcsc.logic.TaskReminderKind
import jp.linkserver.nittcsc.logic.automaticTaskReminderTimes
import java.time.LocalDate
import java.time.LocalDateTime

interface ReminderItem {
    val id: Long
    val subject: String
    val title: String
    val dueDate: LocalDate
    val dueHour: Int
    val dueMinute: Int
    val isCompleted: Boolean
    val reminderEnabled: Boolean
    val reminderDate: LocalDate?
    val reminderHour: Int
    val reminderMinute: Int
}

fun taskReminderTimes(task: ReminderItem?, schedule: EffectiveSchoolSchedule): Map<TaskReminderKind, LocalDateTime> {
    if (task == null || task.isCompleted || task.id <= 0L) return emptyMap()
    return automaticTaskReminderTimes(task.dueDate, schedule.arrivalTime(task.dueDate),
        schedule.settings.departureTime()).toMutableMap().apply {
        val reminderDate = task.reminderDate
        if (task.reminderEnabled && reminderDate != null &&
            task.reminderHour in 0..23 && task.reminderMinute in 0..59) {
            put(TaskReminderKind.MANUAL, reminderDate.atTime(task.reminderHour, task.reminderMinute))
        }
        if (task.dueHour in 0..23 && task.dueMinute in 0..59) {
            val deadline = task.dueDate.atTime(task.dueHour, task.dueMinute)
            entries.removeAll { it.value == deadline }
            put(TaskReminderKind.DEADLINE, deadline)
        }
    }
}
