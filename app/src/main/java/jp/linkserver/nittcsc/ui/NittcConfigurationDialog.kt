package jp.linkserver.nittcsc.ui

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.logic.NittcAffiliationDraft
import jp.linkserver.nittcsc.logic.changedNittcProfiles
import jp.linkserver.nittcsc.logic.nextYearAffiliationAvailable
import jp.linkserver.nittcsc.logic.nittcAffiliationOverview
import jp.linkserver.nittcsc.logic.pastAffiliationYearChoices
import jp.linkserver.nittcsc.ui.components.AffiliationPickerCollapseState
import jp.linkserver.nittcsc.ui.components.NittcAffiliationPicker
import jp.linkserver.nittcsc.ui.components.collapseAffiliationPickersOnOutsideTap
import jp.linkserver.nittcsc.ui.components.rememberAffiliationPickerCollapseState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

/** 学校と所属の設定内の画面。[depth] が小さいほど左（過去）、大きいほど右（来年度）。 */
private sealed class ConfigPage(val depth: Int) {
    data object Main : ConfigPage(0)
    data object PastList : ConfigPage(-1)
    /** [year] が null なら追加。 */
    data class PastEdit(val year: Int?) : ConfigPage(-2)
    data object Next : ConfigPage(1)
}

/**
 * 学校と所属の設定。普段は年度を意識しないよう、現在の所属を中心に、過去のクラスと来年度の所属を別の画面で扱う。
 * 年度は [today] から決め、データは年度別の所属のまま現在の年度との関係で分類する。
 * 各画面の編集は保存を押すまで保留し、変更のあった年度だけを [onSave] でまとめて保存する。
 * [onSave] には画面を開いた時点の各年度の所属（競合確認用）と、保存する所属を渡す。
 */
