package jp.linkserver.nittcsc.ui

import android.content.Intent
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.InternalFeatureFlags
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.AttachmentStore
import jp.linkserver.nittcsc.data.LargeQrPackage
import jp.linkserver.nittcsc.data.QrShareSelection
import jp.linkserver.nittcsc.data.withoutAttachments
import jp.linkserver.nittcsc.logic.LargeQrFrames
import jp.linkserver.nittcsc.data.QrShareJson
import jp.linkserver.nittcsc.data.QrSharePayload
import jp.linkserver.nittcsc.data.QrShareSection
import jp.linkserver.nittcsc.logic.QrShareCodec
import jp.linkserver.nittcsc.logic.QrDisplaySpeed
import jp.linkserver.nittcsc.logic.QrShareException
import jp.linkserver.nittcsc.logic.QrShareFailure
import jp.linkserver.nittcsc.qr.qrWorkDirectory
import jp.linkserver.nittcsc.qr.QrShareMedia
import jp.linkserver.nittcsc.viewmodel.SchedulerUiState
import jp.linkserver.nittcsc.viewmodel.SchedulerViewModel
import jp.linkserver.pyrite.screen.PyriteNavigationDirection
import jp.linkserver.pyrite.screen.PyriteScreenTransition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class QrPage { HOME, SELECT, DISPLAY, SCAN }

