package jp.linkserver.nittcsc.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import jp.linkserver.pyrite.screen.PyriteScreenTransition
import jp.linkserver.pyrite.screen.defaultScreenMotion

/** 一覧と編集も同じホストで遷移し、設定・通知などが上に開いた間は編集状態を残す。 */
@Composable
internal fun SchedulerScreenTransition(
    screens: List<String>,
    backBlocked: Boolean,
    onBack: () -> Unit,
    content: @Composable (String) -> Unit
) {
    val states = rememberSaveableStateHolder()
    val current = screens.first()
    val editing = TASK_EDITOR in screens
    // 別の課題・予定を開くときに終了した編集セッションの入力を復元しない。
    LaunchedEffect(editing) { if (!editing) states.removeState(true) }
    PyriteScreenTransition(
        targetState = current,
        backTarget = screens.getOrNull(1)?.takeUnless { backBlocked },
        onBack = onBack,
        isRoot = current == "main",
        // 旧編集ホストと同じ保存キーを使い、通常画面のキーは変更しない。
        contentKey = { if (it == TASK_EDITOR) true else it },
        stateHolder = states,
        direction = ::schedulerNavigationDirection,
        transitionSpec = {
            when {
                initialState == "main" && targetState == TASK_EDITOR ->
                    slideInHorizontally { it } + fadeIn() togetherWith
                        slideOutHorizontally { -it / 3 } + fadeOut()
                initialState == TASK_EDITOR && targetState == "main" ->
                    slideInHorizontally { -it / 3 } + fadeIn() togetherWith
                        slideOutHorizontally { it } + fadeOut()
                else -> defaultScreenMotion(::schedulerNavigationDirection)
            }
        },
        content = content
    )
}
