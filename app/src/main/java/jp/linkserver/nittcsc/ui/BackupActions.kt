package jp.linkserver.nittcsc.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import jp.linkserver.nittcsc.R
import kotlinx.coroutines.*
import java.io.File

internal val backupMimeTypes get() = arrayOf("application/json", "application/zip", "application/x-zip-compressed", "text/plain", "application/octet-stream")

@Composable
internal fun BackupActions(export: suspend () -> File, restore: suspend (Uri) -> Unit) {
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.btn_export_json)
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun perform(error: Int, action: suspend () -> Unit) {
        if (job != null) return
        job = scope.launch {
            try { action() } catch (e: CancellationException) { throw e }
            catch (_: Exception) { Toast.makeText(context, error, Toast.LENGTH_LONG).show() }
            finally { job = null }
        }
    }
    fun mime(file: File) = if (file.extension == "zip") "application/zip" else "application/json"
    val save = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val source = exporting?.let(::File)
        exporting = null
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && source != null && uri != null) {
            perform(R.string.msg_export_failed) {
                withContext(Dispatchers.IO) {
                    source.inputStream().buffered().use { input ->
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val size = input.read(buffer)
                                if (size < 0) break
                                output.write(buffer, 0, size)
                            }
                        }
                    }
                }
                Toast.makeText(context, R.string.backup_saved, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> selected = uri?.toString() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(modifier = Modifier.weight(1f), enabled = job == null, onClick = {
                perform(R.string.msg_export_failed) {
                    val file = export()
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
                    val send = Intent(Intent.ACTION_SEND).setType(mime(file))
                        .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, file.name)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    send.clipData = ClipData.newRawUri(file.name, uri)
                    context.startActivity(Intent.createChooser(send, shareTitle))
                }
            }) { Text(stringResource(R.string.btn_export_json)) }
            OutlinedButton(modifier = Modifier.weight(1f), enabled = job == null,
                onClick = { open.launch(backupMimeTypes) }) { Text(stringResource(R.string.btn_import_json)) }
        }
        TextButton(enabled = job == null, onClick = {
            perform(R.string.msg_export_failed) {
                val file = export()
                exporting = file.absolutePath
                save.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(mime(file)).putExtra(Intent.EXTRA_TITLE, file.name))
            }
        }) { Text(stringResource(R.string.backup_save_file)) }
        if (job != null) Row(verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(modifier = Modifier.weight(1f))
            TextButton(onClick = { job?.cancel() }) { Text(stringResource(R.string.btn_cancel)) }
        }
    }
    selected?.let { uri ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(stringResource(R.string.dialog_import_confirm_title)) },
            text = { Text(stringResource(R.string.dialog_import_confirm_message)) },
            confirmButton = { Button(onClick = {
                selected = null
                perform(R.string.setup_restore_failed) {
                    restore(Uri.parse(uri))
                    Toast.makeText(context, R.string.backup_restored, Toast.LENGTH_SHORT).show()
                }
            }) { Text(stringResource(R.string.dialog_import_confirm_action)) } },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.btn_cancel)) } })
    }
}
