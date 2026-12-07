package jp.linkserver.nittcsc.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import jp.linkserver.nittcsc.BuildConfig
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.NittcYearTransitionEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.logic.NittcAffiliationChange
import jp.linkserver.nittcsc.logic.NittcAffiliationOverview
import jp.linkserver.nittcsc.logic.NittcAffiliationPlanner
import jp.linkserver.nittcsc.logic.NittcAffiliationState
import jp.linkserver.nittcsc.logic.NittcYearSimulationScenario
import jp.linkserver.nittcsc.logic.NittcYearSimulationState
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.logic.nittcYearSimulationAvailable
import jp.linkserver.nittcsc.logic.timetableTermFromSktjfCode
import jp.linkserver.nittcsc.logic.academicYearForDate
import jp.linkserver.nittcsc.sktjf.SktjfUpdateKey
import jp.linkserver.nittcsc.sktjf.SktjfAutomaticCheckResult
import jp.linkserver.nittcsc.sktjf.checkSimulatedSktjfUpdates
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import java.time.LocalDate

/**
 * 年度切り替えシミュレーションのセッション。アプリ全体で1つだけ持ち、プロセス内のメモリだけに置いて保存しない。
 * 実行中は通常の画面が所属・進路の記録・案内の記録・所属の判定に使う日付をこの状態から読み、保存もここへ向ける。
 * 終了するかプロセスが再起動すれば通常状態（シミュレーションなし）へ戻る。
 */
internal object NittcYearSimulationSession {
    var state by mutableStateOf<NittcYearSimulationState?>(null)
        private set
    /** 案内の記録（先行配信の検出・進路確認の表示済み・確認間隔）。実際の設定ファイルには書かない。 */
    var preferences by mutableStateOf(InMemorySharedPreferences())
        private set
    /** シナリオを開始・やり直すたびに変わる。通常の画面に残った一時的な表示（進路確認など）を作り直すために使う。 */
    var runId by mutableIntStateOf(0)
        private set
    /** 配信の自動確認をやり直す要求。日付や配信状況を変えたときに増やす。 */
    var checkRequest by mutableIntStateOf(0)
        private set
    /** 直近の自動確認の結果（文字列リソース）。 */
    var lastCheck by mutableStateOf<Int?>(null)
        private set
    var panelOpen by mutableStateOf(false)
        private set

    /** IntDev版でだけ有効。リリース版では状態が残っていても通常状態として扱う。 */
    val activeState: NittcYearSimulationState?
        get() = state?.takeIf { nittcYearSimulationAvailable(BuildConfig.VERSION_NAME) }

    fun openPanel() { panelOpen = true }
    fun closePanel() { panelOpen = false }

    fun start(scenario: NittcYearSimulationScenario, real: NittcAffiliationOverview) {
        preferences = InMemorySharedPreferences()
        state = scenario.initialState(real)
        lastCheck = null
        runId++
        checkRequest++
    }

    fun update(transform: (NittcYearSimulationState) -> NittcYearSimulationState) {
        val old = state ?: return
        val new = transform(old)
        if (new == old) return
        state = new
        if (new.today != old.today || new.published != old.published) requestCheck()
    }

    /** 確認間隔の記録を消して、通常の自動確認をすぐにやり直させる。 */
    fun requestCheck() {
        if (state == null) return
        val prefs = preferences
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("next:") }.forEach { editor.remove(it) }
        editor.apply()
        checkRequest++
    }

    fun end() {
        state = null
        preferences = InMemorySharedPreferences()
        lastCheck = null
        panelOpen = false
        runId++
    }

    /** 通常の自動確認と同じ判定を、仮想的な配信状況で行う。時間割の取得・適用は起きない。 */
    suspend fun check(year: Int, term: String, semestersEnabled: Boolean, savedTarget: SktjfUpdateKey? = null): SktjfAutomaticCheckResult {
        val current = state ?: return SktjfAutomaticCheckResult.NoUpdate
        val ref = SchoolTermRef(year, timetableTermFromSktjfCode(term) ?: TimetableTerm.FIRST)
        val result = checkSimulatedSktjfUpdates(current, ref, semestersEnabled, savedTarget)
        if (state === current) lastCheck = when (result) {
            is SktjfAutomaticCheckResult.NeedsAffiliation -> R.string.year_simulation_check_needs_affiliation
            is SktjfAutomaticCheckResult.Available -> R.string.year_simulation_check_available
            SktjfAutomaticCheckResult.NoUpdate -> R.string.year_simulation_check_none
            SktjfAutomaticCheckResult.Failed, SktjfAutomaticCheckResult.Stale -> R.string.year_simulation_check_failed
        }
        // 配信済みという確認結果だけを表示し、実際の取り込みは開始しない。
        return if (result is SktjfAutomaticCheckResult.Available) SktjfAutomaticCheckResult.NoUpdate else result
    }

    /** 学校とクラスの設定の保存。通常と同じ判定で、シミュレーション内の状態にだけ反映する。 */
    fun saveAffiliations(expectedMode: UsageModeEntity?, expectedProfiles: Map<Int, NittcProfileEntity?>,
        mode: SchedulerUsageMode, profiles: List<NittcProfileEntity>): Boolean =
        apply { NittcAffiliationPlanner.configuration(it, expectedMode, expectedProfiles, mode, profiles) }

    fun record(year: Int, expectedMode: UsageModeEntity?, expectedProfile: NittcProfileEntity?,
        expectedTransition: NittcYearTransitionEntity?, outcome: NittcYearOutcome): Boolean =
        apply { NittcAffiliationPlanner.record(it, year, expectedMode, expectedProfile, expectedTransition, outcome) }

    fun complete(year: Int, expectedMode: UsageModeEntity?, expectedProfile: NittcProfileEntity?,
        expectedTransition: NittcYearTransitionEntity?, expectedPrevious: NittcProfileEntity?, profile: NittcProfileEntity): Boolean =
        apply { NittcAffiliationPlanner.saveYearAffiliation(it, year, expectedMode, expectedProfile, expectedTransition, expectedPrevious, profile) }

    private fun apply(plan: (NittcAffiliationState) -> NittcAffiliationChange?): Boolean {
        val current = state ?: return false
        val change = plan(current.affiliation) ?: return false
        state = current.applying(change)
        return true
    }
}

