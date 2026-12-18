package jp.linkserver.nittcsc.data

import androidx.room.Entity
import androidx.room.Index
import androidx.sqlite.db.SupportSQLiteDatabase
import jp.linkserver.nittcsc.logic.TimetableTerm
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

// ローカルの行番号を公開しない。削除後もUUIDと既知の版を保持し、時刻によるGCは行わない。
@Entity(tableName = "sync_records", primaryKeys = ["dataset", "uuid"],
    indices = [Index(value = ["dataset", "rowId"], unique = true)])
data class SyncRecord(
    val dataset: String,
    val uuid: String,
    val rowId: Long?,
    val digest: String,
    val revisions: String,
    val modified: Long,
    val legacy: Boolean
)

internal val recordDatasets = listOf("tasks", "plans")

internal fun sha256String(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") {
        (it.toInt() and 255).toString(16).padStart(2, '0')
    }

private fun canonical(value: Any): String = when (value) {
    is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") {
        JSONObject.quote(it) + ":" + canonical(value.get(it))
    }
    is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.get(it)) }
    is String -> JSONObject.quote(value)
    else -> value.toString()
}

internal fun JSONObject.recordDigest(): String {
    if (optBoolean("deleted")) return "deleted"
    val content = JSONObject()
    for (key in keys()) if (key !in setOf("lessonId", "syncId", "revisions", "updatedAt", "legacy", "deleted"))
        content.put(key, get(key))
    return sha256String(canonical(content))
}

private fun String.validUuid() = apply { require(UUID.fromString(this).toString() == this) }

internal fun JSONObject.recordHistory(): Set<String> {
    val versions = getJSONArray("revisions")
    require(versions.length() in 1..MAX_RECORD_REVISIONS)
    val history = sortedSetOf<String>()
    for (i in 0 until versions.length()) require(history.add(versions.getString(i).validUuid()))
    return history
}

// 古い版を切り捨てると削除や競合を誤判定するため、上限超過時は転送を中止する。
internal const val MAX_RECORD_REVISIONS = 32768
private val tombstoneKeys = setOf("syncId", "updatedAt", "revisions", "legacy", "deleted")

internal fun JSONObject.validateRecord() {
    getString("syncId").validUuid()
    val timestamp = get("updatedAt")
    require((timestamp is Long || timestamp is Int) && getLong("updatedAt") >= 0)
    for (key in listOf("deleted", "legacy")) require(!has(key) || get(key) is Boolean)
    if (optBoolean("deleted")) {
        require(keys().asSequence().all { it in tombstoneKeys })
        return
    }
    require(get("title") is String && get("subject") is String)
    if (has("lessonReference")) {
        val ref = getJSONObject("lessonReference")
        require(ref.getInt("academicYear") in 1900..9998 && ref.getInt("dayOfWeek") in 1..7 && ref.getInt("slotIndex") in 0..11)
        TimetableTerm.valueOf(ref.getString("term"))
    }
    java.time.LocalDate.parse(getString("dueDate"))
    java.time.LocalDate.parse(getString("createdDate"))
    for (key in listOf("completedDate", "reminderDate")) if (has(key)) java.time.LocalDate.parse(getString(key))
    for (key in listOf("isCompleted", "useTeacherMatching", "reminderEnabled")) require(get(key) is Boolean)
    for (key in listOf("dueHour", "dueMinute", "reminderHour", "reminderMinute")) {
        val value = get(key)
        require((value is Int || value is Long) && getLong(key) in 0L..(if (key.endsWith("Hour")) 23L else 59L))
    }
    attachmentRefs()
}

internal fun JSONObject.asRecord(dataset: String, rowId: Long?): SyncRecord {
    validateRecord()
    require((rowId == null) == optBoolean("deleted"))
    if (rowId == null) require(!has("attachments"))
    return SyncRecord(dataset, getString("syncId").validUuid(), rowId, recordDigest(),
        JSONArray(recordHistory().toList()).toString(), getLong("updatedAt"), optBoolean("legacy"))
}

private fun SyncRecord.writeTo(row: JSONObject): JSONObject {
    row.put("syncId", uuid).put("revisions", JSONArray(revisions)).put("updatedAt", modified)
    if (legacy) row.put("legacy", true)
    if (rowId == null) row.put("deleted", true)
    return row
}

