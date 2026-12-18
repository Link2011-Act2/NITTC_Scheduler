package jp.linkserver.nittcsc.sync

import jp.linkserver.nittcsc.data.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.util.UUID

/** Both transports run this exchange after the dataset decisions and before replacing rows. */
internal interface AttachmentWire {
    suspend fun sendControl(message: JSONObject)
    suspend fun readControl(): JSONObject
    suspend fun sendFile(store: AttachmentStore, ref: TaskAttachment)
    suspend fun readFile(store: AttachmentStore, ref: TaskAttachment, session: String)
}

internal suspend fun exchangeAndVerify(
    repository: SchedulerRepository, local: JSONObject, merged: JSONObject, initiator: Boolean,
    wire: AttachmentWire, peerId: String?, progress: (Int, Int) -> Unit
) {
    require(merged.has(RECORD_AGREEMENTS) && local.has(RECORD_BASES) && merged.has(RECORD_BASES))
    for (key in recordDatasets) {
        merged.getJSONArray(key)
        local.getJSONArray(key)
    }
    val base = withContext(Dispatchers.Default) { local.ownerDigests(merged) }
    suspend fun exchange(message: JSONObject): JSONObject {
        return if (initiator) {
            wire.sendControl(message)
            wire.readControl()
        } else wire.readControl().also { wire.sendControl(message) }
    }
    exchangeSyncAttachments(repository, local, merged, initiator, wire, progress) {
        withContext(Dispatchers.IO) { repository.validateSyncPayload(merged, base) }
        require(exchange(JSONObject().put("type", "ready")).getString("type") == "ready")
        val proof = withContext(Dispatchers.IO) {
            repository.applySyncPayload(merged, base)
            repository.exportSyncPayload().syncProof()
        }
        val peer = exchange(JSONObject().put("type", "proof").put("data", proof))
        require(peer.getString("type") == "proof" && proof.matchesOwnerDigests(peer.getJSONObject("data")))
        require(exchange(JSONObject().put("type", "verified")).getString("type") == "verified")
        withContext(Dispatchers.IO) { repository.confirmSync(merged, proof, peerId) }
    }
}

internal suspend fun exchangeSyncAttachments(
    repository: SchedulerRepository, local: JSONObject, merged: JSONObject, initiator: Boolean,
    wire: AttachmentWire, progress: (Int, Int) -> Unit = { _, _ -> },
    commit: suspend () -> Unit
) {
    val refs = uniqueAttachmentRefs(merged.allAttachmentRefs())
    suspend fun confirmSnapshot() {
        val valid = withContext(Dispatchers.IO) {
            repository.exportSyncPayload().ownerDigests(merged).matchesOwnerDigests(local.ownerDigests(merged))
        }
        wire.sendControl(JSONObject().put("type", "snapshot").put("valid", valid))
        val peer = wire.readControl()
        require(peer.getString("type") == "snapshot")
        if (!valid || !peer.getBoolean("valid")) throw jp.linkserver.nittcsc.data.StaleSyncSnapshot()
    }
    if (refs.isEmpty()) { confirmSnapshot(); commit(); return }
    require(refs.size <= 4096 && refs.sumOf { it.size } <= 2L * 1024 * 1024 * 1024)
    val store = requireNotNull(repository.attachmentStore)
    val session = UUID.randomUUID().toString()
    val owned = uniqueAttachmentRefs(local.allAttachmentRefs()).associateBy { it.sha256 }
    val discard = object : OutputStream() {
        override fun write(b: Int) {}
        override fun write(b: ByteArray, off: Int, len: Int) {}
    }
    try {
        val present = withContext(Dispatchers.IO) {
            refs.filter { ref ->
                store.file(ref).let { it.isFile && it.length() == ref.size } && try {
                    copyVerifiedAttachment(store, ref, discard)
                    true
                } catch (e: CancellationException) { throw e }
                  catch (_: IOException) { false }
                  catch (_: IllegalArgumentException) { false }
            }
        }
        store.pin(session, present)
        val available = present.mapTo(HashSet()) { it.sha256 }
        val missing = refs.filter { it.sha256 !in available }
        val want = JSONObject().put("type", "need_files").put("hashes", JSONArray(missing.map { it.sha256 }))
        val peer = if (initiator) {
            wire.sendControl(want)
            wire.readControl()
        } else {
            wire.readControl().also { wire.sendControl(want) }
        }
        require(peer.getString("type") == "need_files")
        val hashes = peer.getJSONArray("hashes")
        require(hashes.length() <= refs.size)
        val seen = HashSet<String>()
        val send = List(hashes.length()) { i ->
            val hash = hashes.getString(i)
            require(hash in available && seen.add(hash) && owned.containsKey(hash))
            owned.getValue(hash)
        }
        val total = send.size + missing.size
        var done = 0
        progress(done, total)
        suspend fun sendFiles() {
            send.forEach { wire.sendFile(store, it); progress(++done, total) }
        }
        suspend fun readFiles() {
            missing.forEach { wire.readFile(store, it, session); progress(++done, total) }
        }
        if (initiator) { sendFiles(); readFiles() } else { readFiles(); sendFiles() }
        wire.sendControl(JSONObject().put("type", "files_ready"))
        require(wire.readControl().getString("type") == "files_ready")
        confirmSnapshot()
        commit()
    } finally {
        withContext(NonCancellable) { store.discard(session); repository.collectUnusedAttachments() }
    }
}

/** Control frames are length-prefixed UTF-8. File lengths and hashes come from the selected owners. */
internal class SocketAttachmentWire(input: InputStream, output: OutputStream,
    private val progress: (Long, Long) -> Unit = { _, _ -> }) : AttachmentWire {
    private val input = DataInputStream(input.buffered())
    private val output = DataOutputStream(output.buffered())
    override suspend fun sendControl(message: JSONObject) {
        val bytes = message.toString().toByteArray()
        require(bytes.size <= 32 * 1024 * 1024)
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }
    override suspend fun readControl(): JSONObject {
        val size = input.readInt()
        require(size in 2..32 * 1024 * 1024)
        val bytes = ByteArray(size)
        input.readFully(bytes)
        return JSONObject(bytes.toString(Charsets.UTF_8))
    }
    override suspend fun sendFile(store: AttachmentStore, ref: TaskAttachment) {
        copyVerifiedAttachment(store, ref, output) { progress(it, ref.size) }
        output.flush()
    }
    override suspend fun readFile(store: AttachmentStore, ref: TaskAttachment, session: String) {
        store.ingest(LimitedAttachmentInput(input, ref.size), session, ref.name, ref.mime, ref.size, ref.sha256) { bytes, _ -> progress(bytes, ref.size) }
    }
}
