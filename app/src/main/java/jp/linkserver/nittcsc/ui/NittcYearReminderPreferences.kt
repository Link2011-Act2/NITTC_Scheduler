package jp.linkserver.nittcsc.ui

import android.content.SharedPreferences
import androidx.compose.runtime.*
import jp.linkserver.nittcsc.logic.academicYearForDate
import java.time.LocalDate

internal const val SKTJF_UPDATE_NOTICE_PREFERENCES = "sktjf_update_notices"
internal fun affiliationReminderKey(year: Int) = "affiliation-required:$year"
internal fun affiliationPromptedKey(year: Int) = "affiliation-prompted:$year"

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

internal fun recordSktjfInitialImportDeclined(prefs: SharedPreferences, year: Int, term: String, classId: String) {
    prefs.edit().putBoolean(sktjfInitialImportDeclinedKey(year, term, classId), true)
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
