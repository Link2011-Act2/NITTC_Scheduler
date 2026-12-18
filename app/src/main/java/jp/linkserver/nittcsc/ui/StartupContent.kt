package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.SubcomposeLayoutState
import jp.linkserver.nittcsc.ui.components.AppLoadingIndicator

private const val StartupSliceNanos = 4_000_000L

@Composable
internal fun StartupContent(ready: Boolean, content: @Composable () -> Unit) {
    val layoutState = remember { SubcomposeLayoutState() }
    var prepared by remember { mutableStateOf(ready) }
    val currentContent by rememberUpdatedState(content)
    val screen = remember { @Composable { Box(Modifier.fillMaxSize()) { currentContent() } } }

    SubcomposeLayout(state = layoutState, modifier = Modifier.fillMaxSize()) { constraints ->
        val children = if (ready && prepared) {
            subcompose("screen", screen)
        } else {
            subcompose("loading") {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AppLoadingIndicator()
                }
            }
        }
        val child = children.single().measure(constraints)
        layout(child.width, child.height) { child.placeRelative(0, 0) }
    }

    LaunchedEffect(ready) {
        if (!ready || prepared) return@LaunchedEffect
        // 初回の画面構築を分割し、読み込み中のアニメーションにも描画時間を残す。
        val pending = layoutState.createPausedPrecomposition("screen", screen)
        try {
            do {
                withFrameNanos { }
                val start = System.nanoTime()
            } while (!pending.resume { System.nanoTime() - start >= StartupSliceNanos })
            pending.apply()
            prepared = true
        } finally {
            if (!prepared) pending.cancel()
        }
    }
}