// 同一内容だけでは端末間の同一性を証明できない。対応は初回同期の選択で確定する。
// 同じ端末で同じ旧バックアップを復元し直した場合だけ、未確定の対応を再利用する。
internal fun seedLegacyRecords(db: SupportSQLiteDatabase, dataset: String, previous: List<SyncRecord> = emptyList()) {
    require(dataset in recordDatasets)
    val records = mutableListOf<SyncRecord>()
    db.query("""SELECT r.*, l.academicYear, l.timetableTerm, l.dayOfWeek, l.slotIndex
        FROM $dataset r LEFT JOIN lessons l ON l.id = r.lessonId""").use { c ->
        while (c.moveToNext()) {
            val row = JSONObject()
            for (i in 0 until c.columnCount) {
                if (c.isNull(i)) continue
                val key = c.getColumnName(i)
                when (key) {
                    "id", "updatedAt", "lessonId", "calendarEventId", "reminderCalendarEventId",
                    "academicYear", "timetableTerm", "dayOfWeek", "slotIndex" -> Unit
                    "isCompleted", "useTeacherMatching", "reminderEnabled" -> row.put(key, c.getInt(i) != 0)
                    "dueHour", "dueMinute", "priority", "reminderHour", "reminderMinute" -> row.put(key, c.getInt(i))
                    "attachments" -> if (c.getString(i) != "[]") row.put(key, JSONArray(c.getString(i)))
                    else -> row.put(key, c.getString(i))
                }
            }
            if (!c.isNull(c.getColumnIndexOrThrow("academicYear"))) {
                row.put("lessonReference", JSONObject()
                    .put("academicYear", c.getInt(c.getColumnIndexOrThrow("academicYear")))
                    .put("term", c.getString(c.getColumnIndexOrThrow("timetableTerm")))
                    .put("dayOfWeek", c.getInt(c.getColumnIndexOrThrow("dayOfWeek")))
                    .put("slotIndex", c.getInt(c.getColumnIndexOrThrow("slotIndex"))))
            }
            val hash = row.recordDigest()
            val uuid = UUID.randomUUID().toString()
            records += SyncRecord(dataset, uuid, c.getLong(c.getColumnIndexOrThrow("id")), hash,
                JSONArray().put(uuid).toString(), c.getLong(c.getColumnIndexOrThrow("updatedAt")), true)
        }
    }
    val reusable = previous.filter { it.dataset == dataset && it.legacy && it.rowId != null }.groupBy { it.digest }
    val counts = records.groupingBy { it.digest }.eachCount()
    for (record in records) {
        val old = reusable[record.digest]?.singleOrNull()?.takeIf { counts[record.digest] == 1 }
        db.execSQL("INSERT INTO sync_records(dataset,uuid,rowId,digest,revisions,modified,legacy) VALUES(?,?,?,?,?,?,1)",
            arrayOf<Any?>(dataset, old?.uuid ?: record.uuid, record.rowId, record.digest, old?.revisions ?: record.revisions, record.modified))
    }
}

private fun nextHistory(previous: String): String {
    val versions = JSONArray(previous).put(UUID.randomUUID().toString())
    require(versions.length() <= MAX_RECORD_REVISIONS)
    return JSONArray((0 until versions.length()).map { versions.getString(it) }.sorted()).toString()
}

private fun SyncRecord.deleted(now: Long) =
    copy(rowId = null, digest = "deleted", modified = now, revisions = nextHistory(revisions))

// 新規・複製・QRの追加は新しい行にだけ採番し、削除と同じトランザクションで履歴を確定する。
internal suspend fun SchedulerDao.trackRecordChanges(key: String, now: Long) {
    val added = if (key == "tasks") untrackedTasks() else untrackedPlans()
    val removed = if (key == "tasks") removedTasks() else removedPlans()
    val changes = added.map { SyncRecord(key, UUID.randomUUID().toString(), it, "", "[]", now, false) } +
        removed.map { it.deleted(now) }
    if (changes.isNotEmpty()) upsertSyncRecords(changes)
}

