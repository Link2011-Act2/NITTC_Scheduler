package jp.linkserver.nittcsc.ui

import jp.linkserver.nittcsc.BuildConfig
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcProgram
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.logic.InitialSetupDraft
import jp.linkserver.nittcsc.logic.NittcAffiliationSelection
import jp.linkserver.nittcsc.logic.NittcCourse
import jp.linkserver.nittcsc.logic.PeriodLabelStyle
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.SetupExamChoice
import jp.linkserver.nittcsc.logic.SetupConvenienceDraft
import jp.linkserver.nittcsc.logic.SetupTimeDraft
import jp.linkserver.nittcsc.logic.currentSchoolTerm
import jp.linkserver.nittcsc.logic.forExamTimetable
import jp.linkserver.nittcsc.logic.schoolTermForDate
import jp.linkserver.nittcsc.sktjf.SktjfDiscoveryResult
import jp.linkserver.nittcsc.sktjf.SktjfFetchResult
import jp.linkserver.nittcsc.ui.components.AppLoadingIndicator
import jp.linkserver.nittcsc.ui.components.AppSettingsCheckboxItem
import jp.linkserver.nittcsc.ui.components.AppSettingsGroup
import jp.linkserver.nittcsc.ui.components.AppSettingsItem
import jp.linkserver.nittcsc.ui.components.AppSettingsRadioItem
import jp.linkserver.nittcsc.ui.components.NittcAffiliationPicker
import jp.linkserver.nittcsc.ui.components.collapseAffiliationPickersOnOutsideTap
import jp.linkserver.nittcsc.ui.components.rememberAffiliationPickerCollapseState
import jp.linkserver.nittcsc.ui.theme.LocalUiDesignMode
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import jp.linkserver.pyrite.screen.PyriteNavigationDirection
import jp.linkserver.pyrite.screen.PyriteScreenScaffold
import jp.linkserver.pyrite.screen.PyriteScreenTransition
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal val LocalAbTimetableEnabled = staticCompositionLocalOf { true }

private val SetupDraftSaver = listSaver<InitialSetupDraft, String>(
    save = { draft ->
        listOf(draft.semester.toString(), draft.ab.toString(), draft.examChoice.name,
            draft.labelStyle.name, draft.tsuruokaPreset.toString()) +
            listOf(draft.regular, draft.exam).flatMap {
                listOf(it.count, it.start, it.duration, it.breakMinutes, it.lunchMinutes, it.lunchAfter)
            }
    },
    restore = { values ->
        fun time(offset: Int) = SetupTimeDraft(values[offset], values[offset + 1],
            values[offset + 2], values[offset + 3], values[offset + 4], values[offset + 5])
        InitialSetupDraft(values[0].toBoolean(), values[1].toBoolean(), time(5), time(11),
            SetupExamChoice.valueOf(values[2]), PeriodLabelStyle.valueOf(values[3]), values[4].toBoolean())
    }
)

/** 学年を行き来しても1年の組と2〜5年のコースを個別に保持する。 */
private val AffiliationSaver = listSaver<NittcAffiliationSelection, Int>(
    save = { listOf(it.grade, it.firstYearClass ?: -1, it.course?.ordinal ?: -1) },
    restore = { values ->
        NittcAffiliationSelection(values[0], values[1].takeIf { it > 0 },
            NittcCourse.entries.getOrNull(values[2]))
    }
)

/** 初期設定の画面。学校の選択によって鶴岡高専モードと汎用モードの手順に分かれる。 */
internal enum class SetupStep {
    SCHOOL, AFFILIATION, AUTO_FILL, PATTERNS, REGULAR, EXAM, CONVENIENCE, REVIEW;

    companion object {
        private val nittc = listOf(SCHOOL, AFFILIATION, CONVENIENCE, AUTO_FILL)
        private val generic = listOf(SCHOOL, PATTERNS, REGULAR, EXAM, CONVENIENCE, REVIEW)

        fun stepsFor(school: SchedulerUsageMode?, migrating: Boolean = false) = when {
            migrating && school == SchedulerUsageMode.GENERIC -> listOf(SCHOOL, REVIEW)
            migrating -> listOf(SCHOOL, AFFILIATION, AUTO_FILL)
            school == SchedulerUsageMode.GENERIC -> generic
            else -> nittc
        }.let { if (BuildConfig.LEGACY) it - CONVENIENCE else it }
    }
}

/** 配信時間割の自動入力の進行状況。画面回転では保持しない一時状態。 */
private sealed interface AutoFillPhase {
    data object Idle : AutoFillPhase
    data class Working(val progress: Int) : AutoFillPhase
    data class Importing(val result: SktjfFetchResult.Success) : AutoFillPhase
    data class Failed(val message: Int) : AutoFillPhase
}

