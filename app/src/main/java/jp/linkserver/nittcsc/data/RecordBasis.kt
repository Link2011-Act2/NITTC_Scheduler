package jp.linkserver.nittcsc.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// DB66 の同期メタデータに専用の名前空間を持つ。通常の更新時刻や端末登録とは独立。
// origin はこのDB・カテゴリの識別子。復元時には引き継がない。
internal const val RECORD_BASES = "recordBases"
internal const val RECORD_AGREEMENTS = "recordAgreements"
internal const val UNBASED = "legacy"
internal const val RESTORED = "restored"
internal const val NATIVE = "native"

internal fun JSONArray.recordHash(): String = sha256String((0 until length()).map {
    val row = getJSONObject(it)
    listOf(row.getString("syncId"), row.recordDigest(), row.getLong("updatedAt"),
        row.recordHistory().joinToString(","), row.optBoolean("legacy")).joinToString("/")
}.sorted().joinToString("\n"))

internal fun JSONObject.recordState(key: String): JSONObject {
    val state = optJSONObject(RECORD_BASES)?.getJSONObject(key)
    if (state != null) return state
    // 単体のデータセットを扱うローカル処理用。通信では双方の状態を必須にする。
    val rows = getJSONArray(key)
    val legacy = (0 until rows.length()).any { rows.getJSONObject(it).optBoolean("legacy") }
    return JSONObject().put("mode", if (legacy) UNBASED else NATIVE)
}

internal suspend fun SchedulerDao.resetRecordBasis(key: String, mode: String) {
    clearRecordPending(key)
    upsertSyncDatasetMeta(SyncDatasetMetaEntity("record-origin/$key", 1, UUID.randomUUID().toString()))
    upsertSyncDatasetMeta(SyncDatasetMetaEntity("record-base/$key", 1, mode))
}

internal suspend fun SchedulerDao.exportRecordBases(root: JSONObject, meta: Map<String, SyncDatasetMetaEntity>) {
    val bases = JSONObject()
    for (key in recordDatasets) {
        val origin = meta["record-origin/$key"] ?: SyncDatasetMetaEntity(
            "record-origin/$key", 1, UUID.randomUUID().toString()
        ).also { upsertSyncDatasetMeta(it) }
        val mode = meta["record-base/$key"]?.lastUpdatedByDeviceId ?: root.recordState(key).getString("mode")
        if (mode == UNBASED && meta["record-base/$key"] == null) {
            upsertSyncDatasetMeta(SyncDatasetMetaEntity("record-base/$key", 1, mode))
        }
        val state = JSONObject().put("origin", origin.lastUpdatedByDeviceId).put("generation", origin.lastUpdatedAt)
            .put("mode", mode)
        val prefix = "record-pending/$key/"
        meta.values.singleOrNull { it.datasetKey.startsWith(prefix) }?.let {
            val (group, goal, before) = it.datasetKey.removePrefix(prefix).split('/')
            state.put("pending", JSONObject().put("group", group).put("goal", goal)
                .put("before", before).put("peer", it.lastUpdatedByDeviceId))
        }
        bases.put(key, state)
    }
    root.put(RECORD_BASES, bases)
}

internal fun JSONObject.agreement(key: String): JSONObject? =
    optJSONObject(RECORD_AGREEMENTS)?.optJSONObject(key)

internal fun JSONObject.baselineDigest(key: String): String =
    sha256String(key + "/" + ownerDigests().toString())

internal suspend fun SchedulerDao.stageRecordBases(current: JSONObject, merged: JSONObject) {
    for (key in recordDatasets) {
        if (!merged.has(key)) continue
        val state = current.recordState(key)
        val agreement = merged.agreement(key)
        if (agreement == null) {
            val mode = state.getString("mode")
            require(!state.has("pending") && mode != UNBASED && mode != RESTORED)
            require(mode == NATIVE || merged.recordState(key).getString("mode") == mode)
            continue
        }
        val origin = state.getString("origin")
        val group = UUID.fromString(agreement.getString("group")).toString()
        val goal = merged.getJSONArray(key).recordHash()
        require(agreement.getString("goal") == goal)
        val participants = agreement.getJSONObject("participants")
        require(participants.length() == 2 && participants.getString(origin) == current.baselineDigest(key))
        val peer = participants.keys().asSequence().single { it != origin }
        require(UUID.fromString(peer).toString() == peer)
        val before = participants.getString(peer)
        require(TaskAttachment.HASH.matches(before))
        val mode = state.getString("mode")
        require(mode in listOf(UNBASED, RESTORED, NATIVE, group))
        if (mode == group) require(current.getJSONArray(key).recordHash() == goal)
        if (mode == NATIVE || mode == RESTORED) {
            val rows = merged.getJSONArray(key)
            val selected = (0 until rows.length()).mapTo(hashSetOf()) { rows.getJSONObject(it).getString("syncId") }
            val previous = current.getJSONArray(key)
            for (i in 0 until previous.length()) {
                val old = previous.getJSONObject(i)
                if (mode == NATIVE || old.optBoolean("deleted")) require(old.getString("syncId") in selected)
            }
        }
        state.optJSONObject("pending")?.let {
            require(it.getString("peer") == peer && it.getString("group") == group)
        }
        clearRecordPending(key)
        upsertSyncDatasetMeta(SyncDatasetMetaEntity("record-pending/$key/$group/$goal/$before",
            System.currentTimeMillis(), peer))
    }
}

// UUID・版・内容は順序非依存で照合。端末固有のIDと更新時刻メタデータは対象外。
internal fun JSONObject.syncProof(): JSONObject = JSONObject().also { proof ->
    for (key in syncDatasetKeys(this) + SECOND_TERM_START_SYNC_KEY) {
        if (!has(key)) continue
        proof.put(key, if (key in recordDatasets) getJSONArray(key).recordHash() else sha256String(get(key).toString()))
    }
}