// 送信した版だけを履歴に残す。編集経路（完了、QR、授業の再リンク等）によらず同じ比較を行う。
internal suspend fun SchedulerDao.exportRecords(root: JSONObject, key: String, ids: List<Long>,
    timestamps: List<Long>, backup: Boolean) {
    val existing = syncRecords(key)
    val byRow = existing.filter { it.rowId != null }.associateBy { it.rowId }
    val rows = root.getJSONArray(key)
    val now = System.currentTimeMillis()
    val changes = mutableListOf<SyncRecord>()
    ids.forEachIndexed { index, id ->
        val row = rows.getJSONObject(index)
        val old = byRow[id]
        val hash = row.recordDigest()
        val record = if (old != null && old.digest == hash) old else {
            val revisions = nextHistory(old?.revisions ?: "[]")
            SyncRecord(key, old?.uuid ?: UUID.randomUUID().toString(), id, hash, revisions,
                timestamps[index].takeIf { it > 0 } ?: now, old?.legacy ?: false).also { changes += it }
        }
        record.writeTo(row)
    }
    val live = ids.toHashSet()
    val deleted = if (backup) JSONArray() else rows
    existing.forEach { old ->
        if (old.rowId in live) return@forEach
        val record = if (old.rowId == null) old else old.deleted(now).also { changes += it }
        deleted.put(record.writeTo(JSONObject()))
    }
    if (backup) root.put("${key}Deleted", deleted)
    else root.put(key, JSONArray((0 until rows.length()).map { rows.getJSONObject(it) }.sortedBy { it.getString("syncId") }))
    if (changes.isNotEmpty()) upsertSyncRecords(changes)
}

// 復元前に知っていた削除を、古いバックアップ内の「不在」で取り消さない。
// 異なる内容を明示的に復元した場合は両履歴を引き継いだ新しい変更とする。
internal fun restoredRecords(previous: List<SyncRecord>, restored: List<SyncRecord>): List<SyncRecord> {
    val known = previous.associateBy { it.dataset to it.uuid }.toMutableMap()
    val result = restored.map { row ->
        val before = known.remove(row.dataset to row.uuid) ?: return@map row
        if (before == row) return@map row
        val revisions = sortedSetOf<String>()
        for (history in listOf(before.revisions, row.revisions)) {
            val array = JSONArray(history)
            for (i in 0 until array.length()) revisions.add(array.getString(i))
        }
        if (before.digest != row.digest) revisions.add(UUID.randomUUID().toString())
        require(revisions.size <= MAX_RECORD_REVISIONS)
        row.copy(revisions = JSONArray(revisions.toList()).toString())
    }
    return result + known.values.filter { it.rowId == null }
}

internal suspend fun SchedulerDao.applyRecords(
    key: String, rows: JSONArray, replaceCategory: Boolean, delete: suspend (Long) -> Unit,
    save: suspend (JSONObject, Long?) -> Long
) {
    val previous = syncRecords(key).associateBy { it.uuid }
    val reusable = mutableMapOf<String, ArrayDeque<Long>>()
    if (replaceCategory) {
        // 採用済みの行数・UUIDは変えず、内容が変わらない場合だけ端末の行番号を再利用する。
        val selected = (0 until rows.length()).mapTo(hashSetOf()) { rows.getJSONObject(it).getString("syncId") }
        for (old in previous.values) {
            if (old.uuid in selected) continue
            deleteRecordMapping(key, old.uuid)
            if (old.rowId != null) reusable.getOrPut(old.digest) { ArrayDeque() }.addLast(old.rowId)
        }
    }
    val seen = hashSetOf<String>()
    val changes = mutableListOf<SyncRecord>()
    for (i in 0 until rows.length()) {
        val row = rows.getJSONObject(i)
        val uuid = row.getString("syncId")
        require(seen.add(uuid))
        val old = previous[uuid]
        val id = if (row.optBoolean("deleted")) {
            old?.rowId?.let { delete(it) }
            null
        } else save(row, old?.rowId ?: reusable[row.recordDigest()]?.removeFirstOrNull())
        val record = row.asRecord(key, id)
        if (old != null) {
            val history = row.recordHistory()
            val before = JSONArray(old.revisions)
            require((0 until before.length()).all { before.getString(it) in history })
            require(record.digest == old.digest || history.size > before.length())
        }
        if (record != old) changes += record
    }
    for (ids in reusable.values) for (id in ids) delete(id)
    if (changes.isNotEmpty()) upsertSyncRecords(changes)
}
