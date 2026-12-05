package jp.linkserver.nittcsc.data

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UiDesignPreferencesTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private var dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val preferencesFile: File
        get() = File(temporaryFolder.root, "ui_design.preferences_pb")

    @After
    fun tearDown() = runBlocking {
        dataStoreScope.coroutineContext.job.cancelAndJoin()
    }

    @Test
    fun initialModeIsMaterial3ExpressiveWithoutWritingIt() = runBlocking {
        assertFalse(preferencesFile.exists())
        val preferences = createPreferences()

        assertEquals(UiDesignMode.MATERIAL_3_EXPRESSIVE, preferences.uiDesignMode.first())
        assertEquals(UiDesignMode.MATERIAL_3_EXPRESSIVE, reopenPreferences().uiDesignMode.first())
        // 既定値は読み出し時に決まり、起動のたびに保存されない。
        assertFalse(preferencesFile.exists())
    }

    @Test
    fun explicitMaterial3SelectionPersistsAcrossRestarts() = runBlocking {
        val preferences = createPreferences()

        preferences.setUiDesignMode(UiDesignMode.MATERIAL_3)
        assertEquals(UiDesignMode.MATERIAL_3, preferences.uiDesignMode.first())
        assertTrue(preferencesFile.isFile)

        assertEquals(UiDesignMode.MATERIAL_3, reopenPreferences().uiDesignMode.first())
        assertEquals(UiDesignMode.MATERIAL_3, reopenPreferences().uiDesignMode.first())
    }

    @Test
    fun selectionCanSwitchBothWays() = runBlocking {
        val preferences = createPreferences()

        preferences.setUiDesignMode(UiDesignMode.MATERIAL_3)
        preferences.setUiDesignMode(UiDesignMode.MATERIAL_3_EXPRESSIVE)
        val restoredPreferences = reopenPreferences()
        assertEquals(UiDesignMode.MATERIAL_3_EXPRESSIVE, restoredPreferences.uiDesignMode.first())

        restoredPreferences.setUiDesignMode(UiDesignMode.MATERIAL_3)
        assertEquals(UiDesignMode.MATERIAL_3, reopenPreferences().uiDesignMode.first())
    }

    @Test
    fun legacyPreferencesWithOnlyWarningFlagBecomeExpressiveAndFlagIsCleanedUp() = runBlocking {
        // 試験運用時代に警告だけ確認してデザインを選ばなかった状態。
        createPreferences()
        preferencesDataStore.edit { it[LEGACY_WARNING_KEY] = true }
        val preferences = reopenPreferences()
        assertEquals(UiDesignMode.MATERIAL_3_EXPRESSIVE, preferences.uiDesignMode.first())

        preferences.setUiDesignMode(UiDesignMode.MATERIAL_3)
        assertNull(preferencesDataStore.data.first()[LEGACY_WARNING_KEY])
        assertEquals(UiDesignMode.MATERIAL_3, reopenPreferences().uiDesignMode.first())
    }

    private lateinit var preferencesDataStore: androidx.datastore.core.DataStore<
        androidx.datastore.preferences.core.Preferences
    >

    private fun createPreferences(): UiDesignPreferences {
        preferencesDataStore = PreferenceDataStoreFactory.create(
            // Bare JVM Android stubs report SDK 0; FileStorage then uses renameTo,
            // which cannot replace an existing file on Windows. Keep this test's
            // real disk IO on the JVM filesystem without changing production storage.
            storage = OkioStorage(
                fileSystem = FileSystem.SYSTEM,
                serializer = PreferencesSerializer,
                producePath = { preferencesFile.path.toPath() }
            ),
            scope = dataStoreScope,
        )
        return UiDesignPreferences(preferencesDataStore)
    }

    private companion object {
        val LEGACY_WARNING_KEY = booleanPreferencesKey("material_3_expressive_warning_acknowledged")
    }

    private suspend fun reopenPreferences(): UiDesignPreferences {
        dataStoreScope.coroutineContext.job.cancelAndJoin()
        dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        return createPreferences()
    }
}
