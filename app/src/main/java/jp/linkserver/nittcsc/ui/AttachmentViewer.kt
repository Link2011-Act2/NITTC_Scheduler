package jp.linkserver.nittcsc.ui

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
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
import jp.linkserver.nittcsc.logic.PdfScrollGeometry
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
    Dialog(onDismissRequest = { if (searchOpen) searchOpen = false else onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(topBar = {
            TopAppBar(title = { Text(ref.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back))
                } }, actions = {
                    if (ref.isPdf) IconButton(onClick = { searchOpen = !searchOpen }) {
                        Icon(Icons.Filled.Search, stringResource(if (searchOpen) R.string.attach_close_search else R.string.attach_search))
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
internal fun PdfContent(file: File, searchOpen: Boolean, list: LazyListState = rememberLazyListState()) {
    val context = LocalContext.current
    var document by remember(file) { mutableStateOf<Pair<AttachmentPdfDocument, FloatArray>?>(null) }
    var failed by remember(file) { mutableStateOf(false) }
    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            try {
                val opened = AttachmentPdfDocument(context, file)
                try {
                    document = opened to opened.pageAspects()
                    awaitCancellation()
                } finally { withContext(NonCancellable) { opened.close() } }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
        }
    }
    val ready = document
    if (failed) { Text(stringResource(R.string.attach_pdf_error)); return }
    if (ready == null) { CircularProgressIndicator(); return }
    val (pdf, aspects) = ready
    var query by rememberSaveable(file.path) { mutableStateOf("") }
    var result by remember(query, searchOpen, file) { mutableStateOf<PdfSearch?>(null) }
    var searchFailed by remember(query, searchOpen, file) { mutableStateOf(false) }
    var selected by rememberSaveable(file.path, query, searchOpen) { mutableIntStateOf(0) }
    val hits = result?.hits.orEmpty()
    val hitsByPage = remember(result) { hits.groupBy { it.page } }
    LaunchedEffect(file, query, searchOpen) {
        if (query.isBlank() || !searchOpen) return@LaunchedEffect
        delay(250)
        try {
            val found = searchAttachmentPdf(context, file, query)
            result = found
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { searchFailed = true }
    }
    fun move(delta: Int) {
        if (hits.isEmpty()) return
        selected = Math.floorMod(selected + delta, hits.size)
    }
    val zoom = rememberSaveable(file.path) { mutableFloatStateOf(1f) }
    val horizontal = rememberSaveable(file.path) { mutableFloatStateOf(0f) }
    Column(Modifier.fillMaxSize()) {
        if (searchOpen) {
            val searchLabel = stringResource(R.string.attach_search)
            val focus = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(Unit) { focus.requestFocus() }
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = searchLabel },
                    shape = CircleShape, singleLine = true,
                    placeholder = { Text(stringResource(R.string.attach_search)) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = if (query.isEmpty()) null else {{
                        IconButton(onClick = { query = ""; focus.requestFocus() }) {
                            Icon(Icons.Filled.Clear, stringResource(R.string.attach_clear_search))
                        }
                    }},
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }))
                if (query.isNotBlank()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(when {
                        searchFailed -> stringResource(R.string.attach_search_error)
                        result == null -> stringResource(R.string.attach_searching)
                        result?.hasText == false -> stringResource(R.string.attach_no_text)
                        hits.isEmpty() -> stringResource(R.string.attach_no_matches)
                        else -> stringResource(R.string.attach_matches, selected + 1, hits.size)
                    }, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = { keyboard?.hide(); move(-1) }, enabled = hits.isNotEmpty()) {
                        Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.attach_previous))
                    }
                    IconButton(onClick = { keyboard?.hide(); move(1) }, enabled = hits.isNotEmpty()) {
                        Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.attach_next))
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val gap = with(density) { 6.dp.roundToPx() }
            val viewport = remember(aspects, constraints.maxWidth, gap, list) {
                PdfViewport(aspects, constraints.maxWidth.coerceAtLeast(1), gap, list, zoom, horizontal)
            }
            val geometry = viewport.geometry
            SideEffect { viewport.onGeometryApplied(geometry) }
            val hit = hits.getOrNull(selected)
            LaunchedEffect(viewport, hit) {
                if (hit != null) {
                    viewport.stopMotion()
                    val area = hit.areas.firstOrNull()
                    val height = list.layoutInfo.viewportSize.height
                    val offset = ((area?.centerY() ?: 0f) * geometry.height(hit.page) - height / 2f).roundToInt()
                    list.scrollToItem(hit.page, offset.coerceAtLeast(0))
                    if (area != null) viewport.scrollX(area.centerX() * geometry.width - constraints.maxWidth / 2f)
                }
            }
            val highResolution = zoom.floatValue >= 1.6f
            var renderWidth by remember(viewport) { mutableIntStateOf(constraints.maxWidth.coerceAtMost(2048)) }
            LaunchedEffect(viewport, highResolution, viewport.transforming) {
                if (viewport.transforming) return@LaunchedEffect
                delay(100)
                renderWidth = (constraints.maxWidth * (if (highResolution) 2 else 1)).coerceAtMost(2048)
            }
            Box(Modifier.fillMaxSize().clipToBounds().pdfGestures(viewport)) {
                LazyColumn(state = list, modifier = Modifier.fillMaxHeight().layout { measurable, bounds ->
                    val page = measurable.measure(bounds.copy(minWidth = geometry.width, maxWidth = geometry.width))
                    layout(bounds.maxWidth, page.height) { page.place(-viewport.x.roundToInt(), 0) }
                },
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(pdf.count, key = { it }) { index ->
                        PdfPageView(pdf, index, renderWidth, with(density) { geometry.height(index).toDp() }, hitsByPage[index].orEmpty(), hit)
                    }
                }
            }
            PdfPageScroller(list, geometry, viewport.transforming, viewport::stopMotion)
        }
    }
}

