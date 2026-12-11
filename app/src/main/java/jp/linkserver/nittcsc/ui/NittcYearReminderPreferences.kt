package jp.linkserver.nittcsc.ui

import android.content.SharedPreferences
import androidx.compose.runtime.*
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.logic.academicYearForDate
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.sktjf.SktjfUpdateKey
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.LocalDate

internal const val SKTJF_UPDATE_NOTICE_PREFERENCES = "sktjf_update_notices"
internal fun affiliationReminderKey(year: Int) = "affiliation-required:$year"
internal fun affiliationPromptedKey(year: Int) = "affiliation-prompted:$year"
internal fun currentAffiliationPromptedKey(year: Int) = "current-affiliation-prompted:$year"

/** 保存が完了した年度とクラスだけを対象にする。仮想環境では同じ処理をメモリ上の設定で行う。 */
internal class SavedAffiliationChecks(private val prefs: SharedPreferences) {
    var saving by mutableIntStateOf(0)
        private set
    var revision by mutableIntStateOf(0)
        private set

    private fun pending(year: Int) = "saved-affiliation:$year"
    private fun retry(year: Int) = "saved-affiliation-retry:$year"

    suspend fun afterSave(profiles: List<NittcProfileEntity>, save: suspend () -> Boolean): Boolean {
        if (profiles.isEmpty()) return save()
        saving++
        try {
            // Room の通知でダイアログが閉じても、成功した保存と確認要求を切り離さない。
            return withContext(NonCancellable) {
                if (!save()) return@withContext false
                val editor = prefs.edit()
                profiles.forEach { editor.putString(pending(it.academicYear), it.classId).remove(retry(it.academicYear)) }
                editor.apply()
                revision++
                true
            }
        } finally { saving-- }
    }

    fun target(current: SchoolTermRef, profiles: List<NittcProfileEntity>): SktjfUpdateKey? {
        val now = System.currentTimeMillis()
        var waiting: SktjfUpdateKey? = null
        for (year in current.academicYear..current.academicYear + 1) {
            val id = prefs.getString(pending(year), null) ?: continue
            if (profiles.none { it.academicYear == year && it.classId == id }) continue
            val key = SktjfUpdateKey(year, if (year == current.academicYear) current.sktjfCode else "S", id)
            if (retryAt(key) <= now) return key
            waiting = key
        }
        return waiting
    }

    fun retryAt(key: SktjfUpdateKey) = prefs.getLong(retry(key.academicYear), 0L)
    fun retryLater(key: SktjfUpdateKey, deadline: Long) {
        if (prefs.getString(pending(key.academicYear), null) == key.classId) {
            prefs.edit().putLong(retry(key.academicYear), deadline).apply()
            revision++
        }
    }
    fun finish(key: SktjfUpdateKey) {
        if (prefs.getString(pending(key.academicYear), null) == key.classId) {
            prefs.edit().remove(pending(key.academicYear)).remove(retry(key.academicYear)).apply()
            revision++
        }
    }
}

/**
 * 配信の自動確認で、所属が未設定の年度の時間割が見つかったとき。先行配信を検出したことを記録し、
 * その年度をまだ尋ねていなければ true（進路確認を表示する）。
 */
internal fun noteSktjfNeedsAffiliation(prefs: SharedPreferences, year: Int): Boolean {
    val shouldPrompt = !prefs.getBoolean(affiliationPromptedKey(year), false)
    prefs.edit().putBoolean(affiliationReminderKey(year), true).apply()
    return shouldPrompt
}

/** 初期設定で配信時間割の自動入力を断った年度・学期・所属。 */
internal fun sktjfInitialImportDeclinedKey(year: Int, term: String, classId: String) = "initial-declined:$year:$term:$classId"

/** 一度でも自動入力を断った端末では、未適用の配信を確認なしに適用しない。 */
internal const val SKTJF_SILENT_INITIAL_APPLY_DISABLED = "initial-silent-apply-disabled"

internal fun recordSktjfInitialImportDeclined(prefs: SharedPreferences, year: Int, term: String, classId: String): Boolean {
    return prefs.edit().putBoolean(sktjfInitialImportDeclinedKey(year, term, classId), true)
        .putBoolean(SKTJF_SILENT_INITIAL_APPLY_DISABLED, true).commit()
}

@Composable
internal fun rememberUpcomingAffiliationAnnounced(today: LocalDate, preferences: SharedPreferences? = null): Boolean {
    // 指定がなければ通常の記録先（シミュレーション中はその記録）を読む。
    val prefs = preferences ?: rememberSktjfNoticePreferences()
    val key = affiliationReminderKey(academicYearForDate(today) + 1)
    var announced by remember(prefs, key) { mutableStateOf(prefs.getBoolean(key, false)) }
    DisposableEffect(prefs, key) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key) announced = prefs.getBoolean(key, false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return announced
}
