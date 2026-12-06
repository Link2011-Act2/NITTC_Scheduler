package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.SettingsEntity
import jp.linkserver.nittcsc.logic.NittcAffiliationPlanner
import jp.linkserver.nittcsc.logic.NittcYearSimulationScenario
import jp.linkserver.nittcsc.logic.NittcYearSimulationState
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.logic.academicYearForDate
import jp.linkserver.nittcsc.logic.currentSchoolTerm
import jp.linkserver.nittcsc.logic.missingNittcAffiliation
import jp.linkserver.nittcsc.logic.nittcYearOfferStillNeeded
import jp.linkserver.nittcsc.logic.nittcYearSimulationJumpDates
import jp.linkserver.nittcsc.sktjf.SktjfAutomaticCheckResult
import jp.linkserver.nittcsc.sktjf.checkSimulatedSktjfUpdates
import jp.linkserver.nittcsc.sktjf.sktjfAutomaticCheckRelevant
import kotlinx.coroutines.CancellationException

/**
 * 年度切り替えシミュレーションのセッション。プロセス内のメモリだけに置き、保存しない。
 * 画面を閉じるかプロセスが再起動すれば通常状態（シミュレーションなし）へ戻る。
 */
internal object NittcYearSimulationSession {
    var state by mutableStateOf<NittcYearSimulationState?>(null)
        private set
    /** 案内の記録（先行配信の検出・進路確認の表示済み）。実際の設定ファイルには書かない。 */
    var preferences by mutableStateOf(InMemorySharedPreferences())
        private set

    fun start(scenario: NittcYearSimulationScenario) {
        preferences = InMemorySharedPreferences()
        state = scenario.initialState()
    }

    fun update(transform: (NittcYearSimulationState) -> NittcYearSimulationState) {
        state = state?.let(transform)
    }

    fun end() {
        state = null
        preferences = InMemorySharedPreferences()
    }
}