/** 初期設定で自動入力する年度・学期。新規利用者には現在の年度・学期だけを取り込む。 */
internal fun initialSetupSktjfTarget(state: SchedulerUiState, today: java.time.LocalDate): SchoolTermRef =
    schoolTermForDate(today, true, state.settings?.secondTermStartMonth ?: 10, state.settings?.secondTermStartDay ?: 1)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InitialSetupScreen(
    viewModel: SchedulerViewModel,
    state: SchedulerUiState,
    onFinished: () -> Unit,
    noticePreferences: android.content.SharedPreferences? = null,
    migration: SchoolMigration? = null,
    onNotificationPermissionRequested: () -> Unit = {},
    discoverSktjf: suspend (Int, String) -> SktjfDiscoveryResult = viewModel::discoverSktjf,
    fetchSktjf: suspend (String, String) -> SktjfFetchResult = viewModel::fetchSktjf
) {
    val context = LocalContext.current
    val prefs = remember(context, noticePreferences) {
        noticePreferences ?: context.getSharedPreferences(SKTJF_UPDATE_NOTICE_PREFERENCES, Context.MODE_PRIVATE)
    }
    val today = rememberCurrentDate()
    val migrating = migration != null
    val title = stringResource(if (migrating) R.string.migration_title else R.string.setup_title)
    val target = if (migrating) currentSchoolTerm(state.settings, today) else initialSetupSktjfTarget(state, today)
    val latestState by rememberUpdatedState(state)
    fun affiliationSnapshot() = SchoolAffiliationBaseline(latestState.usageMode,
        latestState.nittcProfiles.singleOrNull { it.academicYear == target.academicYear })
    var expected by rememberSaveable(target.academicYear, stateSaver = SchoolAffiliationBaseline.Saver) {
        mutableStateOf(affiliationSnapshot())
    }
    val original = expected.profile.takeIf { migrating }
    // 途中で終了した場合は保存済みの所属から再開する。
    val savedProfile = state.nittcProfiles.singleOrNull {
        it.academicYear == target.academicYear && it.program == NittcProgram.UNDERGRADUATE.name
    }
    var school by rememberSaveable {
        mutableStateOf(state.usageMode?.mode?.let { name -> SchedulerUsageMode.entries.firstOrNull { it.name == name } })
    }
    var step by rememberSaveable { mutableStateOf(when {
        migration?.pending != true -> SetupStep.SCHOOL
        school == SchedulerUsageMode.NITTC && original != null -> SetupStep.AUTO_FILL
        school == SchedulerUsageMode.GENERIC -> SetupStep.REVIEW
        else -> SetupStep.SCHOOL
    }) }
    var keepAdvanced by rememberSaveable { mutableStateOf(original?.program == NittcProgram.ADVANCED.name) }
    var affiliation by rememberSaveable(stateSaver = AffiliationSaver) {
        mutableStateOf(NittcAffiliationSelection.fromProfile(savedProfile?.grade, savedProfile?.classId))
    }
    var dd by rememberSaveable { mutableStateOf((original ?: savedProfile)?.isDd ?: false) }
    var international by rememberSaveable { mutableStateOf((original ?: savedProfile)?.isInternational ?: false) }
    var draft by rememberSaveable(stateSaver = SetupDraftSaver) { mutableStateOf(InitialSetupDraft()) }
    var convenience by rememberSaveable(stateSaver = SetupConvenienceSaver) { mutableStateOf(SetupConvenienceDraft()) }
    var notificationMinutesText by rememberSaveable { mutableStateOf(convenience.notificationMinutes.toString()) }
    var showNotificationDetails by rememberSaveable { mutableStateOf(false) }
    var editingReview by rememberSaveable { mutableStateOf(false) }
    var phase by remember { mutableStateOf<AutoFillPhase>(AutoFillPhase.Idle) }
    var reopenPreview by rememberSaveable { mutableStateOf(false) }
    var applied by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val latestProfiles by rememberUpdatedState(state.nittcProfiles)
    val importCancelled = if (migrating) R.string.migration_import_cancelled else R.string.setup_auto_fill_cancelled
    val convenienceActions = rememberSetupConvenienceActions(convenience, state, today, onNotificationPermissionRequested) { update ->
        convenience = update(convenience)
    }
    val working = busy || phase is AutoFillPhase.Working || phase is AutoFillPhase.Importing ||
        convenienceActions.requestPending
    val steps = SetupStep.stepsFor(school, migrating)
    fun position(page: SetupStep): Int = steps.indexOf(page) + 1
    // M3Eの各ページの保存状態。表示中以外のページは戻ってきたときに先頭から始めるため、保存しない。
    val pageStates = rememberSaveableStateHolder()
    LaunchedEffect(step) {
        error = null
        SetupStep.entries.filter { it != step }.forEach { pageStates.removeState(it.name) }
    }

    fun profile(): NittcProfileEntity? = if (keepAdvanced && original?.program == NittcProgram.ADVANCED.name)
        original.copy(isDd = dd, isInternational = international) else affiliation.classId?.let {
        NittcProfileEntity(target.academicYear, NittcProgram.UNDERGRADUATE.name, affiliation.grade, it, dd,
            international, original?.additionalAttributesJson ?:
                savedProfile?.takeIf { saved -> saved.classId == it }?.additionalAttributesJson ?: "[]")
    }

    suspend fun saveMigrationSchool(mode: SchedulerUsageMode, selected: NittcProfileEntity?): Boolean {
        val session = requireNotNull(migration)
        session.setPending(true)
        val saved = viewModel.saveSchoolMigration(expected.mode, expected.profile, mode, selected)
        if (!saved) {
            phase = AutoFillPhase.Idle
            error = R.string.migration_changed
            return false
        }
        val updated = (expected.mode ?: UsageModeEntity()).copy(mode = mode.name)
        expected = SchoolAffiliationBaseline(updated, selected ?: expected.profile)
        // 親の起動判定にも保存結果が届いてから、移行完了を確定する。
        val observed = withTimeoutOrNull(5_000) {
            snapshotFlow { latestState }.first { current ->
                current.usageMode == updated && (selected == null || selected in current.nittcProfiles)
            }
        }
        if (observed == null) { phase = AutoFillPhase.Idle; error = R.string.setup_save_failed }
        return observed != null
    }

    suspend fun finish() {
        val finished = try {
            if (migration != null) {
                if (applied) refreshAfterSktjfApply(context)
                migration.setPending(false)
                true
            } else {
                viewModel.finishInitialSetup(convenience).also {
                    if (it && applied) refreshAfterSktjfApply(context)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (!finished) { phase = AutoFillPhase.Idle; error = R.string.setup_save_failed; return }
        onFinished()
    }

    /** 取り込みは保存された所属に対して行う。 */
    fun startNittc(fill: Boolean) {
        if (busy || phase is AutoFillPhase.Working || phase is AutoFillPhase.Importing) return
        val selected = profile() ?: return
        error = null
        phase = AutoFillPhase.Working(R.string.setup_working)
        scope.launch {
            try {
                if (migrating) {
                    val saved = try { saveMigrationSchool(SchedulerUsageMode.NITTC, selected) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { phase = AutoFillPhase.Idle; error = R.string.setup_save_failed; false }
                    if (!saved) return@launch
                } else if (!viewModel.saveInitialNittcSetup(selected)) { phase = AutoFillPhase.Idle; error = R.string.setup_save_failed; return@launch }
                if (!fill) {
                    val recorded = withContext(Dispatchers.IO) {
                        recordSktjfInitialImportDeclined(prefs, target.academicYear, target.sktjfCode, selected.classId)
                    }
                    if (migrating && !recorded) {
                        phase = AutoFillPhase.Idle; error = R.string.setup_save_failed; return@launch
                    }
                    finish(); return@launch
                }
                if (!migrating && state.sktjfSourceStates.any { it.academicYear == target.academicYear &&
                        it.term == target.sktjfCode && it.classId == selected.classId }) { applied = true; finish(); return@launch }
                phase = AutoFillPhase.Working(R.string.sktjf_progress_search)
                val message = when (val found = discoverSktjf(target.academicYear, target.sktjfCode)) {
                    is SktjfDiscoveryResult.Found -> {
                        if (migrating && latestState.sktjfSourceStates.any {
                                it.academicYear == target.academicYear && it.term == target.sktjfCode &&
                                    it.classId == selected.classId && it.revision == found.revision && !it.requiresRelinking
                            }) { finish(); return@launch }
                        phase = AutoFillPhase.Working(R.string.sktjf_progress_download)
                        when (val fetched = fetchSktjf(found.revision, selected.classId)) {
                            is SktjfFetchResult.Success -> {
                                // 取り込み処理は保存済みの所属を参照するため、画面の状態へ反映されるまで待つ。
                                withTimeoutOrNull(5_000) {
                                    snapshotFlow { latestProfiles }.first { profiles -> profiles.any { it == selected } }
                                } ?: return@launch run { phase = AutoFillPhase.Failed(R.string.sktjf_cannot_apply) }
                                reopenPreview = migrating
                                phase = AutoFillPhase.Importing(fetched)
                                return@launch
                            }
                            SktjfFetchResult.ClassNotFound -> R.string.sktjf_not_published
                            SktjfFetchResult.RateLimited -> R.string.sktjf_rate_limited
                            SktjfFetchResult.NetworkFailure -> R.string.sktjf_network_error
                            is SktjfFetchResult.HttpFailure -> R.string.sktjf_fetch_failed
                            SktjfFetchResult.ReleaseNotFound, SktjfFetchResult.InvalidData -> R.string.sktjf_invalid_data
                        }
                    }
                    SktjfDiscoveryResult.NotPublished -> R.string.sktjf_not_published
                    SktjfDiscoveryResult.RateLimited -> R.string.sktjf_rate_limited
                    SktjfDiscoveryResult.NetworkFailure -> R.string.sktjf_network_error
                    is SktjfDiscoveryResult.HttpFailure -> R.string.sktjf_fetch_failed
                    SktjfDiscoveryResult.InvalidData -> R.string.sktjf_invalid_data
                }
                phase = AutoFillPhase.Failed(message)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { phase = AutoFillPhase.Failed(R.string.sktjf_fetch_failed) }
        }
    }

    // 配信本体は保存状態に詰め込まず、再生成時は同じ所属で最新のプレビューを作り直す。
    LaunchedEffect(Unit) {
        if (migrating && reopenPreview && step == SetupStep.AUTO_FILL) {
            reopenPreview = false
            startNittc(true)
        }
    }

    /** 学校を選んだ時点で次の手順へ進む。遷移中の連続タップや処理中は受け付けない。 */
    fun chooseSchool(mode: SchedulerUsageMode) {
        if (working || step != SetupStep.SCHOOL) return
        school = mode
        if (migrating && affiliationSnapshot() != expected) {
            val snapshot = affiliationSnapshot()
            expected = snapshot
            val stored = snapshot.profile
            affiliation = NittcAffiliationSelection.fromProfile(stored?.grade, stored?.classId)
            keepAdvanced = stored?.program == NittcProgram.ADVANCED.name
            dd = stored?.isDd ?: false
            international = stored?.isInternational ?: false
        }
        step = SetupStep.stepsFor(mode, migrating)[1]
    }

    val previousStep = when {
        working || step == SetupStep.SCHOOL -> null
        editingReview -> SetupStep.REVIEW
        else -> steps.getOrNull(position(step) - 2)
    }
    fun back() {
        if (previousStep == null) return
        if (step == SetupStep.AUTO_FILL) phase = AutoFillPhase.Idle
        step = previousStep
        editingReview = false
    }
    BackHandler(enabled = working) { }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            error = null
            try {
                viewModel.restoreBackup(context, uri, requireSettings = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = R.string.setup_restore_failed
            } finally {
                busy = false
            }
        }
    }
    val canContinue = when (step) {
        SetupStep.AFFILIATION -> profile() != null
        SetupStep.REGULAR -> draft.regular.values() != null
        SetupStep.EXAM -> draft.examChoice != SetupExamChoice.SEPARATE || draft.exam.values() != null
        SetupStep.REVIEW -> migrating || draft.regular.values() != null &&
            (draft.examChoice != SetupExamChoice.SEPARATE || draft.exam.values() != null)
        else -> true
    }
    val failed = phase as? AutoFillPhase.Failed
    val pickerCollapse = rememberAffiliationPickerCollapseState()
    val expressive = LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE
    val bottomBar: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (working && phase !is AutoFillPhase.Importing) {
                AppLoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
            }
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            if (failed != null && migrating) {
                Text(stringResource(failed.message), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.migration_existing_available))
            }
            if (failed != null && !migrating) {
                Text(stringResource(failed.message), color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { phase = AutoFillPhase.Working(R.string.setup_working); scope.launch { finish() } },
                        modifier = Modifier.weight(1f)) { Text(stringResource(R.string.setup_start_without_timetable)) }
                    Button(onClick = { startNittc(true) }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.setup_retry))
                    }
                }
                return@Column
            }
            if (step == SetupStep.AUTO_FILL) {
                // 選んでから開始するのではなく、押したボタンの処理をそのまま始める。
                Button(onClick = { startNittc(true) }, enabled = !working && !keepAdvanced, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (failed != null) R.string.setup_retry else if (migrating) R.string.migration_import else R.string.setup_auto_fill_yes))
                }
                OutlinedButton(onClick = { startNittc(false) }, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (migrating) R.string.migration_keep else R.string.setup_manual_input))
                }
                TextButton(onClick = ::back, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.setup_back))
                }
                return@Column
            }
            // 学校選択はカードを押すと直接進むため、確定用のボタンを置かない。
            if (step == SetupStep.SCHOOL) return@Column
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = ::back, enabled = !working, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.setup_back))
                }
                val last = step == SetupStep.REVIEW
                Button(enabled = !working && canContinue, modifier = Modifier.weight(2f), onClick = {
                    when {
                        step == SetupStep.REVIEW && !busy -> {
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    if (migrating) {
                                        if (saveMigrationSchool(SchedulerUsageMode.GENERIC, null)) finish()
                                    } else {
                                        viewModel.completeInitialSetup(draft.copy(convenience = convenience))
                                        onFinished()
                                    }
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { error = R.string.setup_save_failed }
                                finally { busy = false }
                            }
                        }
                        step == SetupStep.REVIEW -> Unit
                        editingReview -> { step = SetupStep.REVIEW; editingReview = false }
                        else -> step = steps[position(step)]
                    }
                }) {
                    Text(stringResource(if (!last) R.string.setup_next else if (migrating) R.string.migration_start else R.string.setup_start))
                }
            }
        }
    }
    // 下部の操作ボタンはページに重ねて置き、その高さ分だけページ末尾に余白を入れる。
    // 遷移領域の高さをステップによって変えないため（変わるとAnimatedContentのサイズ補間で縦にずれる）。
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    val bottomBarHeight = with(LocalDensity.current) { bottomBarHeightPx.toDp() }
    val page: @Composable (SetupStep) -> Unit = { current ->
        // ページごとにスクロール状態を持つ。退出中のページは位置を保ったまま去り、表示するページは先頭から始まる。
        val pageScroll = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
        // M3Eでは設定画面（AppSettingsScaffold）と同じ余白にそろえる。
        Column(Modifier.fillMaxSize().verticalScroll(pageScroll).padding(bottom = bottomBarHeight)
            .then(if (expressive) Modifier.padding(horizontal = 20.dp, vertical = 18.dp) else Modifier.padding(20.dp)),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.setup_progress, position(current), steps.size),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(when (current) {
                SetupStep.SCHOOL -> R.string.setup_school_title
                SetupStep.AFFILIATION -> R.string.setup_affiliation_title
                SetupStep.AUTO_FILL -> if (migrating) R.string.migration_ready else R.string.setup_auto_fill_title
                SetupStep.PATTERNS -> R.string.setup_patterns_title
                SetupStep.REGULAR -> R.string.setup_regular_title
                SetupStep.EXAM -> R.string.setup_exam_title
                SetupStep.CONVENIENCE -> R.string.setup_convenient_features
                SetupStep.REVIEW -> if (migrating) R.string.migration_ready else R.string.setup_review_title
            }), style = MaterialTheme.typography.headlineSmall)
            when (current) {
                SetupStep.SCHOOL -> {
                    if (migrating) Text(stringResource(R.string.migration_school_description))
                    SetupSchoolChoices(enabled = !working, migration = migrating, onSelect = ::chooseSchool)
                    if (!migrating) Text(stringResource(R.string.setup_school_description), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!migrating) TextButton(enabled = !working, onClick = {
                        restoreLauncher.launch(backupMimeTypes)
                    }) { Text(stringResource(R.string.setup_restore)) }
                }
                SetupStep.AFFILIATION -> {
                    Text(stringResource(R.string.setup_affiliation_year, target.academicYear),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (original?.program == NittcProgram.ADVANCED.name) {
                        AppSettingsCheckboxItem(stringResource(R.string.migration_keep_advanced, original.classId),
                            null, keepAdvanced, { keepAdvanced = it }, enabled = !working)
                    }
                    if (!keepAdvanced) NittcAffiliationPicker(affiliation, { affiliation = it },
                        enabled = !working, collapseState = pickerCollapse)
                    // DDと留学生は独立して選べる。
                    AppSettingsGroup {
                        item("dd") {
                            AppSettingsCheckboxItem(stringResource(R.string.nittc_dd), null, dd, { dd = it }, enabled = !working)
                        }
                        item("international") {
                            AppSettingsCheckboxItem(stringResource(R.string.nittc_international), null, international,
                                { international = it }, enabled = !working)
                        }
                    }
                }
                SetupStep.AUTO_FILL -> {
                    if (migrating) {
                        Text(stringResource(if (keepAdvanced) R.string.migration_advanced_ready else R.string.migration_nittc_ready))
                        profile()?.let { selected ->
                            Text(listOfNotNull(stringResource(R.string.migration_affiliation_summary, selected.academicYear, selected.classId),
                                stringResource(R.string.nittc_dd).takeIf { dd },
                                stringResource(R.string.nittc_international).takeIf { international }).joinToString(" · "))
                        }
                        if (!keepAdvanced) Text(stringResource(R.string.migration_review_changes))
                    } else Text(stringResource(R.string.setup_auto_fill_description))
                    (phase as? AutoFillPhase.Working)?.let {
                        Text(stringResource(it.progress), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                SetupStep.PATTERNS -> {
                    Text(stringResource(R.string.setup_patterns_description))
                    AppSettingsGroup {
                        item("semester") {
                            AppSettingsCheckboxItem(stringResource(R.string.label_semester_timetables),
                                stringResource(R.string.desc_semester_timetables), draft.semester,
                                { draft = draft.copy(semester = it) })
                        }
                        item("ab") {
                            AppSettingsCheckboxItem(stringResource(R.string.setup_ab_label),
                                stringResource(R.string.setup_ab_description), draft.ab, { draft = draft.copy(ab = it) })
                        }
                    }
                    if (!draft.semester && !draft.ab) Text(stringResource(R.string.setup_same_year))
                }
                SetupStep.REGULAR -> {
                    Text(stringResource(R.string.setup_time_description))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            draft = draft.copy(regular = SetupTimeDraft("6", "08:40", "50", "10", "45", "4"),
                                labelStyle = PeriodLabelStyle.SINGLE_KOSHI, tsuruokaPreset = false)
                        }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.setup_preset_50)) }
                        OutlinedButton(onClick = {
                            draft = draft.copy(regular = SetupTimeDraft(), labelStyle = PeriodLabelStyle.KOMA,
                                tsuruokaPreset = false)
                        }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.setup_preset_90)) }
                    }
                    // 校時表記は昼休みの長さの直下で選び、プレビューへすぐ反映する。
                    SetupCard {
                        SetupTimeEditor(draft.regular, draft.labelStyle,
                            onLabelStyleChange = { draft = draft.copy(labelStyle = it) }) { draft = draft.copy(regular = it) }
                    }
                    Text(stringResource(R.string.setup_arrival_description), style = MaterialTheme.typography.bodySmall)
                }
                SetupStep.EXAM -> {
                    SetupRadioGroup(
                        listOf(SetupExamChoice.SEPARATE to R.string.setup_exam_separate,
                            SetupExamChoice.SAME to R.string.setup_exam_same,
                            SetupExamChoice.LATER to R.string.setup_exam_later),
                        draft.examChoice
                    ) { draft = draft.copy(examChoice = it) }
                    if (draft.examChoice == SetupExamChoice.SEPARATE) {
                        SetupCard {
                            SetupTimeEditor(draft.exam, draft.labelStyle.forExamTimetable(), exam = true) {
                                draft = draft.copy(exam = it)
                            }
                        }
                    } else Text(stringResource(R.string.setup_exam_later_description))
                }
                SetupStep.CONVENIENCE -> SetupConvenientFeatures(convenience, convenienceActions) {
                    showNotificationDetails = true
                }
                SetupStep.REVIEW -> if (migrating) {
                    Text(stringResource(R.string.migration_other_ready))
                    Text(stringResource(R.string.migration_school_summary, stringResource(R.string.setup_school_other)))
                } else {
                    Text(stringResource(R.string.setup_review_description))
                    SetupReviewCard(stringResource(R.string.setup_patterns_heading), onEdit = {
                        editingReview = true; step = SetupStep.PATTERNS
                    }) {
                        Text(stringResource(if (draft.semester) R.string.setup_semester_on else R.string.setup_semester_off))
                        Text(stringResource(if (draft.ab) R.string.setup_ab_on else R.string.setup_ab_off))
                    }
                    SetupReviewCard(stringResource(R.string.section_timetable_settings), onEdit = {
                        editingReview = true; step = SetupStep.REGULAR
                    }) { SetupTimePreview(draft.regular, draft.labelStyle) }
                    SetupReviewCard(stringResource(R.string.section_exam_timetable_settings), onEdit = {
                        editingReview = true; step = SetupStep.EXAM
                    }) {
                        if (draft.examChoice == SetupExamChoice.SEPARATE) {
                            SetupTimePreview(draft.exam, draft.labelStyle.forExamTimetable())
                        } else Text(stringResource(if (draft.examChoice == SetupExamChoice.SAME)
                            R.string.setup_exam_same else R.string.setup_exam_later))
                    }
                    if (!BuildConfig.LEGACY) SetupReviewCard(stringResource(R.string.setup_convenient_features), onEdit = {
                        editingReview = true; step = SetupStep.CONVENIENCE
                    }) {
                        val selected = buildList {
                            if (convenience.lessonNotifications) add(R.string.label_lesson_start_notification)
                            if (convenience.lessonCalendarRange != null) add(R.string.label_sync_lessons_to_calendar)
                            if (convenience.taskCalendar) add(R.string.label_add_tasks_to_calendar)
                        }
                        if (selected.isEmpty()) Text(stringResource(R.string.setup_convenient_features_none))
                        else selected.forEach { Text(stringResource(it)) }
                    }
                    if (draft.ab) Text(stringResource(R.string.setup_ab_next), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    // 画面下部に固定する操作ボタン。ページの上に重ね、背景で下のページ内容を隠す。
    val overlaidBottomBar: @Composable BoxScope.(Color) -> Unit = { color ->
        Surface(color = color, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .onSizeChanged { bottomBarHeightPx = it.height }) { bottomBar() }
    }
    val setupBody: @Composable () -> Unit = {
        if (expressive) {
            // 設定画面と同じPyriteの画面構成と遷移を使う。
            PyriteScreenScaffold(title,
                Modifier.collapseAffiliationPickersOnOutsideTap(pickerCollapse)) { padding ->
                Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                    PyriteScreenTransition(
                        targetState = step,
                        backTarget = previousStep,
                        onBack = ::back,
                        isRoot = step == SetupStep.SCHOOL,
                        direction = { initial, target ->
                            if (position(target) >= position(initial)) PyriteNavigationDirection.Forward
                            else PyriteNavigationDirection.Backward
                        },
                        contentKey = { it.name },
                        stateHolder = pageStates
                    ) { current -> AdaptiveContentPane { page(current) } }
                    overlaidBottomBar(MaterialTheme.colorScheme.surface)
                }
            }
        } else {
            Scaffold(
                modifier = Modifier.collapseAffiliationPickersOnOutsideTap(pickerCollapse),
                topBar = { TopAppBar(title = { Text(title) }) }
            ) { padding ->
                val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
                val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                // 下端の余白は重ねた操作ボタンが受け持つ。上と左右はこれまでどおりScaffoldの余白を使う。
                val direction = LocalLayoutDirection.current
                Box(Modifier.fillMaxSize().padding(start = padding.calculateStartPadding(direction),
                    top = padding.calculateTopPadding(), end = padding.calculateEndPadding(direction))) {
                    PyriteScreenTransition(
                        targetState = step,
                        backTarget = previousStep,
                        onBack = ::back,
                        isRoot = step == SetupStep.SCHOOL,
                        direction = { initial, target ->
                            if (position(target) >= position(initial)) PyriteNavigationDirection.Forward
                            else PyriteNavigationDirection.Backward
                        },
                        contentKey = { it.name },
                        stateHolder = pageStates,
                        transitionSpec = {
                            val forward = position(targetState) >= position(initialState)
                            (slideInHorizontally(spatial) { if (forward) it / 4 else -it / 4 } + fadeIn(effects)) togetherWith
                                (slideOutHorizontally(spatial) { if (forward) -it / 4 else it / 4 } + fadeOut(effects))
                        },
                        modifier = Modifier.fillMaxSize()
                    ) { current -> page(current) }
                    overlaidBottomBar(MaterialTheme.colorScheme.background)
                }
            }
        }
    }
    val notificationDetails: @Composable (() -> Unit) -> Unit = { close ->
        LessonStartNotificationSettingsScreen(onBack = close) {
            LessonStartNotificationDetails(
                settings = state.settings?.let(convenience::applyTo),
                minutesBefore = notificationMinutesText,
                onToggleEnabled = convenienceActions.toggleNotifications,
                onToggleLiveUpdates = { convenience = convenience.copy(liveUpdates = it) },
                onToggleProgressCountsDown = { convenience = convenience.copy(progressCountsDown = it) },
                onUpdateLiveUpdateEarlyMinutes = { convenience = convenience.copy(liveUpdateEarlyMinutes = it) },
                onUpdateChipMode = { convenience = convenience.copy(chipMode = it) },
                onMinutesBeforeChange = { text ->
                    notificationMinutesText = text
                    text.toIntOrNull()?.coerceIn(0, 360)?.let { minutes ->
                        convenience = convenience.copy(notificationMinutes = minutes)
                    }
                },
                allowExclusions = false
            )
        }
    }
    // 外側のホストで通知詳細の戻り先になるのは「便利な機能」のページだけ。
    val canOpenNotifications = step == SetupStep.CONVENIENCE
    if (expressive) {
        val destination = if (showNotificationDetails) SettingsDestination.LESSON_NOTIFICATIONS else SettingsDestination.OVERVIEW
        SettingsNavigationHost(
            destination,
            onNavigate = { showNotificationDetails = it == SettingsDestination.LESSON_NOTIFICATIONS },
            recordOverview = canOpenNotifications
        ) { screen, navigate ->
            if (screen == SettingsDestination.LESSON_NOTIFICATIONS) {
                notificationDetails { navigate(SettingsDestination.OVERVIEW) }
            } else setupBody()
        }
    } else {
        val close = { showNotificationDetails = false }
        LessonNotificationNavigation(
            showNotificationDetails, close, { notificationDetails(close) }, setupBody,
            recordOverview = canOpenNotifications
        )
    }
    (phase as? AutoFillPhase.Importing)?.let { importing ->
        val fetched = importing.result
        // 既存の履修選択・競合確認・適用処理をそのまま使う。新規環境で競合がなければ確認なしで適用される。
        SktjfImportDialog(
            mode = state.usageMode, profiles = state.nittcProfiles,
            defaultYear = target.academicYear, defaultTerm = target.sktjfCode,
            discover = discoverSktjf, fetch = fetchSktjf, listTerms = viewModel::listSktjfTerms,
            preview = viewModel::previewSktjf, apply = viewModel::applySktjf,
            onApplied = { applied = true },
            onDismiss = {
                reopenPreview = false
                if (applied) { phase = AutoFillPhase.Working(R.string.setup_working); scope.launch { finish() } }
                else phase = AutoFillPhase.Failed(importCancelled)
            },
            requireReview = migrating,
            semestersEnabled = !migrating || state.settings?.enableSemesterTimetables == true,
            initialDocument = fetched.document, previewTimed = viewModel::previewTimedSktjf, initialTimed = fetched.timed,
            previewSelections = viewModel::previewSelectionSktjf, initialSelections = fetched.selections,
            onInitialFailure = { message ->
                reopenPreview = false
                if (!applied) phase = AutoFillPhase.Failed(if (message == 0) importCancelled else message)
            }
        )
    }
}

