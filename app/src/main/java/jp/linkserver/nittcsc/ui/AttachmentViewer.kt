package jp.linkserver.nittcsc.ui

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.github.panpf.zoomimage.ZoomImageView
import com.github.panpf.zoomimage.subsampling.ImageSource
import com.github.panpf.zoomimage.subsampling.fromFile
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.AttachmentStore
import jp.linkserver.nittcsc.data.TaskAttachment
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AttachmentViewer(ref: TaskAttachment, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { AttachmentStore(context) }
    val file = remember(ref) { store.file(ref) }
    var searchOpen by rememberSaveable(ref.sha256) { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(topBar = {
            TopAppBar(title = { Text(ref.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back))
                } }, actions = {
                    if (ref.isPdf) IconButton(onClick = { searchOpen = !searchOpen }) {
                        Icon(Icons.Filled.Search, stringResource(R.string.attach_search))
                    }
                    IconButton(onClick = {
                        try {
                            val uri = store.shareUri(ref)
                            val send = Intent(Intent.ACTION_SEND).setType(ref.mime)
                                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            send.clipData = ClipData.newRawUri(ref.name, uri)
                            context.startActivity(Intent.createChooser(send, null))
                        } catch (_: Exception) { Toast.makeText(context, R.string.attach_no_app, Toast.LENGTH_SHORT).show() }
                    }) { Icon(Icons.Filled.Share, stringResource(R.string.attach_share)) }
                })
        }) { padding ->
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                if (ref.isPdf) PdfContent(file, searchOpen) else {
                    var loaded by remember(ref) { mutableStateOf(false) }
                    val preview by produceState<android.graphics.Bitmap?>(null, ref) {
                        value = withContext(Dispatchers.IO) { runCatching { attachmentThumbnail(context, file, ref, 1024) }.getOrNull() }
                        loaded = true
                    }
                    val bitmap = preview
                    if (bitmap != null) AndroidView(modifier = Modifier.fillMaxSize(), factory = {
                        ZoomImageView(it).apply {
                            contentDescription = ref.name
                            setImageBitmap(bitmap)
                            setSubsamplingImage(ImageSource.fromFile(file))
                        }
                    }) else if (loaded) Text(stringResource(R.string.attach_no_app)) else CircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
private fun PdfContent(file: File, searchOpen: Boolean) {
    val context = LocalContext.current
    var document by remember(file) { mutableStateOf<AttachmentPdfDocument?>(null) }
    var failed by remember(file) { mutableStateOf(false) }
    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            try {
                val opened = AttachmentPdfDocument(context, file)
                try {
                    require(opened.count > 0)
                    document = opened
                    awaitCancellation()
                } finally { withContext(NonCancellable) { opened.close() } }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
        }
    }
    val pdf = document
    if (failed) { Text(stringResource(R.string.attach_pdf_error)); return }
    if (pdf == null) { CircularProgressIndicator(); return }
    val list = rememberLazyListState()
    var query by rememberSaveable(file.path) { mutableStateOf("") }
    var result by remember(query, searchOpen, file) { mutableStateOf<PdfSearch?>(null) }
    var searchFailed by remember(query, searchOpen, file) { mutableStateOf(false) }
    var selected by remember(query, searchOpen) { mutableIntStateOf(0) }
    val hits = result?.hits.orEmpty()
    val hitsByPage = remember(result) { hits.groupBy { it.page } }
    LaunchedEffect(file, query, searchOpen) {
        if (query.isBlank() || !searchOpen) return@LaunchedEffect
        delay(250)
        try {
            val found = searchAttachmentPdf(context, file, query)
            result = found
            found.hits.firstOrNull()?.let { list.scrollToItem(it.page) }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { searchFailed = true }
    }
    fun move(delta: Int) {
        if (hits.isEmpty()) return
        selected = Math.floorMod(selected + delta, hits.size)
        list.requestScrollToItem(hits[selected].page)
    }
    var zoom by rememberSaveable(file.path) { mutableFloatStateOf(1f) }
    Column(Modifier.fillMaxSize()) {
        if (searchOpen) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                    label = { Text(stringResource(R.string.attach_search)) })
                IconButton(onClick = { move(-1) }, enabled = hits.isNotEmpty()) {
                    Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.attach_previous))
                }
                IconButton(onClick = { move(1) }, enabled = hits.isNotEmpty()) {
                    Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.attach_next))
                }
            }
            if (query.isNotBlank()) {
                Text(when {
                    searchFailed -> stringResource(R.string.attach_search_error)
                    result == null -> stringResource(R.string.attach_searching)
                    result?.hasText == false -> stringResource(R.string.attach_no_text)
                    else -> stringResource(R.string.attach_matches, if (hits.isEmpty()) 0 else selected + 1, hits.size)
                }, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth * zoom
            val renderWidth = with(LocalDensity.current) { maxWidth.roundToPx() } * (if (zoom < 1.6f) 1 else 2)
            Box(Modifier.fillMaxSize().pointerInput(file) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 4f)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }.horizontalScroll(rememberScrollState())) {
                LazyColumn(state = list, modifier = Modifier.width(width).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(pdf.count, key = { it }) { index ->
                        PdfPageView(pdf, index, renderWidth, hitsByPage[index].orEmpty(), hits.getOrNull(selected))
                    }
                }
            }
            PdfPageScroller(list, pdf.count)
        }
    }
}

