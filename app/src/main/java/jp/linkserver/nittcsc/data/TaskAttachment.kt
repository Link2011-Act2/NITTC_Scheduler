package jp.linkserver.nittcsc.data

import org.json.JSONArray
import org.json.JSONObject

data class TaskAttachment(
    val name: String,
    val mime: String,
    val size: Long,
    val sha256: String
) {
    init {
        require(name.isNotBlank() && name.length <= 255 && name.none { it.isISOControl() })
        require(mime.length <= 127 && MIME.matches(mime))
        require(size in 0..MAX_FILE_BYTES && HASH.matches(sha256))
    }

    companion object {
        const val MAX_FILES = 64
        const val MAX_FILE_BYTES = 256L * 1024 * 1024
        val HASH = Regex("[0-9a-f]{64}")
        val MIME = Regex("[a-zA-Z0-9!#$&^_.+\\-]+/[a-zA-Z0-9!#$&^_.+\\-]+")
    }
}

internal fun List<TaskAttachment>.toAttachmentJson(): JSONArray {
    require(size <= TaskAttachment.MAX_FILES)
    return JSONArray().also { array ->
        forEach { ref ->
            array.put(JSONObject().put("name", ref.name).put("mime", ref.mime)
                .put("size", ref.size).put("sha256", ref.sha256))
        }
    }
}

internal fun JSONArray.readAttachments(): List<TaskAttachment> {
    require(length() <= TaskAttachment.MAX_FILES)
    return List(length()) { index ->
        val row = getJSONObject(index)
        val size = row.get("size")
        require(size is Long || size is Int)
        TaskAttachment(row.get("name") as String, row.get("mime") as String,
            (size as Number).toLong(), row.get("sha256") as String)
    }
}

internal fun JSONObject.attachmentRefs(): List<TaskAttachment> =
    if (has("attachments")) getJSONArray("attachments").readAttachments() else emptyList()

/** 課題・予定以外も含め、準備時点からの変更と時間割の増減を検出する。 */
internal fun JSONObject.ownerDigests(selection: JSONObject = this): JSONObject = JSONObject().also { result ->
    for (key in syncDatasetKeys(this, selection) + SECOND_TERM_START_SYNC_KEY + "timedSources" + RECORD_BASES) {
        if (has(key)) {
            val meta = optJSONObject("metadata")?.optJSONObject(key)
            result.put(key, sha256String(get(key).toString() + "\n" + (meta?.toString() ?: "")))
        }
    }
}

internal fun JSONObject.matchesOwnerDigests(expected: JSONObject): Boolean =
    length() == expected.length() && keys().asSequence().all { opt(it) == expected.opt(it) }

internal fun JSONObject.allAttachmentRefs(): List<TaskAttachment> = buildList {
    for (key in listOf("tasks", "plans")) {
        val owners = optJSONArray(key) ?: continue
        for (index in 0 until owners.length()) addAll(owners.getJSONObject(index).attachmentRefs())
    }
}
