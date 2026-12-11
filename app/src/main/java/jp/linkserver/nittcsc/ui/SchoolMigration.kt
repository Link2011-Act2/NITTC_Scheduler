package jp.linkserver.nittcsc.ui

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import jp.linkserver.nittcsc.InternalFeatureFlags
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class StartupSchoolSetup { NEW, MIGRATION }

internal fun startupSchoolSetup(state: SchedulerUiState, pending: Boolean): StartupSchoolSetup? {
    val settings = state.settings ?: return null
    if (!state.initialized || settings.pendingLegacyTimetableYear != null) return null
    return when {
        !settings.initialSetupCompleted && InternalFeatureFlags.INITIAL_SETUP -> StartupSchoolSetup.NEW
        settings.initialSetupCompleted && (state.usageMode?.mode == null || pending) -> StartupSchoolSetup.MIGRATION
        else -> null
    }
}

/** 入力開始時の値を回転後も保持し、属性の保存文字列も含めてDBと比較する。 */
internal data class SchoolAffiliationBaseline(val mode: UsageModeEntity?, val profile: NittcProfileEntity?) {
    companion object {
        val Saver = listSaver<SchoolAffiliationBaseline, Any>(
            save = { (mode, profile) ->
                buildList {
                    add(mode != null); add(mode?.mode.orEmpty()); add(mode?.migratedFromLegacy ?: false)
                    if (profile != null) {
                        add(profile.academicYear); add(profile.program); add(profile.grade); add(profile.classId)
                        add(profile.isDd); add(profile.isInternational); add(profile.additionalAttributesJson)
                    }
                }
            },
            restore = { values ->
                val mode = if (values[0] as Boolean) UsageModeEntity(mode = (values[1] as String).ifEmpty { null },
                    migratedFromLegacy = values[2] as Boolean) else null
                val profile = if (values.size > 3) NittcProfileEntity(values[3] as Int, values[4] as String,
                    values[5] as Int, values[6] as String, values[7] as Boolean, values[8] as Boolean, values[9] as String) else null
                SchoolAffiliationBaseline(mode, profile)
            }
        )
    }
}

/** 取り込みプレビューには保存済みの所属が必要。保存前に再開を予約し、最終操作後に解除する。 */
internal class SchoolMigration(private val preferences: SharedPreferences) {
    private val key = "school-migration-pending"
    var pending by mutableStateOf(preferences.getBoolean(key, false))
        private set

    suspend fun setPending(value: Boolean) {
        if (pending == value) return
        withContext(Dispatchers.IO) {
            val edit = preferences.edit()
            if (value) edit.putBoolean(key, true) else edit.remove(key)
            check(edit.commit())
        }
        pending = value
    }
}