internal fun qrFailureMessage(resources: android.content.res.Resources, exception: Exception): String = resources.getString(
    when ((exception as? QrShareException)?.failure) {
        QrShareFailure.VERSION -> R.string.qr_error_version
        QrShareFailure.TOO_LARGE -> R.string.qr_error_large
        QrShareFailure.DIFFERENT_TRANSFER -> R.string.qr_error_different
        QrShareFailure.DAMAGED -> R.string.qr_error_damaged
        QrShareFailure.SETTINGS -> R.string.qr_error_settings
        QrShareFailure.LESSON_REFERENCE -> R.string.qr_error_lesson_reference
        else -> R.string.qr_error_invalid
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrShareScreen(state: SchedulerUiState, viewModel: SchedulerViewModel, onBack: () -> Unit) {
    if (!InternalFeatureFlags.QR_SHARE_BETA) return
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var displaySpeed by remember { mutableStateOf(QrDisplaySpeed.STANDARD) }
    var page by remember { mutableStateOf(QrPage.HOME) }
    var pickerSection by remember { mutableStateOf<QrShareSection?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var payload by remember { mutableStateOf<QrSharePayload?>(null) }
    var sharedImage by remember(payload) { mutableStateOf<Pair<String, QrShareMedia.SharedImage>?>(null) }
    var frames by remember { mutableStateOf(emptyList<ImageBitmap>()) }
    var resumed by remember { mutableStateOf(false) }
    var imageJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var imageDialog by remember { mutableStateOf(false) }
    var imageProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var classLabel by remember { mutableStateOf("") }
    var choice by remember { mutableStateOf<QrAttachmentChoice?>(null) }
    var large by remember { mutableStateOf<LargeQrFrames.Sender?>(null) }
    var measuring by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false; imageJob?.cancel(); measuring?.cancel() }
    }
    DisposableEffect(large) {
        val current = large
        onDispose { current?.close() }
    }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - 7L * 86400000
            qrWorkDirectory(context).listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        }
    }
    fun prepare(selection: QrShareSelection, previous: QrAttachmentChoice? = null, include: Boolean = false) {
        if (busy) return
        busy = true
        error = null
        measuring = scope.launch {
            var prepared: LargeQrFrames.Sender? = null
            try {
                val data = viewModel.exportQrShare(selection)
                val sameSelection = previous != null && data.copy(createdAt = previous.data.createdAt) == previous.data
                if (data.formatVersion == 6 && !sameSelection) {
                    choice = withContext(Dispatchers.Default) { QrAttachmentChoice(selection, data, LargeQrPackage.layout(data)) }
                } else if (include && sameSelection) {
                    withContext(Dispatchers.IO) {
                        prepared = LargeQrPackage.pack(qrWorkDirectory(context), AttachmentStore(context), checkNotNull(previous).layout)
                    }
                    large = prepared
                    prepared = null
                    choice = null
                    frames = emptyList()
                    payload = data
                    page = QrPage.DISPLAY
                } else {
                    val small = if (data.formatVersion == 6) data.withoutAttachments() else data
                    frames = createQrDisplayFrames(small)
                    payload = small
                    large = null
                    choice = null
                    page = QrPage.DISPLAY
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { choice = null; error = qrFailureMessage(resources, e) }
            finally { prepared?.close(); busy = false; measuring = null }
        }
    }
    fun back() {
        if (measuring != null) { measuring?.cancel(); choice = null; return }
        if (busy) return
        large = null
        error = null
        if (pickerSection != null) pickerSection = null
        else if (page == QrPage.HOME) onBack() else page = QrPage.HOME
    }
    // 生成の中止と選択モードの解除は画面遷移ではない。HOME の戻る操作は親が担当する。
    val handleLocally = measuring != null || busy || pickerSection != null
    BackHandler(enabled = handleLocally) { back() }
    PyriteScreenTransition(
        targetState = page,
        backTarget = QrPage.HOME.takeUnless { handleLocally || page == it },
        onBack = ::back,
        isRoot = page == QrPage.HOME,
        recordingEnabled = page == QrPage.HOME,
        direction = { _, target ->
            if (target == QrPage.HOME) PyriteNavigationDirection.Backward else PyriteNavigationDirection.Forward
        },
        transitionSpec = { qrShareMotion(targetState == QrPage.HOME) }
    ) { visiblePage ->
        val currentPage = page == visiblePage
        if (visiblePage == QrPage.SCAN) {
            QrShareScanner(state, viewModel, onBusyChanged = { busy = it }, onBack = ::back, isCurrentPage = currentPage)
        } else {
            Scaffold(topBar = {
                TopAppBar(title = {
                    Text(pickerSection?.let { stringResource(R.string.qr_pick_title, stringResource(it.labelRes())) }
                        ?: stringResource(R.string.qr_title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }, navigationIcon = {
                    IconButton(onClick = ::back, enabled = !busy && currentPage) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.qr_back))
                    }
                })
            }) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
                    if (busy && page != QrPage.SCAN) {
                        CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(12.dp))
                        if (measuring != null) TextButton(onClick = { measuring?.cancel(); choice = null }) {
                            Text(stringResource(R.string.btn_cancel))
                        }
                    }
                    when (visiblePage) {
                        QrPage.HOME -> QrShareHomeScreen(
                            onShare = { page = QrPage.SELECT }, onRead = { page = QrPage.SCAN }, enabled = !busy && currentPage
                        )
                        QrPage.SELECT -> QrShareSelectionScreen(
                            state = state, busy = busy || !currentPage, picker = pickerSection,
                            onPick = { pickerSection = it }, onPickDone = { pickerSection = null },
                            modifier = Modifier.weight(1f)
                        ) { selection -> prepare(selection) }
                        QrPage.DISPLAY -> {
                            val active = currentPage && resumed && !imageDialog && !busy
                            val sender = large
                            if (sender == null) QrShareDisplay(frames, active, displaySpeed,
                                onSpeedChange = { displaySpeed = it }, onShareImage = { imageDialog = true })
                            else LargeQrDisplay(sender, active, displaySpeed, onSpeed = { displaySpeed = it },
                                onShareImage = { imageDialog = true })
                        }
                        QrPage.SCAN -> Unit
                    }
                }
            }
        }
    }
    choice?.takeUnless { busy }?.let { current ->
        AttachmentChoiceDialog(current,
            onChoice = { include -> prepare(current.selection, current, include) }, onDismiss = { choice = null })
    }
    if (imageDialog) {
        val imageCount by androidx.compose.runtime.produceState<Int?>(null, payload, classLabel, resumed) {
            value = null
            if (!resumed) return@produceState
            val item = payload ?: return@produceState
            kotlinx.coroutines.delay(120)
            value = withContext(Dispatchers.Default) {
                runCatching {
                    val data = item.copy(classLabel = classLabel.trim())
                    if (data.formatVersion == 6) {
                        val layout = LargeQrPackage.layout(data)
                        require(layout.supported)
                        LargeQrFrames.count(layout.size)
                    } else QrShareMedia.imageFrameCount(QrShareCodec.create(QrShareJson.encode(data), data.formatVersion))
                }.getOrDefault(0)
            }
        }
        AlertDialog(
            onDismissRequest = { imageJob?.cancel(); imageDialog = false },
            title = { Text(stringResource(R.string.qr_image_share)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(if (large != null) R.string.qrf_gif_label else R.string.qr_image_description))
                    OutlinedTextField(value = classLabel, onValueChange = { classLabel = it.take(60).replace("\n", "").replace("\r", "") },
                        label = { Text(stringResource(R.string.qr_class_label)) }, placeholder = { Text(stringResource(R.string.qr_class_hint)) }, singleLine = true, enabled = !busy)
                    imageCount?.takeIf { it > 0 }?.let { Text(stringResource(R.string.qrf_image_count, it)) }
                    if (large != null && imageCount == 0)
                        Text(stringResource(R.string.qrf_limit))
                    if (busy) {
                        CircularProgressIndicator()
                        imageProgress?.let { Text(stringResource(R.string.qr_image_progress, it.first, it.second)) }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = classLabel.isNotBlank() && !busy && (large == null || (imageCount ?: 0) > 0), onClick = {
                    if (busy) return@TextButton
                    val data = payload ?: return@TextButton
                    busy = true
                    imageProgress = null
                    error = null
                    imageJob = scope.launch {
                        try {
                            val label = classLabel.trim()
                            val shared = sharedImage?.takeIf { it.first == label }?.second
                                ?: QrShareMedia.createImage(context, data, label) { current, total ->
                                    withContext(Dispatchers.Main) { imageProgress = current to total }
                                }
                            sharedImage = label to shared
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = shared.mimeType
                                putExtra(Intent.EXTRA_STREAM, shared.uri)
                                clipData = android.content.ClipData.newUri(context.contentResolver, "QR", shared.uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, resources.getString(R.string.qr_image_share)))
                            imageDialog = false
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { imageDialog = false; error = resources.getString(R.string.qr_error_image) }
                        finally { busy = false; imageJob = null }
                    }
                }) { Text(stringResource(R.string.qr_share)) }
            },
            dismissButton = { TextButton(onClick = { imageJob?.cancel(); imageDialog = false }) { Text(stringResource(R.string.qr_cancel)) } }
        )
    }
}

