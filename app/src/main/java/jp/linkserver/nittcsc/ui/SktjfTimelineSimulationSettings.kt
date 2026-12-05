package jp.linkserver.nittcsc.ui

import android.content.Context
import androidx.core.content.edit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.BuildConfig
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.SktjfTimelineSimulation
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.ui.components.AppIconButton
import jp.linkserver.nittcsc.update.isIntDevBuild

// 開発者向けの学期タイムライン検証用設定。DB・JSONバックアップ・端末間同期には含めない専用の保存領域に置く。
private const val SIMULATION_PREFS = "sktjf_timeline_simulation"
private const val KEY_ENABLED = "enabled"
private const val KEY_YEAR = "current_year"
private const val KEY_TERM = "current_term"
private const val KEY_PUBLISHED = "published"
private const val KEY_FIRST_YEAR = "first_year"
private const val KEY_LAST_YEAR = "last_year"

/** 開発者向けビルドか。シミュレーションはこのときだけ読み込み、反映する。 */
internal fun isSktjfSimulationAvailable(): Boolean = isIntDevBuild(BuildConfig.VERSION_NAME)

private data class SimulationDraft(val value: SktjfTimelineSimulation, val firstYear: Int, val lastYear: Int)

private fun readDraft(context: Context): SimulationDraft {
    val prefs = context.getSharedPreferences(SIMULATION_PREFS, Context.MODE_PRIVATE)
    val year = prefs.getInt(KEY_YEAR, 2026).coerceIn(1900, 9997)
    val value = SktjfTimelineSimulation(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        currentYear = year,
        currentTerm = if (prefs.getString(KEY_TERM, "F") == "S") TimetableTerm.FIRST else TimetableTerm.SECOND,
        published = SktjfTimelineSimulation.decodePublished(prefs.getString(KEY_PUBLISHED, null))
    )
    val years = value.published.map { it.academicYear } + year
    val first = prefs.getInt(KEY_FIRST_YEAR, years.min()).coerceAtMost(years.min())
    val last = prefs.getInt(KEY_LAST_YEAR, years.max() + 1).coerceAtLeast(years.max())
    return SimulationDraft(value, first, last)
}

private fun writeDraft(context: Context, draft: SimulationDraft) {
    context.getSharedPreferences(SIMULATION_PREFS, Context.MODE_PRIVATE).edit {
        putBoolean(KEY_ENABLED, draft.value.enabled)
        putInt(KEY_YEAR, draft.value.currentYear)
        putString(KEY_TERM, if (draft.value.currentTerm == TimetableTerm.FIRST) "S" else "F")
        putString(KEY_PUBLISHED, SktjfTimelineSimulation.encodePublished(draft.value.published))
        putInt(KEY_FIRST_YEAR, draft.firstYear)
        putInt(KEY_LAST_YEAR, draft.lastYear)
    }
}

/** 手動取り込みの学期選択で使うシミュレーション設定。開発者向けビルド以外では常に null。 */
@Composable
internal fun rememberSktjfTimelineSimulation(): SktjfTimelineSimulation? {
    val context = LocalContext.current
    return remember(context) { if (isSktjfSimulationAvailable()) readDraft(context).value else null }
}

private fun s(year: Int) = SchoolTermRef(year, TimetableTerm.FIRST)
private fun f(year: Int) = SchoolTermRef(year, TimetableTerm.SECOND)
private fun years(first: Int, last: Int) = (first..last).flatMap { listOf(s(it), f(it)) }.toSet()

/** よく使う検証状況。仮想的な現在と配信状況をまとめて置き換える。 */
private enum class SimulationPreset(val label: Int, val current: SchoolTermRef, val published: Set<SchoolTermRef>) {
    ADVANCE(R.string.sktjf_simulation_preset_advance, f(2026), years(2024, 2026) + s(2027)),
    SINGLE(R.string.sktjf_simulation_preset_single, f(2026), setOf(f(2026))),
    NONE(R.string.sktjf_simulation_preset_none, f(2026), emptySet()),
    GAPS(R.string.sktjf_simulation_preset_gaps, f(2026), years(2021, 2026) - years(2023, 2023) - f(2025)),
    LONG(R.string.sktjf_simulation_preset_long, f(2026), years(2015, 2026)),
    BOTH_ENDS(R.string.sktjf_simulation_preset_both_ends, s(2020), years(2014, 2026))
}

/** 開発者設定から開く、学期タイムラインのシミュレーション設定。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SktjfTimelineSimulationDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf(readDraft(context)) }
    fun update(next: SimulationDraft) {
        val years = next.value.published.map { it.academicYear } + next.value.currentYear
        val fixed = next.copy(firstYear = minOf(next.firstYear, years.min()), lastYear = maxOf(next.lastYear, years.max()))
        draft = fixed
        writeDraft(context, fixed)
    }
    val value = draft.value
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sktjf_simulation_title)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.sktjf_simulation_enabled), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.sktjf_simulation_enabled_description), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(value.enabled, { update(draft.copy(value = value.copy(enabled = it))) })
                }
                HorizontalDivider()
                Text(stringResource(R.string.sktjf_simulation_presets), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SimulationPreset.entries.forEach { preset ->
                        AssistChip(onClick = {
                            val all = preset.published.map { it.academicYear } + preset.current.academicYear
                            update(SimulationDraft(value.copy(currentYear = preset.current.academicYear,
                                currentTerm = preset.current.term, published = preset.published), all.min(), all.max() + 1))
                        }, label = { Text(stringResource(preset.label)) })
                    }
                }
                HorizontalDivider()
                Text(stringResource(R.string.sktjf_simulation_current), style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIconButton(onClick = { update(draft.copy(value = value.copy(currentYear = (value.currentYear - 1).coerceAtLeast(1900)))) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.cd_previous_year))
                    }
                    Text(stringResource(R.string.sktjf_simulation_year_value, value.currentYear), style = MaterialTheme.typography.titleMedium)
                    AppIconButton(onClick = { update(draft.copy(value = value.copy(currentYear = (value.currentYear + 1).coerceAtMost(9997)))) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.cd_next_year))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(TimetableTerm.FIRST to R.string.sktjf_first_term, TimetableTerm.SECOND to R.string.sktjf_second_term).forEach { (term, label) ->
                        FilterChip(selected = value.currentTerm == term, onClick = { update(draft.copy(value = value.copy(currentTerm = term))) },
                            label = { Text(stringResource(label)) })
                    }
                }
                HorizontalDivider()
                Text(stringResource(R.string.sktjf_simulation_published), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { update(draft.copy(firstYear = (draft.firstYear - 1).coerceAtLeast(1900))) }) {
                    Text(stringResource(R.string.sktjf_simulation_add_older))
                }
                // 年度ごとに前期・後期をまとめ、欠落も個別に作れるようにする。
                for (year in draft.firstYear..draft.lastYear) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.sktjf_simulation_year_value, year), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge)
                        listOf(s(year) to R.string.sktjf_first_term, f(year) to R.string.sktjf_second_term).forEach { (term, label) ->
                            val checked = term in value.published
                            FilterChip(selected = checked, onClick = {
                                update(draft.copy(value = value.copy(published = if (checked) value.published - term else value.published + term)))
                            }, label = { Text(stringResource(label)) })
                        }
                    }
                }
                TextButton(onClick = { update(draft.copy(lastYear = (draft.lastYear + 1).coerceAtMost(9997))) }) {
                    Text(stringResource(R.string.sktjf_simulation_add_newer))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.sktjf_simulation_done)) } }
    )
}
