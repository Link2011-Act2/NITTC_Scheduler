package jp.linkserver.nittcsc.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.LessonNotificationExclusionEntity
import jp.linkserver.nittcsc.data.LessonStartNotificationChipMode
import jp.linkserver.nittcsc.data.SettingsEntity
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.ui.theme.LocalUiDesignMode
import jp.linkserver.nittcsc.ui.components.AppSettingsGroup
import jp.linkserver.nittcsc.ui.components.AppSettingsScaffold
import jp.linkserver.nittcsc.ui.components.AppSettingsSwitchNavigationItem
import jp.linkserver.pyrite.screen.PyriteNavigationDirection
import jp.linkserver.pyrite.screen.PyriteScreenTransition

/** 通常 M3 での通知詳細はこれまでどおり即時に切り替える。 */
@Composable
internal fun LessonNotificationNavigation(
    showDetails: Boolean,
    onBack: () -> Unit,
    details: @Composable () -> Unit,
    overview: @Composable () -> Unit,
    recordOverview: Boolean = true
) {
    PyriteScreenTransition(
        targetState = showDetails,
        backTarget = false.takeIf { showDetails },
        onBack = onBack,
        isRoot = !showDetails,
        recordingEnabled = !showDetails && recordOverview,
        direction = { _, entering ->
            if (entering) PyriteNavigationDirection.Forward else PyriteNavigationDirection.Backward
        },
        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None }
    ) { if (it) details() else overview() }
}

@Composable
internal fun LessonStartNotificationSettingsEntry(
    enabled: Boolean,
    onOpenDetails: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit
) {
    AppSettingsGroup {
        item("lesson-start-notifications") {
            AppSettingsSwitchNavigationItem(
                title = stringResource(R.string.label_lesson_start_notification),
                summary = stringResource(R.string.desc_lesson_start_notification),
                checked = enabled,
                onClick = onOpenDetails,
                onCheckedChange = onToggleEnabled
            )
        }
    }
}

@Composable
internal fun LessonStartNotificationSettingsScreen(
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    AppSettingsScaffold(
        title = stringResource(R.string.label_lesson_start_notification),
        onBack = onBack,
        scrollState = rememberScrollState()
    ) {
        content()
    }
}

@Composable
internal fun LessonStartNotificationDetails(
    settings: SettingsEntity?,
    minutesBefore: String,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleLiveUpdates: (Boolean) -> Unit,
    onToggleProgressCountsDown: (Boolean) -> Unit,
    onUpdateLiveUpdateEarlyMinutes: (Int) -> Unit,
    onUpdateChipMode: (LessonStartNotificationChipMode) -> Unit,
    onMinutesBeforeChange: (String) -> Unit,
    exclusions: List<LessonNotificationExclusionEntity> = emptyList(),
    subjectSuggestions: List<String> = emptyList(),
    subjectTeacherCandidates: Map<String, List<String>> = emptyMap(),
    onAddExclusion: (String, String?, Boolean) -> Unit = { _, _, _ -> },
    onDeleteExclusion: (LessonNotificationExclusionEntity) -> Unit = {},
    allowExclusions: Boolean = true,
    legacy: Boolean = LocalUiDesignMode.current == UiDesignMode.MATERIAL_3
) {
    val context = LocalContext.current
    val enabled = settings?.lessonStartNotificationEnabled == true
    val liveUpdatesSupported = Build.VERSION.SDK_INT >= 36
    val liveUpdatesEnabled = liveUpdatesSupported && settings?.lessonStartNotificationLiveUpdatesEnabled != false
    val (notificationsEnabled, promotedNotificationsEnabled) =
        rememberNotificationPermissions(enabled, liveUpdatesSupported)
    val progressCountsDown = settings?.lessonStartNotificationProgressCountsDown == true
    val liveUpdateEarlyMinutes = settings?.lessonStartNotificationLiveUpdateEarlyMinutes ?: 0
    val chipMode = settings?.lessonStartNotificationChipMode ?: LessonStartNotificationChipMode.MINUTE_TEXT
    fun openNotificationSettings(action: String) {
        context.startActivity(Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }
    val openSystemSettings = { openNotificationSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS) }
    val openPromotionSettings = {
        openNotificationSettings(if (liveUpdatesSupported) Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS
            else Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    }
    if (legacy) {
        LegacyLessonStartNotificationSettingsContent(
            enabled, notificationsEnabled, promotedNotificationsEnabled, liveUpdatesEnabled, liveUpdatesSupported,
            progressCountsDown, liveUpdateEarlyMinutes, chipMode, minutesBefore, exclusions, subjectSuggestions,
            subjectTeacherCandidates, onToggleEnabled, openSystemSettings, openPromotionSettings, onToggleLiveUpdates,
            onToggleProgressCountsDown, onUpdateLiveUpdateEarlyMinutes, onUpdateChipMode, onMinutesBeforeChange,
            onAddExclusion, onDeleteExclusion, allowExclusions
        )
    } else {
        LessonStartNotificationSettingsContent(
            enabled, notificationsEnabled, promotedNotificationsEnabled, liveUpdatesEnabled, liveUpdatesSupported,
            progressCountsDown, liveUpdateEarlyMinutes, chipMode, minutesBefore, exclusions, subjectSuggestions,
            subjectTeacherCandidates, onToggleEnabled, openSystemSettings, openPromotionSettings, onToggleLiveUpdates,
            onToggleProgressCountsDown, onUpdateLiveUpdateEarlyMinutes, onUpdateChipMode, onMinutesBeforeChange,
            onAddExclusion, onDeleteExclusion, allowExclusions
        )
    }
}