@Composable
internal fun NittcConfigurationDialog(
    mode: UsageModeEntity?, profiles: List<NittcProfileEntity>, today: LocalDate,
    onSave: suspend (UsageModeEntity?, Map<Int, NittcProfileEntity?>, SchedulerUsageMode, List<NittcProfileEntity>) -> Boolean,
    onDismiss: () -> Unit,
    required: Boolean = false,
    nextYearAnnounced: Boolean = false
) {
    val expectedMode = remember { mode }
    val stored = remember { profiles }
    val overview = remember { nittcAffiliationOverview(stored, today) }
    val currentYear = overview.currentYear
    // 1月1日より前で先行配信もなければ、来年度の導線そのものを出さない。
    val nextAvailable = remember(nextYearAnnounced) { nextYearAffiliationAvailable(today, nextYearAnnounced, stored) }
    val nextYear = overview.nextYear?.takeIf { nextAvailable }
    var selection by remember { mutableStateOf(mode?.mode?.let { name -> SchedulerUsageMode.entries.firstOrNull { it.name == name } }) }
    var drafts by remember { mutableStateOf(mapOf(currentYear to NittcAffiliationDraft.of(overview.current))) }
    var page by remember { mutableStateOf<ConfigPage>(ConfigPage.Main) }
    // 過去のクラスと来年度の画面で編集中の内容。完了で drafts へ移す。
    var editing by remember { mutableStateOf(NittcAffiliationDraft()) }
    var editingYear by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val current = drafts.getValue(currentYear)
    // 現在の所属が未設定でも、すでに鶴岡高専で利用中なら過去・来年度だけを保存できる（卒業・保留中など）。
    val canSave = !saving && selection != null && (selection == SchedulerUsageMode.GENERIC || current.complete ||
        expectedMode?.mode == SchedulerUsageMode.NITTC.name)
    val pickerCollapse = rememberAffiliationPickerCollapseState()
    fun draftFor(year: Int) = drafts[year] ?: NittcAffiliationDraft.of(stored.singleOrNull { it.academicYear == year })
    fun open(target: ConfigPage) {
        when (target) {
            is ConfigPage.PastEdit -> { editingYear = target.year; editing = target.year?.let(::draftFor) ?: NittcAffiliationDraft() }
            ConfigPage.Next -> { editingYear = nextYear; editing = nextYear?.let(::draftFor) ?: NittcAffiliationDraft() }
            else -> Unit
        }
        page = target
    }
    fun back() {
        page = when (page) { is ConfigPage.PastEdit -> ConfigPage.PastList; else -> ConfigPage.Main }
    }
    fun dismissFromMain() { if (!saving && !required && page == ConfigPage.Main) onDismiss() }
    fun save() {
        val selectedMode = selection ?: return
        val changed = if (selectedMode == SchedulerUsageMode.NITTC) changedNittcProfiles(drafts, stored) else emptyList()
        val expectedProfiles = changed.associate { profile -> profile.academicYear to stored.singleOrNull { it.academicYear == profile.academicYear } }
        saving = true; error = false
        scope.launch {
            try { if (onSave(expectedMode, expectedProfiles, selectedMode, changed)) onDismiss() else error = true }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error = true }
            finally { saving = false }
        }
    }
    val pastYears = (stored.map { it.academicYear } + drafts.keys).filter { it < currentYear }.toSet()

    // AlertDialogは内容に合わせてウィンドウ自体の大きさが変わるため、ページの切り替えでウィンドウの再配置が
    // 遅れて段階的に伸び縮みし、最後にサイズが跳ねる。ウィンドウは画面全体で固定し、その中のカードだけを動かす。
    Dialog(onDismissRequest = ::dismissFromMain,
        properties = DialogProperties(dismissOnBackPress = !required, dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        // サブページでは、システムの戻る操作で前のページへ戻る。
        BackHandler(enabled = page != ConfigPage.Main && !saving) { back() }
        Box(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 24.dp), contentAlignment = Alignment.Center) {
            // カードの外側を押したときだけ閉じる（兄弟要素なので、カード内の操作はここへ届かない）。
            Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null, onClick = ::dismissFromMain))
            Surface(shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
                modifier = Modifier.widthIn(min = 280.dp, max = 560.dp).collapseAffiliationPickersOnOutsideTap(pickerCollapse)) {
                val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
                val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
                val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                // タイトル・本文・ボタンをまとめて1ページとして切り替える。高さの変化は跳ね返らないばねで補間する。
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        if (reducedMotion) (EnterTransition.None togetherWith ExitTransition.None) using SizeTransform { _, _ -> snap() }
                        else {
                            // 「← 過去のクラス」は左から、「来年度 →」は右から入る。戻るときは逆向き。
                            val toRight = targetState.depth > initialState.depth
                            ((slideInHorizontally(spatial) { if (toRight) it / 4 else -it / 4 } + fadeIn(effects)) togetherWith
                                (slideOutHorizontally(spatial) { if (toRight) -it / 4 else it / 4 } + fadeOut(effects))) using
                                SizeTransform { _, _ -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow) }
                        }
                    },
                    contentKey = { it::class },
                    label = "nittc-configuration-page"
                ) { shown ->
                    ConfigPageLayout(
                        title = when (shown) {
                            ConfigPage.Main -> stringResource(R.string.nittc_settings_title)
                            ConfigPage.PastList -> stringResource(R.string.nittc_past_classes)
                            is ConfigPage.PastEdit -> if (shown.year == null) stringResource(R.string.nittc_past_class_add)
                                else stringResource(R.string.nittc_past_class_edit)
                            ConfigPage.Next -> stringResource(R.string.nittc_next_year_affiliation)
                        },
                        buttons = {
                            if (shown == ConfigPage.Main) {
                                if (!required) TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.nittc_cancel)) }
                                TextButton(enabled = canSave, onClick = ::save) { Text(stringResource(R.string.nittc_save)) }
                            } else {
                                TextButton(enabled = !saving, onClick = ::back) { Text(stringResource(R.string.nittc_back)) }
                                if (shown is ConfigPage.PastEdit || shown == ConfigPage.Next) {
                                    val year = editingYear
                                    val valid = year != null && editing.complete && (shown == ConfigPage.Next || year < currentYear)
                                    TextButton(enabled = valid && !saving, onClick = {
                                        drafts = drafts + (year!! to editing)
                                        back()
                                    }) { Text(stringResource(R.string.nittc_done)) }
                                }
                            }
                        }
                    ) {
                        when (shown) {
                            ConfigPage.Main -> {
                                OptionMenu(stringResource(R.string.nittc_mode_label), selection?.name.orEmpty(),
                                    listOf(SchedulerUsageMode.GENERIC.name to stringResource(R.string.nittc_mode_generic),
                                        SchedulerUsageMode.NITTC.name to stringResource(R.string.nittc_mode_school)),
                                    enabled = !saving) { selection = SchedulerUsageMode.valueOf(it) }
                                if (selection == SchedulerUsageMode.NITTC) {
                                    Text(stringResource(R.string.nittc_current_affiliation), style = MaterialTheme.typography.titleSmall)
                                    if (overview.current == null)
                                        Text(stringResource(R.string.nittc_year_missing, currentYear), style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    NittcAffiliationFields(current, { drafts = drafts + (currentYear to it) }, !saving, pickerCollapse)
                                    AffiliationNavigationRow(showNext = nextYear != null, enabled = !saving,
                                        onPast = { open(ConfigPage.PastList) }, onNext = { open(ConfigPage.Next) })
                                }
                                if (error) Text(stringResource(R.string.nittc_save_failed), color = MaterialTheme.colorScheme.error)
                            }
                            ConfigPage.PastList -> {
                                val items = pastYears.sortedDescending()
                                val addable = pastAffiliationYearChoices(currentYear, pastYears).isNotEmpty()
                                if (items.isEmpty()) Text(stringResource(R.string.nittc_past_classes_empty), style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                items.forEach { year ->
                                    val draft = draftFor(year)
                                    val storedProfile = stored.singleOrNull { it.academicYear == year }
                                    PastClassRow(year, affiliationLabel(draft, storedProfile), enabled = !saving) { open(ConfigPage.PastEdit(year)) }
                                }
                                if (addable) OutlinedButton(onClick = { open(ConfigPage.PastEdit(null)) }, enabled = !saving) {
                                    Icon(Icons.Filled.Add, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.nittc_past_class_add))
                                }
                            }
                            is ConfigPage.PastEdit -> {
                                if (shown.year == null) {
                                    val choices = pastAffiliationYearChoices(currentYear, pastYears)
                                    OptionMenu(stringResource(R.string.nittc_academic_year), editingYear?.toString().orEmpty(),
                                        choices.map { it.toString() to stringResource(R.string.nittc_year_value, it) }, enabled = !saving) {
                                        editingYear = it.toInt()
                                    }
                                } else Text(stringResource(R.string.nittc_year_value, shown.year), style = MaterialTheme.typography.titleSmall)
                                NittcAffiliationFields(editing, { editing = it }, !saving, pickerCollapse)
                            }
                            ConfigPage.Next -> {
                                nextYear?.let { year ->
                                    Text(stringResource(R.string.nittc_next_year_target, year), style = MaterialTheme.typography.titleSmall)
                                    Text(stringResource(R.string.nittc_next_year_description), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                NittcAffiliationFields(editing, { editing = it }, !saving, pickerCollapse)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * ダイアログ1ページ分のレイアウト。AlertDialogと同じ余白・文字の大きさ・色にそろえる。
 * 本文だけをスクロールし、タイトルとボタンは常に見えるようにする。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConfigPageLayout(title: String, buttons: @Composable () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.semantics { paneTitle = title }.padding(24.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = AlertDialogDefaults.titleContentColor,
            modifier = Modifier.padding(bottom = 16.dp))
        CompositionLocalProvider(LocalContentColor provides AlertDialogDefaults.textContentColor) {
            ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
                ProvideTextStyle(MaterialTheme.typography.labelLarge) { buttons() }
            }
        }
    }
}

/**
 * 年度の進路確認から開く、特定の年度だけの所属設定。年度は確認のために表示するだけで変更できない。
 * 学年や組・コースはあらかじめ確定せず、利用者が選ぶまで保存できない。
 */
@Composable
internal fun NittcYearAffiliationDialog(
    year: Int, profiles: List<NittcProfileEntity>,
    onSave: suspend (NittcProfileEntity) -> Boolean,
    onDismiss: () -> Unit
) {
    val stored = remember(year) { profiles.singleOrNull { it.academicYear == year } }
    var draft by remember(year) { mutableStateOf(NittcAffiliationDraft.of(stored)) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pickerCollapse = rememberAffiliationPickerCollapseState()
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        modifier = Modifier.collapseAffiliationPickersOnOutsideTap(pickerCollapse),
        title = { Text(stringResource(R.string.nittc_year_affiliation_title, year)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NittcAffiliationFields(draft, { draft = it }, !saving, pickerCollapse)
                if (error) Text(stringResource(R.string.nittc_save_failed), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && draft.complete, onClick = {
                val profile = draft.toProfile(year, stored) ?: return@TextButton
                saving = true; error = false
                scope.launch {
                    try { if (onSave(profile)) onDismiss() else error = true }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { error = true }
                    finally { saving = false }
                }
            }) { Text(stringResource(R.string.nittc_save)) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.nittc_cancel)) } }
    )
}

/** 学年・組／コース・DD生・留学生。既存の所属ピッカーとチェックボックスをそのまま使う。 */
@Composable
private fun NittcAffiliationFields(draft: NittcAffiliationDraft, onChange: (NittcAffiliationDraft) -> Unit, enabled: Boolean,
    collapse: AffiliationPickerCollapseState) {
    NittcAffiliationPicker(draft.selection, { onChange(draft.copy(selection = it)) }, enabled = enabled, collapseState = collapse)
    Row { Checkbox(draft.dd, { onChange(draft.copy(dd = it)) }, enabled = enabled); Text(stringResource(R.string.nittc_dd), modifier = Modifier.padding(top = 12.dp)) }
    Row { Checkbox(draft.international, { onChange(draft.copy(international = it)) }, enabled = enabled); Text(stringResource(R.string.nittc_international), modifier = Modifier.padding(top = 12.dp)) }
}

/** 左に「← 過去のクラス」、右に「来年度 →」。来年度がまだ設定できない時期は、来年度の導線を出さない。 */
@Composable
private fun AffiliationNavigationRow(showNext: Boolean, enabled: Boolean, onPast: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onPast, enabled = enabled, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
            Text(stringResource(R.string.nittc_past_classes))
        }
        Spacer(Modifier.weight(1f))
        if (showNext) TextButton(onClick = onNext, enabled = enabled, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
            Text(stringResource(R.string.nittc_next_year))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun PastClassRow(year: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    // ダイアログの背景（surfaceContainerHigh）と区別できる面にし、押して編集できることを右端の矢印で示す。
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.nittc_year_value, year), style = MaterialTheme.typography.titleSmall)
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 一覧に出す所属。本科以外の保存済み所属は組名をそのまま出す。 */
@Composable
private fun affiliationLabel(draft: NittcAffiliationDraft, stored: NittcProfileEntity?): String {
    val classId = draft.selection.classId ?: stored?.classId.orEmpty()
    val attributes = buildList {
        if (draft.dd) add(stringResource(R.string.nittc_dd))
        if (draft.international) add(stringResource(R.string.nittc_international))
    }
    return (listOf(classId) + attributes).filter { it.isNotEmpty() }.joinToString(stringResource(R.string.nittc_attribute_separator))
}

@Composable
private fun OptionMenu(label: String, value: String, choices: List<Pair<String, String>>, enabled: Boolean, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val placeholder = stringResource(R.string.nittc_select)
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { expanded = true }, enabled = enabled) {
                Text(choices.firstOrNull { it.first == value }?.second ?: value.ifEmpty { placeholder })
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                choices.forEach { (key, title) -> DropdownMenuItem(text = { Text(title) }, onClick = { expanded = false; onSelect(key) }) }
            }
        }
    }
}