/** 通常の画面へ渡す状態。シミュレーション中は所属・利用モード・進路の記録だけを仮想的な値に置き換える。 */
internal fun SchedulerUiState.withYearSimulation(simulation: NittcYearSimulationState?): SchedulerUiState =
    if (simulation == null) this else copy(
        usageMode = simulation.affiliation.mode,
        nittcProfiles = simulation.affiliation.profiles,
        nittcYearTransitions = simulation.affiliation.transitions
    )

/** 通常の画面で使う [SchedulerUiState]。シミュレーション中は仮想的な所属を重ねる。 */
@Composable
internal fun rememberDisplayedUiState(raw: SchedulerUiState): SchedulerUiState {
    val simulation = NittcYearSimulationSession.activeState
    return remember(raw, simulation) { raw.withYearSimulation(simulation) }
}

/**
 * 所属の判定（年度の切り替え・来年度の導線・配信の自動確認）に使う日付。シミュレーション中は仮想的な日付。
 * 時間割・課題・通知などの日付には使わない（仮想的な日付で実データを作らないため）。
 */
@Composable
internal fun rememberAffiliationDate(): LocalDate {
    val real = rememberCurrentDate()
    return NittcYearSimulationSession.activeState?.today ?: real
}

/** 案内の記録先。シミュレーション中は実際の設定ファイルではなくメモリ上の記録を使う。 */
@Composable
internal fun rememberSktjfNoticePreferences(): SharedPreferences {
    val context = LocalContext.current
    val simulated = NittcYearSimulationSession.preferences.takeIf { NittcYearSimulationSession.activeState != null }
    return remember(context, simulated) {
        simulated ?: context.getSharedPreferences(SKTJF_UPDATE_NOTICE_PREFERENCES, Context.MODE_PRIVATE)
    }
}

/** 所属・進路の保存先。シミュレーション中は実際のDBではなくセッションへ保存する。 */
internal class NittcAffiliationActions(
    val save: suspend (UsageModeEntity?, Map<Int, NittcProfileEntity?>, SchedulerUsageMode, List<NittcProfileEntity>) -> Boolean,
    val record: suspend (Int, UsageModeEntity?, NittcProfileEntity?, NittcYearTransitionEntity?, NittcYearOutcome) -> Boolean,
    val complete: suspend (Int, UsageModeEntity?, NittcProfileEntity?, NittcYearTransitionEntity?, NittcProfileEntity?, NittcProfileEntity) -> Boolean
)

@Composable
internal fun rememberNittcAffiliationActions(viewModel: SchedulerViewModel, checks: SavedAffiliationChecks): NittcAffiliationActions {
    val simulating = NittcYearSimulationSession.activeState != null
    val year = academicYearForDate(rememberAffiliationDate())
    return remember(viewModel, simulating, checks, year) {
        val session = NittcYearSimulationSession
        val storage = if (simulating) NittcAffiliationActions(session::saveAffiliations, session::record, session::complete)
            else NittcAffiliationActions(viewModel::saveNittcAffiliations, viewModel::recordNittcYearOutcome, viewModel::saveNittcYearAffiliation)
        NittcAffiliationActions(save = { expectedMode, expectedProfiles, mode, profiles ->
            val targets = profiles.filter { it.academicYear == year + 1 ||
                (it.academicYear == year && expectedMode?.mode == SchedulerUsageMode.NITTC.name && expectedProfiles[it.academicYear] == null) }
            checks.afterSave(targets) { storage.save(expectedMode, expectedProfiles, mode, profiles) }
        }, record = storage.record, complete = { targetYear, mode, stored, transition, previous, profile ->
            checks.afterSave(listOf(profile)) { storage.complete(targetYear, mode, stored, transition, previous, profile) }
        })
    }
}
