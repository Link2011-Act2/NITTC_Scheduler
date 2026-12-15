package jp.linkserver.nittcsc.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import jp.linkserver.pyrite.screen.PyriteNavigationDirection
import jp.linkserver.pyrite.screen.PyriteScreenTransition

internal enum class SettingsDestination { OVERVIEW, LESSON, EXAM, SPECIAL, LESSON_NOTIFICATIONS }

internal fun settingsNavigationDirection(initial: SettingsDestination, target: SettingsDestination): PyriteNavigationDirection =
    if (initial != SettingsDestination.OVERVIEW && target == SettingsDestination.OVERVIEW)
        PyriteNavigationDirection.Backward else PyriteNavigationDirection.Forward

/** 設定内のモーション・クリッピング・画面別の保存領域はPyriteに委ねる。 */
@Composable
internal fun SettingsNavigationHost(
    destination: SettingsDestination,
    onNavigate: (SettingsDestination) -> Unit,
    recordOverview: Boolean = true,
    content: @Composable (SettingsDestination, (SettingsDestination) -> Unit) -> Unit
) {
    val stateHolder = rememberSaveableStateHolder()
    val rendered = remember { mutableIntStateOf(0) }
    val requested = remember(destination) { mutableStateOf(false) }
    val blocked = {
        requested.value || rendered.intValue != destination.mask
    }
    val navigate: (SettingsDestination) -> Unit = { target ->
        if (target != destination && !blocked()) {
            requested.value = true
            onNavigate(target)
        }
    }
    val overview = destination == SettingsDestination.OVERVIEW
    PyriteScreenTransition(
        targetState = destination,
        backTarget = SettingsDestination.OVERVIEW.takeUnless { overview },
        onBack = { navigate(SettingsDestination.OVERVIEW) },
        isRoot = overview,
        recordingEnabled = overview && recordOverview,
        direction = ::settingsNavigationDirection,
        contentKey = { it.name },
        stateHolder = stateHolder
    ) { screen ->
        // 退出画面の破棄はPyriteの実際の遷移完了に従う。別のTransitionやタイマーは作らない。
        DisposableEffect(screen) {
            rendered.intValue = rendered.intValue or screen.mask
            onDispose { rendered.intValue = rendered.intValue and screen.mask.inv() }
        }
        Box(Modifier.testTag("settings-page-${screen.name}")) { content(screen, navigate) }
    }
    BlockBackDuringNavigation(blocked)
}

// 各キーの表示は一度だけ。遷移先だけが残った時点で操作を再開する。
private val SettingsDestination.mask get() = 1 shl ordinal

@Composable
private fun BlockBackDuringNavigation(blocked: () -> Boolean) {
    BackHandler(enabled = blocked()) { }
}
