package jp.linkserver.nittcsc.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingReminderRefreshTest {
    private val changes = PendingReminderRefresh()

    @Test fun taskAndPlanUpdatesAreMergedAcrossTheDebounceWindow() {
        changes.add(setOf("tasks"))
        changes.add(setOf("tasks", "plans"))
        changes.add(setOf("tasks"))
        assertEquals(setOf(ReminderTarget.TASKS, ReminderTarget.PLANS), changes.take())
        assertTrue(changes.take().isEmpty())
        changes.add(setOf("lesson_notification_exclusions"))
        assertEquals(setOf(ReminderTarget.LESSONS), changes.take())
    }

    @Test fun scheduleChangesAlsoRecalculateAutomaticTaskAndPlanTimes() {
        for (table in listOf("settings", "day_types", "lessons", "school_vacations", "changed_lessons",
            "cancelled_lessons", "exam_lessons", "sktjf_source_state", "nittc_profiles", "usage_mode")) {
            changes.add(setOf(table))
            changes.add(setOf("tasks"))
            assertEquals(table, ReminderTarget.entries.toSet(), changes.take())
        }
    }

    @Test fun changesDuringRefreshAreRetainedAndAnErrorRestoresAllTargets() {
        changes.add(setOf("plans"))
        val active = changes.take()
        changes.add(setOf("tasks"))
        assertEquals(setOf(ReminderTarget.PLANS), active)
        assertEquals(setOf(ReminderTarget.TASKS), changes.take())
        changes.refreshAll()
        changes.add(setOf("plans"))
        assertEquals(ReminderTarget.entries.toSet(), changes.take())
    }
}