@Composable
private fun QrShareDisplay(frames: List<ImageBitmap>, active: Boolean, speed: QrDisplaySpeed,
    onSpeedChange: (QrDisplaySpeed) -> Unit, onShareImage: () -> Unit) {
    var index by remember(frames) { mutableIntStateOf(0) }
    val frame = frames.getOrNull(index)
    LaunchedEffect(frames, active, speed) {
        if (frames.size > 1 && active) {
            // 生成済み画像を繰り返し表示する。再生中は画像生成を行わない。
            while (true) {
                delay(speed.frameIntervalMs)
                index = (index + 1) % frames.size
            }
        }
    }
    QrDisplayContent(frame, index, frames.size, active, speed, onSpeedChange, onShareImage)
}

@Composable
internal fun QrDisplayContent(frame: ImageBitmap?, index: Int, total: Int, active: Boolean, speed: QrDisplaySpeed,
    onSpeedChange: (QrDisplaySpeed) -> Unit, onShareImage: () -> Unit, controls: @Composable () -> Unit = {}) {
    val view = LocalView.current
    DisposableEffect(view, active) {
        val previous = view.keepScreenOn
        if (active) view.keepScreenOn = true
        onDispose { if (active) view.keepScreenOn = previous }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.qr_display_description))
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            frame?.let { Image(it, contentDescription = stringResource(R.string.qr_part_number, index + 1, total), modifier = Modifier.fillMaxSize(), filterQuality = FilterQuality.None) }
                ?: CircularProgressIndicator()
        }
        if (frame != null) Text(stringResource(R.string.qr_part_number, index + 1, total), style = MaterialTheme.typography.titleMedium)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.qr_display_speed), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.qr_display_speed_description),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            QrDisplaySpeedSelector(speed, enabled = active, onSpeedChange = onSpeedChange)
        }
        Button(onClick = onShareImage, enabled = active && frame != null, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.qr_image_share))
        }
        controls()
    }
}

private suspend fun createQrDisplayFrames(payload: QrSharePayload): List<ImageBitmap> =
    withContext(Dispatchers.Default) {
        val encoded = QrShareCodec.create(QrShareJson.encode(payload), payload.formatVersion).cameraFrames()
        QrShareMedia.displayBitmaps(encoded).map { it.asImageBitmap() }
    }