/**
 * 開発者設定から開く年度切り替えシミュレーション。仮想的な日付・所属・進路の記録・配信状況を用意し、
 * 通常と同じ判定と同じ進路確認・所属設定の画面を通して動かす。保存はすべてシミュレーション内の状態にだけ反映する。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun NittcYearTransitionSimulationScreen(settings: SettingsEntity?, onExit: () -> Unit) {
    val session = NittcYearSimulationSession
    fun exit() { session.end(); onExit() }
    Dialog(onDismissRequest = ::exit, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Scaffold(topBar = {
                TopAppBar(title = { Text(stringResource(R.string.year_simulation_title)) }, navigationIcon = {
                    jp.linkserver.nittcsc.ui.components.AppIconButton(onClick = ::exit) {
                        Icon(Icons.Filled.Close, stringResource(R.string.year_simulation_exit))
                    }
                })
            }) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.year_simulation_banner), Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                    Text(stringResource(R.string.year_simulation_scenarios), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NittcYearSimulationScenario.entries.forEach { scenario ->
                            FilterChip(selected = session.state?.scenario == scenario, onClick = { session.start(scenario) },
                                label = { Text(stringResource(scenario.label)) })
                        }
                    }
                    val state = session.state
                    if (state == null) {
                        Text(stringResource(R.string.year_simulation_choose), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { session.start(state.scenario) }) { Text(stringResource(R.string.year_simulation_restart)) }
                            OutlinedButton(onClick = { session.end() }) { Text(stringResource(R.string.year_simulation_reset)) }
                        }
                        HorizontalDivider()
                        SimulationControls(state, settings)
                    }
                    Button(onClick = ::exit, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.year_simulation_exit)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimulationControls(state: NittcYearSimulationState, settings: SettingsEntity?) {
    val session = NittcYearSimulationSession
    val prefs = session.preferences
    val today = state.today
    val affiliation = state.affiliation
    val year = academicYearForDate(today)
    val announced = rememberUpcomingAffiliationAnnounced(today, prefs)
    // 通常の時間割画面と同じ判定で、所属の案内を出すかを決める。
    val missing = missingNittcAffiliation(state.usageMode, affiliation.profiles, today, announced, affiliation.transitions)
    var showAffiliationSettings by remember { mutableStateOf(false) }
    var showConfiguration by remember { mutableStateOf(false) }
    var yearOffer by remember(state.scenario, prefs) { mutableStateOf<Int?>(null) }
    var lastResult by remember(state.scenario, prefs) { mutableStateOf<Int?>(null) }
    var checkRequest by remember { mutableIntStateOf(0) }

    // 通常のアプリ復帰時と同じく、状態が変わるたびに配信の自動確認を行う。配信は仮想的な一覧だけを見る。
    LaunchedEffect(state, prefs, checkRequest, yearOffer, showAffiliationSettings, showConfiguration) {
        if (yearOffer != null || showAffiliationSettings || showConfiguration) return@LaunchedEffect
        val current = currentSchoolTerm(settings, today)
        if (!sktjfAutomaticCheckRelevant(affiliation.profiles, current.academicYear)) {
            lastResult = R.string.year_simulation_check_skipped; return@LaunchedEffect
        }
        val result = try { checkSimulatedSktjfUpdates(state, current, settings?.enableSemesterTimetables != false) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { SktjfAutomaticCheckResult.Failed }
        lastResult = when (result) {
            is SktjfAutomaticCheckResult.NeedsAffiliation -> {
                if (noteSktjfNeedsAffiliation(prefs, result.year)) yearOffer = result.year
                R.string.year_simulation_check_needs_affiliation
            }
            is SktjfAutomaticCheckResult.Available -> R.string.year_simulation_check_available
            SktjfAutomaticCheckResult.NoUpdate -> R.string.year_simulation_check_none
            SktjfAutomaticCheckResult.Failed, SktjfAutomaticCheckResult.Stale -> R.string.year_simulation_check_failed
        }
    }

    val record: suspend (Int, jp.linkserver.nittcsc.data.UsageModeEntity?, jp.linkserver.nittcsc.data.NittcProfileEntity?,
        jp.linkserver.nittcsc.data.NittcYearTransitionEntity?, NittcYearOutcome) -> Boolean = { target, mode, profile, transition, outcome ->
        val change = NittcAffiliationPlanner.record(session.state?.affiliation ?: affiliation, target, mode, profile, transition, outcome)
        session.update { it.applying(change) }
        change != null
    }
    val complete: suspend (Int, jp.linkserver.nittcsc.data.UsageModeEntity?, jp.linkserver.nittcsc.data.NittcProfileEntity?,
        jp.linkserver.nittcsc.data.NittcYearTransitionEntity?, NittcYearOutcome, jp.linkserver.nittcsc.data.NittcProfileEntity) -> Boolean =
        { target, mode, profile, transition, outcome, saved ->
            val change = NittcAffiliationPlanner.complete(session.state?.affiliation ?: affiliation, target, mode, profile, transition, outcome, saved)
            session.update { it.applying(change) }
            change != null
        }

    Text(stringResource(R.string.year_simulation_date), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.year_simulation_date_value, today.year, today.monthValue, today.dayOfMonth, year),
        style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(onClick = { session.update { it.withDate(today.minusDays(1)) } }, label = { Text(stringResource(R.string.year_simulation_previous_day)) })
        AssistChip(onClick = { session.update { it.withDate(today.plusDays(1)) } }, label = { Text(stringResource(R.string.year_simulation_next_day)) })
        nittcYearSimulationJumpDates().forEach { date ->
            AssistChip(onClick = { session.update { it.withDate(date) } },
                label = { Text(stringResource(R.string.year_simulation_jump, date.monthValue, date.dayOfMonth)) })
        }
    }
    Text(stringResource(R.string.year_simulation_published), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(SchoolTermRef(year, TimetableTerm.FIRST), SchoolTermRef(year, TimetableTerm.SECOND),
            SchoolTermRef(year + 1, TimetableTerm.FIRST)).forEach { term ->
            FilterChip(selected = term in state.published, onClick = { session.update { it.togglePublished(term) } },
                label = { Text(stringResource(R.string.year_simulation_term,
                    term.academicYear, stringResource(if (term.term == TimetableTerm.FIRST) R.string.sktjf_first_term else R.string.sktjf_second_term))) })
        }
    }
    HorizontalDivider()
    Text(stringResource(R.string.year_simulation_home), style = MaterialTheme.typography.titleSmall)
    if (missing != null) NittcAffiliationReminder(missing) { showAffiliationSettings = true }
    else Text(stringResource(R.string.year_simulation_no_reminder), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { checkRequest++ }) { Text(stringResource(R.string.year_simulation_run_check)) }
        OutlinedButton(onClick = { showConfiguration = true }) { Text(stringResource(R.string.nittc_settings_title)) }
    }
    lastResult?.let { Text(stringResource(R.string.year_simulation_last_check, stringResource(it)), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant) }
    HorizontalDivider()
    Text(stringResource(R.string.year_simulation_state), style = MaterialTheme.typography.titleSmall)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        affiliation.profiles.sortedBy { it.academicYear }.forEach { profile ->
            Text(stringResource(R.string.year_simulation_profile, profile.academicYear, profile.classId))
        }
        affiliation.transitions.sortedBy { it.academicYear }.forEach { transition ->
            Text(stringResource(R.string.year_simulation_transition, transition.academicYear, stringResource(outcomeLabel(transition.outcome))))
        }
        Text(stringResource(if (announced) R.string.year_simulation_announced else R.string.year_simulation_not_announced, year + 1),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    // 以下は通常の画面と同じ部品。保存先だけをシミュレーション内の状態にする。
    if (showAffiliationSettings && missing != null) {
        NittcYearTransitionDialog(missing, affiliation.mode, affiliation.profiles, affiliation.transitions, record, complete,
            { showAffiliationSettings = false })
    }
    yearOffer?.takeIf { nittcYearOfferStillNeeded(it, affiliation.mode?.mode, affiliation.profiles, affiliation.transitions) }?.let { target ->
        NittcYearTransitionDialog(target, affiliation.mode, affiliation.profiles, affiliation.transitions, record, complete, {
            prefs.edit().putBoolean(affiliationPromptedKey(target), true).apply()
            yearOffer = null
        }, announced = true)
    }
    LaunchedEffect(yearOffer, affiliation) {
        if (yearOffer?.let { nittcYearOfferStillNeeded(it, affiliation.mode?.mode, affiliation.profiles, affiliation.transitions) } == false) yearOffer = null
    }
    LaunchedEffect(missing) { if (missing == null) showAffiliationSettings = false }
    if (showConfiguration) {
        NittcConfigurationDialog(affiliation.mode, affiliation.profiles, today, onSave = { expectedMode, expectedProfiles, mode, profiles ->
            val change = NittcAffiliationPlanner.configuration(session.state?.affiliation ?: affiliation, expectedMode, expectedProfiles, mode, profiles)
            session.update { it.applying(change) }
            change != null
        }, onDismiss = { showConfiguration = false }, nextYearAnnounced = announced)
    }
}

private val NittcYearSimulationScenario.label: Int get() = when (this) {
    NittcYearSimulationScenario.ADVANCE_RELEASE -> R.string.year_simulation_scenario_advance
    NittcYearSimulationScenario.NEW_YEAR_UNSET -> R.string.year_simulation_scenario_unset
    NittcYearSimulationScenario.NEW_YEAR_SET -> R.string.year_simulation_scenario_set
    NittcYearSimulationScenario.NEXT_YEAR_PRESET -> R.string.year_simulation_scenario_preset
    NittcYearSimulationScenario.GRADUATED -> R.string.year_simulation_scenario_graduated
    NittcYearSimulationScenario.DEFERRED -> R.string.year_simulation_scenario_deferred
}

private fun outcomeLabel(outcome: String): Int = when (runCatching { NittcYearOutcome.valueOf(outcome) }.getOrNull()) {
    NittcYearOutcome.PROMOTED -> R.string.nittc_year_promoted
    NittcYearOutcome.REPEATED -> R.string.nittc_year_repeated
    NittcYearOutcome.TRANSFERRED -> R.string.nittc_year_transferred
    NittcYearOutcome.ADVANCED -> R.string.nittc_year_advanced
    NittcYearOutcome.GRADUATED -> R.string.nittc_year_graduated
    NittcYearOutcome.DEFERRED, null -> R.string.nittc_year_deferred
}