/** 設定行をつないだラジオボタンの選択肢。 */
@Composable
private fun <T> SetupRadioGroup(
    options: List<Pair<T, Int>>,
    selected: T?,
    enabled: Boolean = true,
    onSelect: (T) -> Unit
) {
    AppSettingsGroup(Modifier.selectableGroup()) {
        options.forEach { (value, label) ->
            item(value.toString()) {
                AppSettingsRadioItem(stringResource(label), null, selected == value, { onSelect(value) }, enabled = enabled)
            }
        }
    }
}

@Composable
private fun SetupTimeEditor(
    draft: SetupTimeDraft, style: PeriodLabelStyle, exam: Boolean = false,
    onLabelStyleChange: ((PeriodLabelStyle) -> Unit)? = null, onChange: (SetupTimeDraft) -> Unit
) {
    SetupField(stringResource(R.string.setup_max_periods), draft.count) { onChange(draft.copy(count = it)) }
    SetupField(stringResource(if (exam) R.string.setup_exam_start else R.string.label_first_period_start),
        draft.start, time = true) { onChange(draft.copy(start = it)) }
    SetupField(stringResource(if (exam) R.string.setup_exam_duration else R.string.setup_regular_duration),
        draft.duration) { onChange(draft.copy(duration = it)) }
    SetupField(stringResource(R.string.setup_break_minutes), draft.breakMinutes) { onChange(draft.copy(breakMinutes = it)) }
    SetupField(stringResource(R.string.setup_lunch_after), draft.lunchAfter) { onChange(draft.copy(lunchAfter = it)) }
    SetupField(stringResource(R.string.setup_lunch_minutes), draft.lunchMinutes) { onChange(draft.copy(lunchMinutes = it)) }
    onLabelStyleChange?.let { PeriodLabelStyleDropdown(style, it) }
    SetupTimePreview(draft, style)
}

