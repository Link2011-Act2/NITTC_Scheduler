package jp.linkserver.nittcsc.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcYearOutcome
import jp.linkserver.nittcsc.data.NittcYearTransitionEntity
import jp.linkserver.nittcsc.data.UsageModeEntity

@Composable
internal fun NittcYearTransitionDialog(
    year: Int, mode: UsageModeEntity?, profiles: List<NittcProfileEntity>, transitions: List<NittcYearTransitionEntity>,
    record: suspend (Int, UsageModeEntity?, NittcProfileEntity?, NittcYearTransitionEntity?, NittcYearOutcome) -> Boolean,
    complete: suspend (Int, UsageModeEntity?, NittcProfileEntity?, NittcYearTransitionEntity?, NittcProfileEntity?, NittcProfileEntity) -> Boolean,
    onDismiss: () -> Unit,
    announced: Boolean = false
) = key(year) {
    val expectedMode = remember { mode }
    val stored = remember { profiles.singleOrNull { it.academicYear == year } }
    val previous = remember { profiles.singleOrNull { it.academicYear == year - 1 } }
    val transition = remember { transitions.singleOrNull { it.academicYear == year } }
    NittcYearAffiliationDialog(year, stored, previous, announced,
        onSave = { profile -> complete(year, expectedMode, stored, transition, previous, profile) },
        onRecord = { outcome -> record(year, expectedMode, stored, transition, outcome) },
        onDismiss = onDismiss)
}
