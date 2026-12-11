package jp.linkserver.nittcsc.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.logic.LargeQrFrames
import jp.linkserver.nittcsc.logic.QrDisplaySpeed
import jp.linkserver.nittcsc.qr.QrShareMedia
import kotlinx.coroutines.*

internal data class QrAttachmentChoice(val selection: QrShareSelection, val data: QrSharePayload,
    val layout: LargeQrPackage.Layout)

@Composable
internal fun AttachmentChoiceDialog(choice: QrAttachmentChoice, onChoice: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val layout = choice.layout
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.qrf_title)) },
        text = {
            Text(if (layout.supported) stringResource(R.string.qrf_prompt,
                Formatter.formatShortFileSize(context, layout.size), LargeQrFrames.fastLoopSeconds(layout.size))
            else stringResource(R.string.qrf_limit), modifier = Modifier.verticalScroll(rememberScrollState()))
        }, confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onChoice(false) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.qrf_exclude)) }
                FilledTonalButton(onClick = { onChoice(true) }, enabled = layout.supported, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.qrf_include))
                }
            }
        })
}

@Composable
internal fun LargeQrDisplay(sender: LargeQrFrames.Sender, active: Boolean, speed: QrDisplaySpeed,
    onSpeed: (QrDisplaySpeed) -> Unit, onShareImage: () -> Unit) {
    var index by remember(sender) { mutableIntStateOf(0) }
    var jump by remember(sender) { mutableStateOf("") }
    var playing by remember(sender) { mutableStateOf(true) }
    var shown by remember(sender) { mutableStateOf<Pair<Int, androidx.compose.ui.graphics.ImageBitmap>?>(null) }
    var failed by remember(sender) { mutableStateOf(false) }
    LaunchedEffect(sender, index, active, speed, playing) {
        if (!active) return@LaunchedEffect
        val requested = index
        val started = android.os.SystemClock.uptimeMillis()
        try {
            if (shown?.first != requested) {
                val bitmap = withContext(Dispatchers.Default) { QrShareMedia.nativeQrBitmap(sender.frame(requested)).asImageBitmap() }
                shown = requested to bitmap
            }
            failed = false
            if (playing && sender.total > 1) {
                delay((speed.frameIntervalMs - (android.os.SystemClock.uptimeMillis() - started)).coerceAtLeast(1L))
                index = (requested + 1) % sender.total
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    QrDisplayContent(shown?.second, shown?.first ?: 0, sender.total, active, speed, onSpeed, onShareImage) {
        if (failed) Text(stringResource(R.string.qr_error_image), color = MaterialTheme.colorScheme.error)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = active, onClick = { playing = !playing }) {
                Text(stringResource(if (playing) R.string.qrf_pause else R.string.qrf_play))
            }
            OutlinedTextField(jump, { jump = it.filter(Char::isDigit).take(6) }, Modifier.weight(1f),
                label = { Text(stringResource(R.string.qrf_frame)) }, singleLine = true)
            TextButton(onClick = { index = jump.toInt() - 1; playing = false }, enabled = active && jump.toIntOrNull() in 1..sender.total) {
                Text(stringResource(R.string.qrf_jump))
            }
        }
    }
}
