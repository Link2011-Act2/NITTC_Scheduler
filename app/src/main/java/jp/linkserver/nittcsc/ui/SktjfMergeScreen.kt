package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.logic.MergeSlot
import jp.linkserver.nittcsc.logic.mergeSlots
import jp.linkserver.nittcsc.sktjf.*
import jp.linkserver.nittcsc.ui.components.AppIconButton
import jp.linkserver.nittcsc.ui.components.AppPrimaryButton
import jp.linkserver.nittcsc.ui.components.AppTopAppBar
import jp.linkserver.nittcsc.ui.theme.LocalUiDesignMode
import jp.linkserver.pyrite.screen.PyriteScreenScaffold
import java.time.LocalDate

@Composable
internal fun SktjfMergeScreen(
    preview: SktjfApplyPreview,
    lessonChoices: MutableMap<String, SktjfConflictChoice>,
    calendarChoices: MutableMap<LocalDate, SktjfConflictChoice>,
    pending: Boolean, progress: Int, error: Int, onApply: () -> Unit, onDismiss: () -> Unit,
    source: SktjfDocument? = null
) {
    Dialog(onDismissRequest = { if (!pending) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SktjfMergeContent(preview, lessonChoices, calendarChoices, pending, progress, error, onApply, onDismiss, source)
    }
}

@Composable
internal fun SktjfMergeContent(
    preview: SktjfApplyPreview,
    lessonChoices: MutableMap<String, SktjfConflictChoice>,
    calendarChoices: MutableMap<LocalDate, SktjfConflictChoice>,
    pending: Boolean, progress: Int, error: Int, onApply: () -> Unit, onDismiss: () -> Unit,
    source: SktjfDocument? = null
) {
    val slots = remember(preview, source) { preview.mergeSlots(source) }
    val changes = remember(slots) { slots.filter { it.ids.isNotEmpty() } }
    val dates = if (preview.localFile) preview.calendarConflicts else emptyList()
    var selected by remember(slots) { mutableStateOf<MergeSlot?>(null) }
    val menu: @Composable RowScope.() -> Unit = {
        if (changes.isNotEmpty() || dates.isNotEmpty()) {
            MergeMenu(!pending) { choice ->
                changes.forEach { slot -> slot.ids.forEach { lessonChoices[it] = choice } }
                dates.forEach {
                    calendarChoices[it.date] = if (it.projection is SktjfCalendarProjection.Supported) choice
                    else SktjfConflictChoice.KEEP_LOCAL
                }
            }
        }
    }
    val body: @Composable (PaddingValues) -> Unit = { padding ->
        AdaptiveContentPane(Modifier.padding(padding), maxWidth = ListContentMaxWidth) {
            Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val split = maxWidth >= 600.dp && maxWidth > maxHeight
                    val details = remember { BringIntoViewRequester() }
                    var reveal by remember { mutableIntStateOf(0) }
                    fun select(slot: MergeSlot) {
                        selected = slot
                        reveal++
                    }
                    LaunchedEffect(reveal) {
                        if (reveal > 0) details.bringIntoView()
                    }
                    val overview: @Composable () -> Unit = {
                        val doc = preview.document
                        Text(stringResource(R.string.sktjf_merge_context, doc.academicYear,
                            stringResource(if (doc.term == "S") R.string.sktjf_first_term else R.string.sktjf_second_term),
                            doc.classId), Modifier.padding(start = 4.dp, bottom = 12.dp),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (slots.isNotEmpty()) {
                            MergeGrid(slots, doc.periods.maxOfOrNull { it.number } ?: 0, selected,
                                lessonChoices, !pending, ::select)
                        } else if (dates.isEmpty()) {
                            Text(stringResource(R.string.sktjf_merge_no_changes))
                        }
                    }
                    val comparison: @Composable () -> Unit = {
                        selected?.let { slot ->
                            val next = changes.firstOrNull { it.day > slot.day || it.day == slot.day && it.period > slot.period }
                                ?: changes.firstOrNull()
                            MergeComparison(slot, slot.adopts(lessonChoices), !pending,
                                Modifier.bringIntoViewRequester(details),
                                onNext = if (next != null && next != slot) ({ select(next) }) else null,
                                onChoice = { choice -> slot.ids.forEach { lessonChoices[it] = choice } })
                        }
                        if (dates.isNotEmpty()) {
                            Text(stringResource(R.string.sktjf_merge_dates), Modifier.padding(top = 16.dp),
                                style = MaterialTheme.typography.titleMedium)
                            SktjfCalendarReview(preview, calendarChoices, pending)
                        }
                    }
                    if (split && slots.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { overview() }
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { comparison() }
                        }
                    } else {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            overview()
                            if (slots.isNotEmpty() && (selected != null || dates.isNotEmpty())) {
                                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                            }
                            comparison()
                        }
                    }
                }
                if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                if (pending) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (progress != 0) Text(stringResource(progress), style = MaterialTheme.typography.bodyMedium)
                }
                MergeActions(!pending, onApply, onDismiss)
            }
        }
    }
    val title = stringResource(R.string.sktjf_merge_title)
    if (LocalUiDesignMode.current == UiDesignMode.MATERIAL_3_EXPRESSIVE && LocalDensity.current.fontScale <= 1.2f) {
        PyriteScreenScaffold(title, actions = menu, content = body)
    } else {
        Scaffold(topBar = {
            AppTopAppBar(title = { Text(title, style = if (LocalDensity.current.fontScale > 1.2f)
                MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge) }, actions = menu)
        }, content = body)
    }
}

@Composable
private fun MergeActions(enabled: Boolean, onApply: () -> Unit, onDismiss: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        val apply: @Composable (Modifier) -> Unit = { modifier ->
            AppPrimaryButton(onApply, modifier.heightIn(min = 48.dp), enabled = enabled) {
                Text(stringResource(R.string.sktjf_merge_selected_apply))
            }
        }
        val cancel: @Composable () -> Unit = {
            TextButton(enabled = enabled, onClick = onDismiss) { Text(stringResource(R.string.nittc_cancel)) }
        }
        if (maxWidth >= 540.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                cancel()
                apply(Modifier.padding(start = 12.dp))
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                apply(Modifier.fillMaxWidth())
                cancel()
            }
        }
    }
}

@Composable
private fun MergeMenu(enabled: Boolean, onChoice: (SktjfConflictChoice) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        AppIconButton({ expanded = true }, enabled = enabled) {
            Icon(Icons.Default.MoreVert, stringResource(R.string.sktjf_merge_bulk))
        }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.sktjf_keep_all)) }, onClick = {
                expanded = false
                onChoice(SktjfConflictChoice.KEEP_LOCAL)
            })
            DropdownMenuItem(text = { Text(stringResource(R.string.sktjf_apply_all)) }, onClick = {
                expanded = false
                onChoice(SktjfConflictChoice.APPLY_INCOMING)
            })
        }
    }
}
