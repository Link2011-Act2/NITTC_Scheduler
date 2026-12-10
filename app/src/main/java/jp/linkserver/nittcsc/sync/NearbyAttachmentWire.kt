package jp.linkserver.nittcsc.sync

import android.content.Context
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import jp.linkserver.nittcsc.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONObject
import java.io.*
import java.security.MessageDigest
import java.util.UUID

/** One authenticated endpoint. Callback state is confined to the main thread. */
internal class NearbyAttachmentWire(private val context: Context, private val client: ConnectionsClient,
    val endpoint: String, private val progress: (Int) -> Unit = {}) : AttachmentWire {
    private val session = UUID.randomUUID().toString()
    private var peerSession: String? = null
    private val headers = Channel<JSONObject>(16)
    private val outgoing = mutableMapOf<Long, CompletableDeferred<Unit>>()
    private val incoming = mutableMapOf<Long, Payload.File>()
    private val finished = mutableSetOf<Long>()
    private val byteIds = mutableSetOf<Long>()
    private val ready = mutableMapOf<Long, CompletableDeferred<Unit>>()
    private var closed = false

    fun received(payload: Payload) {
        if (closed) { payload.asFile()?.let(::removeFile); return }
        try {
            require(incoming.size < 20)
            when (payload.type) {
                Payload.Type.BYTES -> {
                    if (!finished.remove(payload.id)) byteIds.add(payload.id)
                    val json = JSONObject(checkNotNull(payload.asBytes()).toString(Charsets.UTF_8))
                    require(headers.trySend(json).isSuccess)
                }
                Payload.Type.FILE -> {
                    require(incoming.put(payload.id, checkNotNull(payload.asFile())) == null)
                    signal(payload.id)
                }
                else -> error("Unexpected payload")
            }
        } catch (_: Exception) { client.cancelPayload(payload.id); close() }
    }

    fun update(update: PayloadTransferUpdate) {
        if (closed) return
        val id = update.payloadId
        when (update.status) {
            PayloadTransferUpdate.Status.SUCCESS -> {
                outgoing.remove(id)?.let { it.complete(Unit); return }
                if (!byteIds.remove(id)) {
                    if (finished.size >= 32) { close(); return }
                    finished.add(id)
                    signal(id)
                }
            }
            PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED -> close()
            PayloadTransferUpdate.Status.IN_PROGRESS -> {
                if (update.totalBytes > TaskAttachment.MAX_FILE_BYTES || update.bytesTransferred > TaskAttachment.MAX_FILE_BYTES) {
                    client.cancelPayload(id)
                    close()
                } else if (update.totalBytes > 32000 && update.bytesTransferred >= 0) {
                    progress((update.bytesTransferred.coerceAtMost(update.totalBytes) * 100 / update.totalBytes).toInt())
                }
            }
        }
    }

    private fun signal(id: Long) {
        if (id in finished && incoming.containsKey(id)) ready[id]?.complete(Unit)
    }

    fun close() {
        if (closed) return
        closed = true
        val error = IOException("Nearby transfer interrupted")
        headers.close(error)
        outgoing.forEach { (id, state) -> client.cancelPayload(id); state.completeExceptionally(error) }
        ready.values.forEach { it.completeExceptionally(error) }
        incoming.forEach { (id, file) -> client.cancelPayload(id); removeFile(file) }
        outgoing.clear(); incoming.clear(); ready.clear(); finished.clear(); byteIds.clear()
    }

    private suspend fun send(payload: Payload) {
        check(!closed)
        val result = CompletableDeferred<Unit>()
        outgoing[payload.id] = result
        try {
            client.sendPayload(endpoint, payload).addOnFailureListener { result.completeExceptionally(it) }
            withTimeout(15 * 60_000L) { result.await() }
        } finally {
            if (outgoing.remove(payload.id) != null) client.cancelPayload(payload.id)
        }
    }

    private suspend fun sendFileHeader(kind: String, file: File, hash: String) {
        val payload = Payload.fromFile(file)
        val header = JSONObject().put("packet", kind).put("transferSession", session)
            .put("id", payload.id).put("size", file.length()).put("sha256", hash)
        try {
            send(Payload.fromBytes(header.toString().toByteArray()))
            send(payload)
        } finally { runCatching { payload.asFile()?.close() } }
    }

    override suspend fun sendControl(message: JSONObject) {
        val bytes = withContext(Dispatchers.Default) {
            JSONObject(message.toString()).put("transferSession", session).toString().toByteArray()
        }
        require(bytes.size <= MAX_CONTROL)
        if (bytes.size <= 32000) { send(Payload.fromBytes(bytes)); return }
        val temp = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "nearby-sync").apply { mkdirs() }
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000 }?.forEach { it.delete() }
            File.createTempFile("meta-", ".json", dir).also { file ->
                try { file.writeBytes(bytes) } catch (e: Throwable) { file.delete(); throw e }
            }
        }
        try { sendFileHeader("json", temp, withContext(Dispatchers.Default) { sha(bytes) }) }
        finally { temp.delete() }
    }

    private suspend fun next(): JSONObject {
        check(!closed)
        val header = withTimeout(15 * 60_000L) { headers.receive() }
        if (peerSession == null) {
            requireCurrentSyncProtocol(header)
            require(header.optString("type") == "sync_handshake")
            peerSession = UUID.fromString(header.getString("transferSession")).toString()
        }
        require(header.getString("transferSession") == peerSession)
        return header
    }

    private suspend fun <T> consume(header: JSONObject, action: suspend (InputStream) -> T): T {
        val id = header.getLong("id")
        val wait = CompletableDeferred<Unit>()
        require(ready.put(id, wait) == null)
        try {
            signal(id)
            withTimeout(15 * 60_000L) { wait.await() }
            val file = checkNotNull(incoming[id])
            return withContext(Dispatchers.IO) {
                val uri = file.asUri()
                val input = if (uri?.scheme == "content") context.contentResolver.openInputStream(uri)
                    else file.asJavaFile()?.inputStream()
                checkNotNull(input).use { action(it) }
            }
        } finally {
            ready.remove(id)
            finished.remove(id)
            incoming.remove(id)?.let(::removeFile)
        }
    }

    private fun removeFile(file: Payload.File) {
        runCatching {
            val uri = file.asUri()
            if (uri?.scheme == "content") context.contentResolver.delete(uri, null, null) else file.asJavaFile()?.delete()
        }
        runCatching { file.close() }
    }

    override suspend fun readControl(): JSONObject {
        val header = next()
        if (!header.has("packet")) return header
        require(header.getString("packet") == "json")
        val size = header.getLong("size")
        require(size in 1..MAX_CONTROL.toLong())
        return consume(header) { stream ->
            val bytes = ByteArray(size.toInt())
            DataInputStream(stream).readFully(bytes)
            require(stream.read() == -1 && sha(bytes) == header.getString("sha256"))
            JSONObject(bytes.toString(Charsets.UTF_8)).also { require(it.getString("transferSession") == peerSession) }
        }
    }

    override suspend fun sendFile(store: AttachmentStore, ref: TaskAttachment) {
        sendFileHeader("blob", store.file(ref), ref.sha256)
    }

    override suspend fun readFile(store: AttachmentStore, ref: TaskAttachment, session: String) {
        val header = next()
        require(header.getString("packet") == "blob" && header.getString("sha256") == ref.sha256 &&
            header.getLong("size") == ref.size)
        consume(header) { store.ingest(it, session, ref.name, ref.mime, ref.size, ref.sha256) }
    }

    companion object {
        private const val MAX_CONTROL = 32 * 1024 * 1024
        private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }
}
