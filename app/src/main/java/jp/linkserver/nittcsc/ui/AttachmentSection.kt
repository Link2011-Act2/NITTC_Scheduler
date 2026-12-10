package jp.linkserver.nittcsc.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.AttachmentStore
import jp.linkserver.nittcsc.data.TaskAttachment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal val TaskAttachment.isPdf get() = mime == "application/pdf" || name.endsWith(".pdf", true)
internal val TaskAttachment.isImage get() = mime.startsWith("image/")

private fun attachmentIcon(ref: TaskAttachment) = when {
    ref.isPdf -> Icons.Filled.PictureAsPdf
    ref.isImage -> Icons.Filled.Image
    ref.mime.startsWith("audio/") -> Icons.Filled.Audiotrack
    ref.mime.startsWith("video/") -> Icons.Filled.Videocam
    "spreadsheet" in ref.mime || ref.name.substringAfterLast('.').lowercase() in setOf("csv", "xls", "xlsx") -> Icons.Filled.TableChart
    "presentation" in ref.mime || ref.name.endsWith(".ppt", true) -> Icons.Filled.Slideshow
    ref.mime.startsWith("text/") || "word" in ref.mime -> Icons.Filled.Description
    else -> Icons.Filled.InsertDriveFile
}

internal suspend fun attachmentThumbnail(context: Context, file: File, ref: TaskAttachment, max: Int): Bitmap? {
    if (ref.isImage) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / sample > max) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
    if (!ref.isPdf) return null
    val pdf = AttachmentPdfDocument(context, file)
    return try {
        if (pdf.count > 0) pdf.render(0, max, max).image else null
    } finally { withContext(kotlinx.coroutines.NonCancellable) { pdf.close() } }
}

@Composable
internal fun AttachmentSection(refs: List<TaskAttachment>, session: String, onChange: (List<TaskAttachment>) -> Unit,
    onBusy: (Boolean) -> Unit, onView: (TaskAttachment) -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { AttachmentStore(context) }
    val scope = rememberCoroutineScope()
    var job by remember(session) { mutableStateOf<Job?>(null) }
    var status by remember(session) { mutableStateOf<Pair<Int, Long>?>(null) }
    val latestRefs by rememberUpdatedState(refs)
    fun alert(message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (uris.size > TaskAttachment.MAX_FILES - latestRefs.size) {
            alert(R.string.attach_count_error)
            return@rememberLauncherForActivityResult
        }
        onBusy(true)
        job = scope.launch {
            try {
                val added = uris.mapIndexed { index, uri ->
                    status = (index + 1) to 0L
                    store.copyUri(uri, session) { bytes, _ -> status = (index + 1) to bytes }
                }
                onChange(latestRefs + added)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                alert(R.string.attach_read_error)
            } finally {
                onBusy(false)
                status = null
                job = null
            }
        }
    }
    DisposableEffect(session) { onDispose { store.leave(session) } }
    LaunchedEffect(session, refs) {
        try { store.pin(session, refs) } catch (e: CancellationException) { throw e }
        catch (_: Exception) { alert(R.string.attach_read_error) }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.attachments), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = job == null && refs.size < TaskAttachment.MAX_FILES) {
            Icon(Icons.Filled.Add, null)
            Text(stringResource(R.string.attach_add))
        }
    }
    status?.let { (index, bytes) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.attach_progress, index, android.text.format.Formatter.formatShortFileSize(context, bytes)),
                Modifier.weight(1f))
            TextButton(onClick = { job?.cancel() }) { Text(stringResource(R.string.btn_cancel)) }
        }
    }
    val duplicateNames = remember(refs) {
        refs.groupBy { it.name }.filterValues { group -> group.distinctBy { it.sha256 }.size > 1 }.keys
    }
    refs.forEachIndexed { index, ref ->
        key(index, ref) {
            val bitmap by produceState<Bitmap?>(null, ref.sha256, ref.mime) {
                value = withContext(Dispatchers.IO) { runCatching { attachmentThumbnail(context, store.file(ref), ref, 320) }.getOrNull() }
            }
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clickable {
                    when {
                        ref.isImage || ref.isPdf -> onView(ref)
                        ref.mime == "application/vnd.android.package-archive" || ref.name.endsWith(".apk", true) ->
                            alert(R.string.attach_no_app)
                        else -> try {
                            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(store.shareUri(ref), ref.mime)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        } catch (_: Exception) { alert(R.string.attach_no_app) }
                    }
                }.padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    bitmap?.let { Image(it.asImageBitmap(), null, Modifier.size(72.dp), contentScale = ContentScale.Fit) }
                        ?: Icon(attachmentIcon(ref), null, Modifier.size(40.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(ref.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (ref.name in duplicateNames) Text(ref.sha256.take(8), style = MaterialTheme.typography.labelSmall)
                        Text(ref.mime + " · " + android.text.format.Formatter.formatShortFileSize(context, ref.size),
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { onChange(refs.filterIndexed { i, _ -> i != index }) },
                        enabled = job == null, modifier = Modifier.align(Alignment.Top)) {
                        Icon(Icons.Filled.Close, stringResource(R.string.attach_remove, ref.name))
                    }
                }
            }
        }
    }
}
