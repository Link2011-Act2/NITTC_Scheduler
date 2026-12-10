package jp.linkserver.nittcsc.ui

import android.content.ClipData
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.logic.LargeQrFrames
import jp.linkserver.nittcsc.logic.QrDisplaySpeed
import jp.linkserver.nittcsc.logic.QrShareCodec
import jp.linkserver.nittcsc.qr.QrShareMedia
import jp.linkserver.nittcsc.qr.LargeQrGif
import kotlinx.coroutines.*
import java.io.File

internal data class QrAttachmentChoice(val selection: QrShareSelection, val data: QrSharePayload,
    val layout: LargeQrPackage.Layout, val smallScreen: Int?, val smallImage: Int?, val smallBytes: Int?) {
    companion object {
        fun create(selection: QrShareSelection, data: QrSharePayload): QrAttachmentChoice {
            val small = data.withoutAttachments()
            val transfer = runCatching { QrShareCodec.create(QrShareJson.encode(small), small.formatVersion) }.getOrNull()
            val screen = transfer?.cameraFrames()?.size
            val image = transfer?.let(QrShareMedia::imageFrameCount)
            return QrAttachmentChoice(selection, data, LargeQrPackage.layout(data), screen, image, transfer?.compressed?.size)
        }
    }
}

@Composable
internal fun AttachmentChoiceDialog(choice: QrAttachmentChoice, speed: QrDisplaySpeed, onSpeed: (QrDisplaySpeed) -> Unit,
    onChoice: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val size = choice.layout.size
    val total = runCatching { LargeQrFrames.count(size) }.getOrNull()?.takeIf { choice.layout.supported }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.qrf_title)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.qrf_prompt))
            Text(stringResource(R.string.qrf_count, choice.data.attachmentRefs.size))
            if (total != null) Text(stringResource(R.string.qrf_with, Formatter.formatShortFileSize(context, size),
                total, total * speed.frameIntervalMs / 1000.0))
            else Text(stringResource(R.string.qrf_limit))
            if (choice.smallScreen != null) Text(stringResource(R.string.qrf_without,
                Formatter.formatShortFileSize(context, choice.smallBytes!!.toLong()), choice.smallScreen,
                choice.smallImage ?: 0, choice.smallScreen * speed.frameIntervalMs / 1000.0))
            QrDisplaySpeedSelector(speed, enabled = true, onSpeedChange = onSpeed)
            Text(stringResource(R.string.qrf_privacy), style = MaterialTheme.typography.bodySmall)
        } }, confirmButton = { Column(horizontalAlignment = Alignment.End) {
            TextButton(onClick = { onChoice(false) }, enabled = choice.smallScreen != null) { Text(stringResource(R.string.qrf_exclude)) }
            TextButton(onClick = { onChoice(true) }, enabled = total != null) { Text(stringResource(R.string.qrf_include)) }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
        } })
}

@Composable
internal fun LargeQrDisplay(sender: LargeQrFrames.Sender, speed: QrDisplaySpeed, onSpeed: (QrDisplaySpeed) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var index by remember(sender) { mutableIntStateOf(0) }
    var jump by remember(sender) { mutableStateOf("") }
    var playing by remember { mutableStateOf(true) }
    var image by remember(sender) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var drawn by remember(sender) { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var gifJob by remember { mutableStateOf<Job?>(null) }
    var gifProgress by remember { mutableIntStateOf(0) }
    val view = LocalView.current
    DisposableEffect(view) {
        val initial = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = initial }
    }
    LaunchedEffect(sender, index, speed, playing, gifJob != null) {
        try {
            val start = android.os.SystemClock.elapsedRealtime()
            val bitmap = withContext(Dispatchers.Default) { QrShareMedia.nativeQrBitmap(sender.frame(index)).asImageBitmap() }
            drawn = index
            image = bitmap
            if (playing && gifJob == null) {
                delay((speed.frameIntervalMs - (android.os.SystemClock.elapsedRealtime() - start)).coerceAtLeast(16))
                index = (index + 1) % sender.total
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        image?.let { Image(it, stringResource(R.string.qr_part_number, drawn + 1, sender.total),
            Modifier.fillMaxWidth().aspectRatio(1f), filterQuality = FilterQuality.None) }
        Text(stringResource(R.string.qr_part_number, drawn + 1, sender.total))
        QrDisplaySpeedSelector(speed, enabled = true, onSpeedChange = onSpeed)
        TextButton(onClick = { playing = !playing }) { Text(stringResource(if (playing) R.string.qrf_pause else R.string.qrf_play)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(jump, { jump = it.filter(Char::isDigit).take(6) }, Modifier.weight(1f),
                label = { Text(stringResource(R.string.qrf_frame)) }, singleLine = true)
            TextButton(onClick = { index = jump.toInt() - 1; playing = false }, enabled = jump.toIntOrNull() in 1..sender.total) {
                Text(stringResource(R.string.qrf_jump))
            }
        }
        if (gifJob != null) {
            Text(stringResource(R.string.qr_image_progress, gifProgress, sender.total))
            TextButton(onClick = { gifJob?.cancel() }) { Text(stringResource(R.string.btn_cancel)) }
        } else {
            Text(stringResource(R.string.qrf_gif_cost), style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                if (gifJob != null) return@Button
                gifProgress = 0
                gifJob = scope.launch {
                    try {
                        val uri = LargeQrGif.write(context, sender) { gifProgress = it }
                        val send = Intent(Intent.ACTION_SEND).setType("image/gif").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        send.clipData = ClipData.newRawUri("QR", uri)
                        context.startActivity(Intent.createChooser(send, null))
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
                    finally { gifJob = null }
                }
            }) { Text(stringResource(R.string.qrf_share_gif)) }
        }
        if (failed) Text(stringResource(R.string.qr_error_image))
    }
}

internal fun qrWorkDirectory(context: android.content.Context): File =
    File(context.cacheDir, "qr-large").apply { check(isDirectory || mkdirs()) }