@Composable
private fun PdfPageView(pdf: AttachmentPdfDocument, index: Int, width: Int, height: androidx.compose.ui.unit.Dp, hits: List<PdfHit>, selected: PdfHit?) {
    var preview by remember(pdf, index) { mutableStateOf<PdfPreview?>(null) }
    var failed by remember(pdf, index) { mutableStateOf(false) }
    LaunchedEffect(pdf, index, width) {
        try { preview = pdf.render(index, width) } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    val current = preview
    Box(Modifier.fillMaxWidth().height(height).background(Color.White), contentAlignment = Alignment.Center) {
        if (current != null) {
            Image(current.image.asImageBitmap(), stringResource(R.string.attach_page, index + 1),
                Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            val selectedColor = MaterialTheme.colorScheme.primary
            if (hits.isNotEmpty()) Canvas(Modifier.fillMaxSize()) {
                for (hit in hits) for (r in hit.areas) {
                    val top = Offset(r.left * size.width, r.top * size.height)
                    val bounds = Size(r.width() * size.width, r.height() * size.height)
                    val currentHit = hit === selected
                    drawRect((if (currentHit) selectedColor else Color.Yellow).copy(alpha = 0.38f), top, bounds)
                    if (currentHit) drawRect(selectedColor, top, bounds,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                }
            }
        } else if (failed) Text(stringResource(R.string.attach_pdf_error), color = Color.DarkGray)
        else CircularProgressIndicator()
    }
}

@Composable
private fun BoxWithConstraintsScope.PdfPageScroller(list: LazyListState, geometry: PdfScrollGeometry, transforming: Boolean, stopMotion: () -> Unit) {
    val count = geometry.count
    val viewport = constraints.maxHeight
    fun fraction() = geometry.fraction(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, viewport)

    val page = if (!list.canScrollForward && list.canScrollBackward) count - 1 else list.firstVisibleItemIndex
    var dragging by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(true) }
    val access = LocalContext.current.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
    LaunchedEffect(list.isScrollInProgress, page, dragging, transforming) {
        visible = true
        if (!list.isScrollInProgress && !dragging && !transforming && access?.isEnabled != true) { delay(2000); visible = false }
    }
    Text("${page + 1} / $count", Modifier.align(Alignment.BottomCenter).background(MaterialTheme.colorScheme.surface)
        .padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium)
    if (geometry.distance(viewport) == 0L || !visible) return
    val travel = with(LocalDensity.current) { (maxHeight - 48.dp).toPx().coerceAtLeast(1f) }
    val label = stringResource(R.string.attach_page_scroll)
    Row(Modifier.align(AbsoluteAlignment.TopRight).offset { IntOffset(0, (fraction() * travel).roundToInt()) },
        verticalAlignment = Alignment.CenterVertically) {
        if (dragging) Surface(shape = MaterialTheme.shapes.small) { Text("${page + 1} / $count", Modifier.padding(6.dp)) }
        Surface(shape = AbsoluteRoundedCornerShape(topLeft = 24.dp, bottomLeft = 24.dp),
            color = if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(48.dp).semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(if (count == 1) fraction().toFloat() else page.toFloat(), 0f..maxOf(1, count - 1).toFloat())
                setProgress { value ->
                    stopMotion()
                    if (count == 1) list.requestScrollToItem(0, geometry.position(value.toDouble(), viewport).second)
                    else list.requestScrollToItem(value.roundToInt().coerceIn(0, count - 1))
                    true
                }
            }.pointerInput(list, geometry, viewport, travel) {
                var position = 0.0
                detectVerticalDragGestures(onDragStart = {
                    stopMotion()
                    dragging = true
                    position = fraction()
                }, onDragEnd = { dragging = false }, onDragCancel = { dragging = false }) { change, dy ->
                    change.consume()
                    position = (position + dy / travel).coerceIn(0.0, 1.0)
                    val (index, offset) = geometry.position(position, viewport)
                    list.requestScrollToItem(index, offset)
                }
            }) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.UnfoldMore, null) }
        }
    }
}
