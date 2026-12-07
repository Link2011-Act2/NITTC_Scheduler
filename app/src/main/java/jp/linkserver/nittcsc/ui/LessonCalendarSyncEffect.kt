package jp.linkserver.nittcsc.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay

@Composable
internal fun rememberLessonCalendarSync(
    ready: Boolean,
    syncEnabled: Boolean,
    exportChanges: List<Any?>,
    readPermission: () -> Boolean,
    sync: suspend () -> Unit
): () -> Unit {
    var permissionGranted by remember { mutableStateOf(readPermission()) }
    val currentReadPermission by rememberUpdatedState(readPermission)
    val refreshPermission = remember { { permissionGranted = currentReadPermission() } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshPermission() }

    LaunchedEffect(ready, syncEnabled, exportChanges, permissionGranted) {
        if (!ready || !permissionGranted) return@LaunchedEffect
        delay(500)
        if (currentReadPermission()) sync()
    }
    return refreshPermission
}
