package jp.linkserver.nittcsc.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LessonCalendarSyncEffectTest {
    @get:Rule val compose = createComposeRule()

    @Test fun regrantOnResumeRestartsSyncWithUnchangedExportData() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        var permissionGranted = false
        var syncCount = 0
        val exportRevision = mutableStateOf(0)
        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                rememberLessonCalendarSync(
                    ready = true,
                    syncEnabled = true,
                    exportChanges = listOf(exportRevision.value),
                    readPermission = { permissionGranted }
                ) { syncCount++ }
            }
        }

        fun resume(granted: Boolean) = compose.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.CREATED
            permissionGranted = granted
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }

        fun assertSyncCount(expected: Int) {
            compose.mainClock.advanceTimeBy(1_000)
            compose.runOnIdle { assertEquals(expected, syncCount) }
        }

        assertSyncCount(0)
        resume(granted = true)
        assertSyncCount(1)
        resume(granted = true)
        assertSyncCount(1)
        compose.runOnIdle { exportRevision.value++ }
        assertSyncCount(2)
        resume(granted = false)
        compose.runOnIdle { exportRevision.value++ }
        assertSyncCount(2)
    }

    @Test fun permissionResultWaitsUntilSyncIsReady() {
        val ready = mutableStateOf(false)
        var granted = false
        var syncCount = 0
        lateinit var refreshPermission: () -> Unit
        compose.setContent {
            refreshPermission = rememberLessonCalendarSync(
                ready = ready.value,
                syncEnabled = true,
                exportChanges = emptyList(),
                readPermission = { granted }
            ) { syncCount++ }
        }
        compose.runOnIdle {
            granted = true
            refreshPermission()
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle {
            assertEquals(0, syncCount)
            ready.value = true
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertEquals(1, syncCount) }
    }
}
