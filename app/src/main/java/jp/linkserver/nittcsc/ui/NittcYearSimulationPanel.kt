package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import jp.linkserver.nittcsc.BuildConfig
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.logic.NittcAffiliationOverview
import jp.linkserver.nittcsc.logic.NittcYearSimulationScenario
import jp.linkserver.nittcsc.logic.NittcYearSimulationState
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.logic.academicYearForDate
import jp.linkserver.nittcsc.logic.missingNittcAffiliation
import jp.linkserver.nittcsc.logic.nittcAffiliationOverview
import jp.linkserver.nittcsc.logic.nittcYearSimulationAvailable
import jp.linkserver.nittcsc.logic.nittcYearSimulationJumpDates
import jp.linkserver.nittcsc.sktjf.sktjfAutomaticCheckRelevant

/**
 * 通常のアプリ画面を囲む枠。年度切り替えシミュレーション中は上端に仮想的な日付と操作を常に表示し、
 * どの画面からでも条件の変更や終了ができるようにする。アプリ本体の構成はシミュレーションの有無で変えない。
 */
@Composable
internal fun NittcYearSimulationFrame(simulation: NittcYearSimulationState?, realProfiles: List<NittcProfileEntity>,
    content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (simulation != null) NittcYearSimulationBar(simulation)
        Box(Modifier.weight(1f).fillMaxWidth()
            .then(if (simulation != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) {
            content()
        }
    }
    val session = NittcYearSimulationSession
    if (session.panelOpen && nittcYearSimulationAvailable(BuildConfig.VERSION_NAME)) {
        val today = rememberCurrentDate()
        val real = remember(today, realProfiles) { nittcAffiliationOverview(realProfiles, today) }
        NittcYearSimulationPanel(real)
    }
}

@Composable
private fun NittcYearSimulationBar(simulation: NittcYearSimulationState) {
    val today = simulation.today
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(stringResource(R.string.year_simulation_bar), style = MaterialTheme.typography.labelMedium)
                Text(stringResource(R.string.year_simulation_date_value, today.year, today.monthValue, today.dayOfMonth, academicYearForDate(today)),
                    style = MaterialTheme.typography.titleSmall)
            }
            // 帯の色の上でも読めるよう、ボタンも帯の文字色にそろえる。
            val buttonColors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer)
            TextButton(onClick = NittcYearSimulationSession::openPanel, colors = buttonColors) { Text(stringResource(R.string.year_simulation_operate)) }
            TextButton(onClick = NittcYearSimulationSession::end, colors = buttonColors) { Text(stringResource(R.string.year_simulation_end)) }
        }
    }
}

/**
 * 開発者設定とシミュレーション中の上端の表示から開く操作パネル。シナリオ・仮想的な日付・配信状況を変え、
 * 実際の操作は通常のアプリ画面で行う。保存はすべてシミュレーション内の状態にだけ反映する。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NittcYearSimulationPanel(real: NittcAffiliationOverview) {
    val session = NittcYearSimulationSession
    Dialog(onDismissRequest = session::closePanel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Scaffold(topBar = {
                TopAppBar(title = { Text(stringResource(R.string.year_simulation_title)) }, navigationIcon = {
                    jp.linkserver.nittcsc.ui.components.AppIconButton(onClick = session::closePanel) {
                        Icon(Icons.Filled.Close, stringResource(R.string.year_simulation_back_to_app))
                    }
                })
            }) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.year_simulation_banner), Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                    SectionTitle(R.string.year_simulation_scenarios)
                    if (real.current == null) Text(stringResource(R.string.year_simulation_missing_current, real.currentYear))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NittcYearSimulationScenario.entries.forEach { scenario ->
                            // 選ぶと開始（やり直し）し、通常のアプリ画面へ戻る。
                            FilterChip(selected = session.state?.scenario == scenario, onClick = { session.start(scenario, real); session.closePanel() },
                                label = { Text(stringResource(scenario.label)) })
                        }
                    }
                    val state = session.state
                    if (state == null) {
                        Text(stringResource(R.string.year_simulation_choose), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        OutlinedButton(onClick = { session.start(state.scenario, real); session.closePanel() }) {
                            Text(stringResource(R.string.year_simulation_restart))
                        }
                        HorizontalDivider()
                        SimulationControls(state)
                    }
                    HorizontalDivider()
                    Button(onClick = session::closePanel, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.year_simulation_back_to_app)) }
                    if (state != null) OutlinedButton(onClick = session::end, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.year_simulation_exit))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimulationControls(state: NittcYearSimulationState) {
    val session = NittcYearSimulationSession
    val today = state.today
    val affiliation = state.affiliation
    val year = academicYearForDate(today)
    val announced = rememberUpcomingAffiliationAnnounced(today, session.preferences)
    // 通常の時間割画面と同じ判定で、所属の案内が出るかを示す。
    val missing = missingNittcAffiliation(state.usageMode, affiliation.profiles, today, announced, affiliation.transitions)

    SectionTitle(R.string.year_simulation_date)
    Text(stringResource(R.string.year_simulation_date_value, today.year, today.monthValue, today.dayOfMonth, year),
        style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(onClick = { session.update { it.withDate(today.minusDays(1)) } }, label = { Text(stringResource(R.string.year_simulation_previous_day)) })
        AssistChip(onClick = { session.update { it.withDate(today.plusDays(1)) } }, label = { Text(stringResource(R.string.year_simulation_next_day)) })
        nittcYearSimulationJumpDates(state.baseYear).forEach { date ->
            AssistChip(onClick = { session.update { it.withDate(date) } },
                label = { Text(stringResource(R.string.year_simulation_jump, date.monthValue, date.dayOfMonth)) })
        }
    }
    SectionTitle(R.string.year_simulation_published)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(SchoolTermRef(year, TimetableTerm.FIRST), SchoolTermRef(year, TimetableTerm.SECOND),
            SchoolTermRef(year + 1, TimetableTerm.FIRST)).forEach { term ->
            FilterChip(selected = term in state.published, onClick = { session.update { it.togglePublished(term) } },
                label = { Text(stringResource(R.string.year_simulation_term,
                    term.academicYear, stringResource(if (term.term == TimetableTerm.FIRST) R.string.sktjf_first_term else R.string.sktjf_second_term))) })
        }
    }
    HorizontalDivider()
    SectionTitle(R.string.year_simulation_home)
    Text(if (missing != null) stringResource(R.string.year_simulation_reminder_shown, missing) else stringResource(R.string.year_simulation_no_reminder))
    OutlinedButton(onClick = { session.requestCheck(); session.closePanel() }) { Text(stringResource(R.string.year_simulation_run_check)) }
    val lastCheck = if (!sktjfAutomaticCheckRelevant(affiliation.profiles, year)) R.string.year_simulation_check_skipped else session.lastCheck
    lastCheck?.let { Text(stringResource(R.string.year_simulation_last_check, stringResource(it)), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant) }
    HorizontalDivider()
    SectionTitle(R.string.year_simulation_state)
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
