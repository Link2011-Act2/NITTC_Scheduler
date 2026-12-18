package jp.linkserver.nittcsc.sync

import android.content.Context
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private fun JSONObject.records(key: String): Map<String, JSONObject> {
    val rows = getJSONArray(key)
    return buildMap {
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val id = row.getString("syncId")
            row.validateRecord()
            require(put(id, row) == null)
        }
    }
}

private fun JSONObject?.live() = this != null && !optBoolean("deleted")

data class SyncRecordSummary(
    val text: String, val completed: Boolean, val reminder: String?,
    val priority: Int, val lesson: Pair<Int, Int>?, val files: List<String>,
    val teacherMatching: Boolean, val extra: String?
)

private fun JSONObject?.summary(): SyncRecordSummary? = if (this == null || !live()) null else
    SyncRecordSummary(listOf(optString("title"), optString("subject"), optString("dueDate"),
        "%02d:%02d".format(optInt("dueHour"), optInt("dueMinute")),
        optString("teacher"), optString("description"), optString("submissionUrl"),
        optJSONArray("attachments")?.let { a ->
            (0 until a.length()).joinToString { a.getJSONObject(it).getString("name") }
        }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
        optBoolean("isCompleted"), if (optBoolean("reminderEnabled"))
            "%s %02d:%02d".format(optString("reminderDate"), optInt("reminderHour"), optInt("reminderMinute"))
        else null, optInt("priority"), optJSONObject("lessonReference")?.let { it.getInt("dayOfWeek") to it.getInt("slotIndex") + 1 },
        attachmentRefs().map { it.sha256 }, optBoolean("useTeacherMatching"), optString("extraLessonId").ifBlank { null })

/** 内容の多重集合はカテゴリ選択の要否にだけ使い、個々のUUIDの同一性は推定しない。 */
internal fun categorySnapshot(
    key: String, label: String, left: JSONObject, right: JSONObject,
    resolutions: Map<String, SyncChoice>, conflicts: MutableList<SyncConflict>?,
    agreements: JSONObject? = null
): Boolean {
    val a = left.recordState(key)
    val b = right.recordState(key)
    val modeA = a.getString("mode")
    val modeB = b.getString("mode")
    val pendingA = a.optJSONObject("pending")
    val pendingB = b.optJSONObject("pending")
    val pending = pendingA ?: pendingB
    require(modeA.isNotBlank() && modeB.isNotBlank())
    val modes = listOf(modeA, modeB)
    val groups = modes.filterNot { it in listOf(NATIVE, UNBASED, RESTORED) }.distinct()
    val joiningEmpty = groups.size == 1 && (
        modeA == NATIVE && left.getJSONArray(key).length() == 0 ||
        modeB == NATIVE && right.getJSONArray(key).length() == 0
    )
    if (!joiningEmpty && pending == null && modes.none { it == UNBASED || it == RESTORED }) {
        require(groups.size <= 1)
        return false
    }
    val x = left.records(key)
    val y = right.records(key)
    val first = x.values.filter { it.live() }.map { it.recordDigest() }.sorted()
    val second = y.values.filter { it.live() }.map { it.recordDigest() }.sorted()
    val originA = a.getString("origin")
    val originB = b.getString("origin")
    require(originA != originB)
    val group = pending?.getString("group") ?: groups.singleOrNull() ?: minOf(originA, originB)
    val source: JSONObject
    // 再送は同じ相手に限定する。どちらかが変更済みなら古い選択を捨て、
    // 現在のスナップショットから通常のカテゴリ判定をやり直す。
    fun mayResume(state: JSONObject?, peer: String, here: JSONObject, there: JSONObject): Boolean {
        if (state == null) return true
        require(state.getString("peer") == peer && state.getString("group") == group)
        val goal = state.getString("goal")
        return goal == pending?.getString("goal") && here.getJSONArray(key).recordHash() == goal &&
            (there.getJSONArray(key).recordHash() == goal || there.baselineDigest(key) == state.getString("before"))
    }
    val resumeA = mayResume(pendingA, originB, left, right)
    val resumeB = mayResume(pendingB, originA, right, left)
    if (pending != null && resumeA && resumeB) {
        source = if (pendingA != null) left else right
    } else {
        val choice = when {
            first == second -> when {
                modeA == group -> SyncChoice.LOCAL
                modeB == group -> SyncChoice.REMOTE
                modeA == NATIVE -> SyncChoice.LOCAL
                modeB == NATIVE -> SyncChoice.REMOTE
                pendingA != null -> SyncChoice.LOCAL
                pendingB != null -> SyncChoice.REMOTE
                originA < originB -> SyncChoice.LOCAL
                else -> SyncChoice.REMOTE
            }
            modeA == NATIVE && x.isEmpty() -> SyncChoice.REMOTE
            modeB == NATIVE && y.isEmpty() -> SyncChoice.LOCAL
            else -> resolutions[key]
        }
        if (choice == null) {
            requireNotNull(conflicts).add(SyncConflict(key, label,
                left.getJSONObject("metadata").optJSONObject(key)?.optLong("updatedAt") ?: 0,
                right.getJSONObject("metadata").optJSONObject(key)?.optLong("updatedAt") ?: 0,
                left.getJSONObject("device").optString("deviceName").ifBlank { "この端末" },
                right.getJSONObject("device").optString("deviceName").ifBlank { "相手端末" },
                categoryCounts = first.size to second.size))
            return true
        }
        source = if (choice == SyncChoice.LOCAL) left else right
        // 確定済みグループを旧端末のスナップショットで置換しない。
        require(groups.isEmpty() || source.recordState(key).getString("mode") == group)
        // 新方式の行（削除済みを含む）をカテゴリ置換で取りこぼさない。
        if (modeA == NATIVE && source !== left) require(y.keys.containsAll(x.keys))
        if (modeB == NATIVE && source !== right) require(x.keys.containsAll(y.keys))
    }
    if (agreements != null) {
        val rows = JSONArray(source.getJSONArray(key).toString())
        for (i in 0 until rows.length()) rows.getJSONObject(i).remove("legacy")
        val participants = JSONObject().put(originA, left.baselineDigest(key)).put(originB, right.baselineDigest(key))
        agreements.put(key, JSONObject().put("group", group).put("participants", participants)
            .put("goal", rows.recordHash()).put("rows", rows))
    }
    return true
}

// 版の集合が包含関係なら片側だけが進んだ。並行編集の選択にも新しい版を付ける。
// 同じ2版を別々の端末で逆に解決した場合も、次回再び競合として検出できる。
internal fun mergeRecords(
    key: String, label: String, local: JSONObject, remote: JSONObject,
    resolutions: Map<String, SyncChoice>, conflicts: MutableList<SyncConflict>? = null,
    localName: String = "", remoteName: String = ""
): JSONArray {
    val a = local.records(key)
    val b = remote.records(key)
    val rows = JSONArray()
    for (id in (a.keys + b.keys).sorted()) {
        val left = a[id]
        val right = b[id]
        val l = left?.recordHistory().orEmpty()
        val r = right?.recordHistory().orEmpty()
        val single = left ?: requireNotNull(right)
        val choiceKey = "$key/$id"
        val chosen = when {
            left == null || right == null -> single
            l.size > r.size && l.containsAll(r) -> left
            r.size > l.size && r.containsAll(l) -> right
            left.recordDigest() == right.recordDigest() ->
                if (left.getLong("updatedAt") >= right.getLong("updatedAt")) left else right
            else -> null
        }
        if (chosen == null && conflicts != null) {
            conflicts += SyncConflict(choiceKey, label, left?.getLong("updatedAt") ?: 0,
                right?.getLong("updatedAt") ?: 0,
                localName, remoteName, left.summary(), right.summary())
            continue
        }
        if (conflicts != null) continue
        val versions = (l + r).toSortedSet()
        val result = if (chosen != null) JSONObject(chosen.toString()) else {
            val selected = when (requireNotNull(resolutions[choiceKey])) {
                SyncChoice.LOCAL -> left
                SyncChoice.REMOTE -> right
            }
            versions += UUID.randomUUID().toString()
            JSONObject(requireNotNull(selected).toString())
        }
        require(versions.size <= MAX_RECORD_REVISIONS)
        rows.put(result.put("revisions", JSONArray(versions.toList())))
    }
    return rows
}

internal fun Context.recordSyncResult(local: JSONObject, merged: JSONObject): String {
    var added = 0
    var updated = 0
    var deleted = 0
    var kept = 0
    for (key in recordDatasets) {
        if (!merged.has(key)) continue
        val previous = local.records(key)
        val selected = merged.records(key)
        if (merged.agreement(key) != null) {
            // 初回の採用はカテゴリ全体。表示件数は内容の多重集合の差で数え、IDの変更を追加扱いしない。
            val counts = previous.values.filter { it.live() }.groupingBy { it.recordDigest() }.eachCount().toMutableMap()
            for (row in selected.values.filter { it.live() }) {
                val digest = row.recordDigest()
                val count = counts[digest] ?: 0
                if (count > 0) {
                    counts[digest] = count - 1
                    kept++
                } else added++
            }
            deleted += counts.values.sum()
            continue
        }
        for ((id, row) in selected) {
            val old = previous[id]
            when {
                !row.live() -> if (old.live()) deleted++
                old == null || !old.live() -> added++
                old.recordDigest() == row.recordDigest() -> kept++
                else -> updated++
            }
        }
    }
    return getString(R.string.sync_record_result, added, updated, deleted, kept)
}