@Composable
private fun SetupField(label: String, value: String, time: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(value, onValueChange = { input ->
        onChange(input.filter { it in '0'..'9' || (time && it == ':') }.take(if (time) 5 else 3))
    }, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        supportingText = if (time) { { Text(stringResource(R.string.setup_time_format)) } } else null,
        keyboardOptions = KeyboardOptions(keyboardType = if (time) KeyboardType.Ascii else KeyboardType.Number))
}

@Composable
private fun SetupTimePreview(draft: SetupTimeDraft, style: PeriodLabelStyle) {
    val values = remember(draft) { draft.values() }
    val slots = remember(values, style) { values?.slots(style).orEmpty() }
    if (values == null) {
        Text(stringResource(R.string.setup_invalid_time), color = MaterialTheme.colorScheme.error)
    } else {
        // 設定画面の授業時間一覧と同じ行で表示する。
        val rows = remember(slots, values) {
            buildList {
                slots.forEach { slot ->
                    add(SetupPreviewRow("period-${slot.index}", slot.label, slot.start, slot.end, false))
                    if (values.lunchAfter == slot.index + 1 && slot.index < slots.lastIndex) {
                        add(SetupPreviewRow("lunch", null, slot.end, slots[slot.index + 1].start, true))
                    }
                }
            }
        }
        val lunchLabel = stringResource(R.string.label_lunch_break)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.label_timetable_blocks), style = MaterialTheme.typography.bodyMedium,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            TimeBlockList(rows, key = { it.key }) { row ->
                TimeBlockRowContent(row.label ?: lunchLabel,
                    stringResource(R.string.setup_preview_range, row.start.toString(), row.end.toString()), row.isLunch)
            }
        }
    }
}

private data class SetupPreviewRow(
    val key: String, val label: String?, val start: java.time.LocalTime, val end: java.time.LocalTime, val isLunch: Boolean
)

/**
 * 時間入力などのまとまり。M3Eでは設定画面の授業時間ページと同じく、
 * Pyriteのカードの上に通常M3の入力欄を置く。
 */
@Composable
private fun SetupCard(content: @Composable ColumnScope.() -> Unit) {
    if (LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE) {
        AppSettingsItem(contentPadding = PaddingValues(20.dp)) {
            Material3SettingsPresentation {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
}

@Composable
private fun SetupReviewCard(title: String, onEdit: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val body: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onEdit) { Text(stringResource(R.string.setup_edit)) }
        }
        content()
    }
    if (LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE) {
        // 設定画面と同じPyriteのカード面を使う。
        AppSettingsItem(contentPadding = PaddingValues(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
        }
    } else {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
        }
    }
}
