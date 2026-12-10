package jp.linkserver.nittcsc.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

@Composable
internal fun rememberNotificationPermissions(enabled: Boolean, supportsLiveUpdates: Boolean): Pair<Boolean, Boolean> {
    val context = LocalContext.current
    val manager = remember(context) { NotificationManagerCompat.from(context) }
    fun read() = manager.areNotificationsEnabled() to
        (supportsLiveUpdates && runCatching { manager.canPostPromotedNotifications() }.getOrDefault(false))
    var permissions by remember(manager, supportsLiveUpdates) { mutableStateOf(read()) }
    LaunchedEffect(enabled) { permissions = read() }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, manager, supportsLiveUpdates) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissions = read()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return permissions
}

@Composable
internal fun SaveNotificationMinutesAfterEditing(text: String, saved: Int?, onSave: (Int) -> Unit) {
    val save by rememberUpdatedState(onSave)
    LaunchedEffect(text, saved) {
        delay(500)
        val minutes = text.toIntOrNull()?.coerceIn(0, 360) ?: return@LaunchedEffect
        if (minutes != (saved ?: 10)) save(minutes)
    }
}
