package jp.linkserver.nittcsc.ui

import jp.linkserver.pyrite.screen.PyriteNavigationDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class SchedulerScreenNavigationTest {
    @Test fun notificationsAndIncomingConnectionsReturnToOpenEditor() {
        assertEquals(listOf(TASK_EDITOR, "main"), schedulerScreens(taskEditor = true))
        assertEquals(listOf("update", TASK_EDITOR, "main"),
            schedulerScreens(update = true, taskEditor = true))
        assertEquals(listOf("nearbySync", TASK_EDITOR, "main"),
            schedulerScreens(nearbySync = true, taskEditor = true))
        assertEquals(PyriteNavigationDirection.Backward, schedulerNavigationDirection("update", TASK_EDITOR))
        assertEquals(PyriteNavigationDirection.Forward, schedulerNavigationDirection(TASK_EDITOR, "nearbySync"))
    }

    @Test fun closingTopScreenRevealsOnlyActiveParents() {
        assertEquals(listOf("main"), schedulerScreens())
        assertEquals(listOf("oss", "about", "settings", "main"), schedulerScreens(oss = true, about = true))
        assertEquals(listOf("update", "main"), schedulerScreens(update = true))
        assertEquals(listOf("update", "lessonSearch", "main"), schedulerScreens(update = true, lessonSearch = true))
        assertEquals(listOf("specialTimetableSettings", "settings", "main"),
            schedulerScreens(settings = true, specialTimetableSettings = true))
        assertEquals(listOf("nearbySync", "syncDiscovery", "sync", "main"),
            schedulerScreens(nearbySync = true, syncDiscovery = true, sync = true))
        assertEquals(listOf("nearbySync", "main"), schedulerScreens(nearbySync = true))
        assertEquals(listOf("qrShare", "main"), schedulerScreens(qrShare = true))
        assertEquals(listOf("lessonChange", "main"), schedulerScreens(lessonChange = true))
        assertEquals(listOf("taskPlanCalendar", "main"), schedulerScreens(taskPlanCalendar = true))
        assertEquals(listOf("vlm", "main"), schedulerScreens(vlm = true))
    }

    @Test fun directExamEditingSkipsPeriodListOnlyWhenAnEditorWasOpened() {
        assertEquals(listOf("examTimetableEditor", "examTimetablePeriods", "main"),
            schedulerScreens(examEditor = true, examPeriods = true))
        assertEquals(listOf("examTimetableEditor", "main"),
            schedulerScreens(examEditor = true, examPeriods = true, examFromTimetable = true))
        assertEquals(listOf("examTimetablePeriods", "main"),
            schedulerScreens(examPeriods = true, examFromTimetable = true))
    }

    @Test fun settingsDetailsUseActualInitialAndTargetRoutes() {
        for (detail in SettingsDestination.entries.filter { it != SettingsDestination.OVERVIEW }) {
            assertEquals(PyriteNavigationDirection.Forward, settingsNavigationDirection(SettingsDestination.OVERVIEW, detail))
            assertEquals(PyriteNavigationDirection.Backward, settingsNavigationDirection(detail, SettingsDestination.OVERVIEW))
        }
        assertEquals(PyriteNavigationDirection.Forward,
            settingsNavigationDirection(SettingsDestination.LESSON, SettingsDestination.LESSON_NOTIFICATIONS))
    }

    @Test fun forwardAndBackFollowSettingsAboutAndEditorParents() {
        for ((parent, child) in listOf(
            "main" to "settings", "settings" to "about", "about" to "oss", "about" to "update",
            "settings" to "specialTimetableSettings", "settings" to "sync", "sync" to "syncDiscovery",
            "sync" to "nearbySync", "syncDiscovery" to "nearbySync", "examTimetablePeriods" to "examTimetableEditor",
            "main" to "lessonChange", "main" to "taskPlanCalendar"
        )) {
            assertEquals("$parent -> $child", PyriteNavigationDirection.Forward, schedulerNavigationDirection(parent, child))
            assertEquals("$child -> $parent", PyriteNavigationDirection.Backward, schedulerNavigationDirection(child, parent))
        }
    }
}
