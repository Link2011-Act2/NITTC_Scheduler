package jp.linkserver.nittcsc.data

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal class SchedulerBackup(private val db: AppDatabase, private val data: SchedulerDataTransfer,
    private val store: AttachmentStore) {
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

    suspend fun export(directory: File): File = withContext(Dispatchers.IO) {
        ensureDirectory(directory)
        val session = UUID.randomUUID().toString()
        val operation = File(directory, session)
        check(operation.mkdir())
        try {
            val (root, blobs) = db.withTransaction {
                val root = data.buildExportRoot(includeAttachments = true)
                val blobs = uniqueAttachmentRefs(root.allAttachmentRefs())
                if (blobs.isNotEmpty()) store.pin(session, blobs)
                root to blobs
            }
            val bytes = root.toString(2).toByteArray()
            require(bytes.size <= MAX_JSON)
            val extension = if (blobs.isEmpty()) "json" else "zip"
            val file = File(operation, "nittcsc_settings_${LocalDateTime.now().format(stamp)}.$extension")
            if (blobs.isEmpty()) {
                file.writeBytes(bytes)
            } else {
                val total = blobs.sumOf { it.size } + bytes.size
                require(blobs.size <= MAX_BLOBS && total <= MAX_EXPANDED && directory.usableSpace > total + RESERVE)
                ZipOutputStream(file.outputStream().buffered()).use { zip ->
                    // Store-like DEFLATE streams need no CRC prepass and have a predictable expansion ratio.
                    zip.setLevel(0)
                    val manifest = JSONObject().put("format", FORMAT).put("version", 1)
                        .put("backupSha256", digest(bytes))
                        .put("blobs", JSONArray().apply { blobs.forEach { put(JSONObject()
                            .put("sha256", it.sha256).put("size", it.size)) } })
                    zip.putNextEntry(ZipEntry("manifest.json"))
                    zip.write(manifest.toString().toByteArray())
                    zip.closeEntry()
                    zip.putNextEntry(ZipEntry("backup.json"))
                    zip.write(bytes)
                    zip.closeEntry()
                    blobs.forEach { ref ->
                        zip.putNextEntry(ZipEntry("attachments/${ref.sha256}"))
                        copyVerifiedAttachment(store, ref, zip)
                        zip.closeEntry()
                    }
                }
            }
            file
        } catch (e: Throwable) { operation.deleteRecursively(); throw e }
        finally { withContext(NonCancellable) { store.discard(session) } }
    }

    suspend fun restore(input: InputStream, directory: File, requireSettings: Boolean) = withContext(Dispatchers.IO) {
        ensureDirectory(directory)
        val stream = input.buffered()
        stream.mark(4)
        val zip = stream.read() == 0x50 && stream.read() == 0x4b
        stream.reset()
        if (!zip) {
            data.importAllData(readJson(stream, MAX_JSON), requireSettings)
            return@withContext
        }
        val archive = File.createTempFile("restore-", ".zip", directory)
        val session = UUID.randomUUID().toString()
        try {
            archive.outputStream().buffered().use { output ->
                val buffer = ByteArray(65536)
                var count = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = stream.read(buffer)
                    if (n < 0) break
                    count += n
                    require(count <= MAX_ARCHIVE && directory.usableSpace > RESERVE)
                    output.write(buffer, 0, n)
                }
            }
            checkCentralDirectory(archive)
            ZipFile(archive).use { zipFile ->
                val entries = linkedMapOf<String, ZipEntry>()
                var expanded = 0L
                val sequence = zipFile.entries()
                while (sequence.hasMoreElements()) {
                    val entry = sequence.nextElement()
                    require(entries.size < MAX_BLOBS + 2 && !entry.isDirectory && entries.put(entry.name, entry) == null)
                    val maximum = when (entry.name) {
                        "manifest.json" -> MAX_MANIFEST.toLong()
                        "backup.json" -> MAX_JSON.toLong()
                        else -> {
                            require(entry.name.startsWith("attachments/") && TaskAttachment.HASH.matches(entry.name.removePrefix("attachments/")))
                            TaskAttachment.MAX_FILE_BYTES
                        }
                    }
                    require(entry.size in 0..maximum && entry.compressedSize in 0..MAX_ARCHIVE &&
                        entry.size <= entry.compressedSize * 200 + 4096)
                    expanded += entry.size
                    require(expanded <= MAX_EXPANDED + MAX_MANIFEST)
                }
                val manifest = JSONObject(zipFile.getInputStream(entries.getValue("manifest.json")).use { readJson(it, MAX_MANIFEST) })
                require(manifest.getString("format") == FORMAT && manifest.getInt("version") == 1)
                val json = zipFile.getInputStream(entries.getValue("backup.json")).use { readJson(it, MAX_JSON) }
                require(digest(json.toByteArray()) == manifest.getString("backupSha256"))
                val root = JSONObject(json)
                val blobs = uniqueAttachmentRefs(root.allAttachmentRefs())
                val declared = manifest.getJSONArray("blobs")
                require(blobs.isNotEmpty() && blobs.size == declared.length() && entries.size == blobs.size + 2)
                val expected = blobs.associate { it.sha256 to it.size }
                val seen = HashSet<String>()
                for (i in 0 until declared.length()) {
                    val item = declared.getJSONObject(i)
                    val hash = item.getString("sha256")
                    require(seen.add(hash) && expected[hash] == item.getLong("size"))
                }
                require(directory.usableSpace > blobs.sumOf { it.size } + RESERVE)
                for (ref in blobs) {
                    val entry = entries.getValue("attachments/${ref.sha256}")
                    require(entry.size == ref.size)
                    zipFile.getInputStream(entry).use { store.ingest(it, session, ref.name, ref.mime, ref.size, ref.sha256) }
                }
                data.importAllData(root, requireSettings, expected)
            }
        } finally {
            archive.delete()
            withContext(NonCancellable) { store.discard(session); store.collectGarbage(db) }
        }
    }

    private fun ensureDirectory(directory: File) {
        check(directory.isDirectory || directory.mkdirs())
        val stale = System.currentTimeMillis() - 7L * 86400000
        directory.listFiles()?.filter { it.lastModified() < stale }?.forEach { it.deleteRecursively() }
    }

    /** Our classic ZIP has no comment or Zip64 records. Bound the index before ZipFile reads it. */
    private fun checkCentralDirectory(file: File) {
        RandomAccessFile(file, "r").use { input ->
            require(input.length() >= 22)
            input.seek(input.length() - 22)
            fun u16() = java.lang.Short.reverseBytes(input.readShort()).toInt() and 65535
            fun u32() = Integer.reverseBytes(input.readInt()).toLong() and 0xffffffffL
            require(u32() == 0x06054b50L && u16() == 0 && u16() == 0)
            val count = u16()
            require(count in 3..(MAX_BLOBS + 2) && u16() == count)
            val indexBytes = u32()
            val offset = u32()
            require(indexBytes in 1..(1024 * 1024L) && offset + indexBytes + 22 == input.length() && u16() == 0)
        }
    }

    companion object {
        private const val FORMAT = "NITTC-Scheduler-Backup"
        private const val MAX_JSON = 32 * 1024 * 1024
        private const val MAX_MANIFEST = 256 * 1024
        private const val MAX_BLOBS = 1024
        private const val MAX_EXPANDED = 512L * 1024 * 1024
        private const val MAX_ARCHIVE = MAX_EXPANDED + 4 * 1024 * 1024
        private const val RESERVE = 16L * 1024 * 1024

        private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) }

        private suspend fun readJson(input: InputStream, limit: Int): String {
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(16384)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                require(bytes.size() + n <= limit)
                bytes.write(buffer, 0, n)
            }
            val json = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString()
            var depth = 0
            var quoted = false
            var escaped = false
            for (ch in json) {
                if (quoted) {
                    if (escaped) escaped = false
                    else if (ch == '\\') escaped = true
                    else if (ch == '"') quoted = false
                } else when (ch) {
                    '"' -> quoted = true
                    '{', '[' -> require(++depth <= 64)
                    '}', ']' -> require(--depth >= 0)
                }
            }
            require(depth == 0 && !quoted)
            return json
        }
    }
}
