package jp.linkserver.nittcsc.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/** Blob publication and draft pin updates share a lock across all store instances. */
internal class AttachmentStore(context: Context) {
    private val app = context.applicationContext
    private val root = File(app.filesDir, "task-attachments")
    private val blobs = File(root, "blobs")
    private val drafts = File(root, "drafts")

    fun file(ref: TaskAttachment): File = File(blobs, ref.sha256)

    fun shareUri(ref: TaskAttachment): Uri =
        FileProvider.getUriForFile(app, "${app.packageName}.provider", file(ref), ref.name)

    private fun draft(id: String) = File(drafts, UUID.fromString(id).toString())

    suspend fun pin(id: String, refs: List<TaskAttachment>) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val dir = draft(id)
            check(dir.isDirectory || dir.mkdirs())
            active.add(id)
            refs.forEach { ref ->
                check(file(ref).let { it.isFile && it.length() == ref.size })
                File(dir, ref.sha256).createNewFile()
            }
            val hashes = refs.mapTo(HashSet()) { it.sha256 }
            dir.listFiles()?.filter { TaskAttachment.HASH.matches(it.name) && it.name !in hashes }?.forEach { it.delete() }
            dir.setLastModified(System.currentTimeMillis())
        }
    }

    /** A saved instance may reopen this draft after the activity or process is recreated. */
    fun leave(id: String) {
        synchronized(lock) { active.remove(id) }
    }

    suspend fun discard(id: String) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            active.remove(id)
            draft(id).deleteRecursively()
        }
    }

    suspend fun copyUri(uri: Uri, id: String, progress: (Long, Long?) -> Unit): TaskAttachment =
        withContext(Dispatchers.IO) {
            require(uri.scheme == "content")
            val resolver = app.contentResolver
            val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            val (name, size) = resolver.query(uri, columns, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val n = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = cursor.getColumnIndex(OpenableColumns.SIZE)
                    (if (n >= 0) cursor.getString(n) else null) to
                        (if (s >= 0 && !cursor.isNull(s)) cursor.getLong(s).takeIf { it >= 0 } else null)
                } else null
            } ?: (null to null)
            val display = name.orEmpty().filterNot { it.isISOControl() }.take(255).ifBlank { "file" }
            val mime = resolver.getType(uri)?.lowercase()?.takeIf { it.length <= 127 && TaskAttachment.MIME.matches(it) }
                ?: "application/octet-stream"
            resolver.openInputStream(uri)?.use { ingest(it, id, display, mime, size, progress = progress) }
                ?: throw IOException("Cannot open attachment")
        }

    suspend fun ingest(input: InputStream, id: String, name: String, mime: String, expectedSize: Long?,
        expectedHash: String? = null, progress: (Long, Long?) -> Unit = { _, _ -> }): TaskAttachment =
        withContext(Dispatchers.IO) {
            val dir = draft(id)
            synchronized(lock) {
                check(dir.isDirectory || dir.mkdirs())
                active.add(id)
            }
            if (expectedSize != null) require(expectedSize in 0..TaskAttachment.MAX_FILE_BYTES &&
                expectedSize <= dir.usableSpace - RESERVE)
            val temp = File.createTempFile("copy-", ".part", dir)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var count = 0L
                var nextUpdate = 0L
                temp.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        count += n
                        require(count <= TaskAttachment.MAX_FILE_BYTES && (expectedSize == null || count <= expectedSize))
                        if (count >= nextUpdate) {
                            if (dir.usableSpace < RESERVE) throw IOException("Insufficient space")
                            progress(count, expectedSize)
                            nextUpdate = count + 1024 * 1024
                        }
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                    }
                }
                require(expectedSize == null || count == expectedSize)
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                require(expectedHash == null || hash == expectedHash)
                val ref = TaskAttachment(name, mime, count, hash)
                currentCoroutineContext().ensureActive()
                synchronized(lock) {
                    check(blobs.isDirectory || blobs.mkdirs())
                    // Both files share a filesystem. rename replaces any damaged old copy atomically.
                    android.system.Os.rename(temp.absolutePath, file(ref).absolutePath)
                    File(dir, hash).createNewFile()
                    dir.setLastModified(System.currentTimeMillis())
                }
                ref
            } finally {
                temp.delete()
            }
        }

    suspend fun collectGarbage(db: AppDatabase) = withContext(Dispatchers.IO) {
        if (!root.exists()) return@withContext
        db.withTransaction {
            val dao = db.schedulerDao()
            val live = (dao.taskAttachmentRows() + dao.planAttachmentRows()).flatMapTo(HashSet()) { row ->
                org.json.JSONArray(row).readAttachments().map { it.sha256 }
            }
            synchronized(lock) {
                val cutoff = System.currentTimeMillis() - RESTORE_GRACE_MS
                drafts.listFiles()?.forEach { dir ->
                    if (dir.name !in active && dir.lastModified() < cutoff) dir.deleteRecursively()
                    else dir.list()?.filterTo(live) { TaskAttachment.HASH.matches(it) }
                }
                blobs.listFiles()?.forEach { blob ->
                    if (blob.name !in live && TaskAttachment.HASH.matches(blob.name)) blob.delete()
                }
            }
        }
    }

    companion object {
        private val lock = Any()
        private val active = mutableSetOf<String>()
        private const val RESERVE = 16L * 1024 * 1024
        private const val RESTORE_GRACE_MS = 7L * 24 * 60 * 60 * 1000
    }
}
