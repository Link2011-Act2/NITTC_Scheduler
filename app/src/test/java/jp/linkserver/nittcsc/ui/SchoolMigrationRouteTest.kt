package jp.linkserver.nittcsc.ui

import jp.linkserver.nittcsc.BuildConfig
import jp.linkserver.nittcsc.data.SettingsEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class SchoolMigrationRouteTest {
    private val date = LocalDate.of(2026, 4, 1)
    private val settings = SettingsEntity(termStart = date, termEnd = date.plusMonths(6), initialSetupCompleted = true)
    private val state = SchedulerUiState(initialized = true, settings = settings)

    @Test fun legacyTermAssignmentAndNewSetupTakePriority() {
        assertNull(startupSchoolSetup(state.copy(settings = settings.copy(pendingLegacyTimetableYear = 2026)), true))
        assertNull(startupSchoolSetup(state.copy(initialized = false), false))
        assertEquals(StartupSchoolSetup.NEW, startupSchoolSetup(state.copy(settings = settings.copy(initialSetupCompleted = false)), false))
    }

    @Test fun onlyUnconfiguredOrInterruptedExistingUsersEnterMigration() {
        assertEquals(StartupSchoolSetup.MIGRATION, startupSchoolSetup(state, false))
        assertEquals(StartupSchoolSetup.MIGRATION, startupSchoolSetup(state.copy(usageMode = UsageModeEntity()), false))
        for (mode in SchedulerUsageMode.entries) {
            val configured = state.copy(usageMode = UsageModeEntity(mode = mode.name, migratedFromLegacy = true))
            assertNull(startupSchoolSetup(configured, false))
            assertEquals(StartupSchoolSetup.MIGRATION, startupSchoolSetup(configured, true))
        }
    }

    @Test fun migrationUsesOnlySchoolAffiliationAndFinalChoice() {
        assertEquals(listOf(SetupStep.SCHOOL, SetupStep.AFFILIATION, SetupStep.AUTO_FILL),
            SetupStep.stepsFor(SchedulerUsageMode.NITTC, true))
        assertEquals(listOf(SetupStep.SCHOOL, SetupStep.REVIEW), SetupStep.stepsFor(SchedulerUsageMode.GENERIC, true))
    }

    @Test fun onlyRegularBuildOffersNotificationAndCalendarSetup() {
        val nittc = SetupStep.stepsFor(SchedulerUsageMode.NITTC)
        val generic = SetupStep.stepsFor(SchedulerUsageMode.GENERIC)
        assertEquals(!BuildConfig.LEGACY, SetupStep.CONVENIENCE in nittc)
        assertEquals(!BuildConfig.LEGACY, SetupStep.CONVENIENCE in generic)
        assertEquals(if (BuildConfig.LEGACY) 3 else 4, nittc.size)
        assertEquals(if (BuildConfig.LEGACY) 5 else 6, generic.size)
    }
}
