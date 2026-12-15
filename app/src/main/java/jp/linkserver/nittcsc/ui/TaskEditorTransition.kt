package jp.linkserver.nittcsc.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import jp.linkserver.pyrite.screen.PyriteNavigationDirection
import jp.linkserver.pyrite.screen.PyriteScreenTransition

@Composable
internal fun TaskEditorTransition(
    visible: Boolean,
    blocked: Boolean,
    onBack: () -> Unit,
    content: @Composable (Boolean) -> Unit
) {
    val states = rememberSaveableStateHolder()
    // 別の課題・予定を開くときに終了した編集セッションの入力を復元しない。
    LaunchedEffect(visible) { if (!visible) states.removeState(true) }
    PyriteScreenTransition(
        targetState = visible,
        backTarget = false.takeIf { visible && !blocked },
        onBack = onBack,
        stateHolder = states,
        direction = { _, entering ->
            if (entering) PyriteNavigationDirection.Forward else PyriteNavigationDirection.Backward
        },
        transitionSpec = {
            if (targetState) {
                slideInHorizontally { it } + fadeIn() togetherWith
                    slideOutHorizontally { -it / 3 } + fadeOut()
            } else {
                slideInHorizontally { -it / 3 } + fadeIn() togetherWith
                    slideOutHorizontally { it } + fadeOut()
            }
        },
        content = content
    )
}