@Composable
private fun PdfPageView(pdf: AttachmentPdfDocument, index: Int, width: Int, hits: List<PdfHit>, selected: PdfHit?) {
    var preview by remember(pdf, index) { mutableStateOf<PdfPreview?>(null) }
    var failed by remember(pdf, index) { mutableStateOf(false) }
    LaunchedEffect(pdf, index, width) {
        try { preview = pdf.render(index, width) } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    val current = preview
    Box(Modifier.fillMaxWidth().aspectRatio(current?.aspect ?: 0.707f).background(Color.White), contentAlignment = Alignment.Center) {
        if (current != null) {
            Image(current.image.asImageBitmap(), stringResource(R.string.attach_page, index + 1),
                Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            if (hits.isNotEmpty()) Canvas(Modifier.fillMaxSize()) {
                for (hit in hits) for (r in hit.areas) {
                    val color = if (hit === selected) Color(0xffffa000) else Color.Yellow
                    drawRect(color.copy(alpha = 0.48f), Offset(r.left * size.width, r.top * size.height),
                        Size(r.width() * size.width, r.height() * size.height))
                }
            }
        } else if (failed) Text(stringResource(R.string.attach_pdf_error), color = Color.DarkGray)
        else CircularProgressIndicator()
    }
}

@Composable
private fun BoxWithConstraintsScope.PdfPageScroller(list: LazyListState, count: Int) {
    val page = if (!list.canScrollForward && list.canScrollBackward) count - 1 else list.firstVisibleItemIndex
    var dragging by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(true) }
    val access = LocalContext.current.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
    LaunchedEffect(list.isScrollInProgress, page, dragging) {
        visible = true
        if (!list.isScrollInProgress && !dragging && access?.isEnabled != true) { delay(2000); visible = false }
    }
    Text("${page + 1} / $count", Modifier.align(Alignment.BottomCenter).background(MaterialTheme.colorScheme.surface)
        .padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium)
    if (count <= 1 || !visible) return
    val travel = with(LocalDensity.current) { (maxHeight - 48.dp).toPx().coerceAtLeast(1f) }
    val label = stringResource(R.string.attach_page_scroll)
    Row(Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (page.toFloat() / (count - 1) * travel).roundToInt()) },
        verticalAlignment = Alignment.CenterVertically) {
        if (dragging) Surface(shape = MaterialTheme.shapes.small) { Text("${page + 1} / $count", Modifier.padding(6.dp)) }
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(48.dp).semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(page.toFloat(), 0f..(count - 1).toFloat())
                setProgress { value -> list.requestScrollToItem(value.roundToInt().coerceIn(0, count - 1)); true }
            }.pointerInput(list, count, travel) {
                var position = 0f
                detectVerticalDragGestures(onDragStart = {
                    dragging = true
                    position = (if (!list.canScrollForward && list.canScrollBackward) count - 1 else list.firstVisibleItemIndex).toFloat()
                }, onDragEnd = { dragging = false }, onDragCancel = { dragging = false }) { change, dy ->
                    change.consume()
                    position = (position + dy / travel * (count - 1)).coerceIn(0f, (count - 1).toFloat())
                    list.requestScrollToItem(position.roundToInt())
                }
            }) {
            Box(contentAlignment = Alignment.Center) { Text("↕", style = MaterialTheme.typography.titleLarge) }
        }
    }
}
