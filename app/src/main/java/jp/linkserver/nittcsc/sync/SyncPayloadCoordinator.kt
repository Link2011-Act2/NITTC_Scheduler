package jp.linkserver.nittcsc.sync

import jp.linkserver.nittcsc.data.SchedulerRepository
import jp.linkserver.nittcsc.data.SyncRegisteredDeviceEntity
import jp.linkserver.nittcsc.data.requireCompatibleSyncProtocols
import jp.linkserver.nittcsc.data.lessonSyncPartition
import jp.linkserver.nittcsc.data.lessonPartitionKeys
import jp.linkserver.nittcsc.data.syncDatasetKeys
import jp.linkserver.nittcsc.data.recordDatasets
import org.json.JSONObject

internal class SyncPayloadCoordinator(
    private val nowProvider: () -> Long = System::currentTimeMillis
) {
    fun detectConflicts(
        localPayload: JSONObject,
        remotePayload: JSONObject,
        registeredDevice: SyncRegisteredDeviceEntity?,
        forceConflictOnDifference: Boolean
    ): List<SyncConflict> {
        requireCompatibleSyncProtocols(localPayload, remotePayload)
        val localDeviceName = localPayload.getJSONObject("device").optString("deviceName").ifBlank { "この端末" }
        val remoteDeviceName = remotePayload.getJSONObject("device").optString("deviceName").ifBlank { "相手端末" }
        val conflicts = mutableListOf<SyncConflict>()

        commonDatasets(localPayload, remotePayload).forEach { key ->
            if (key in recordDatasets) {
                if (categorySnapshot(key, datasetLabel(key), localPayload, remotePayload, emptyMap(), conflicts)) return@forEach
                mergeRecords(key, datasetLabel(key), localPayload, remotePayload, emptyMap(), conflicts,
                    localDeviceName, remoteDeviceName)
                return@forEach
            }
            val localContent = localPayload.opt(key)?.toString() ?: ""
            val remoteContent = remotePayload.opt(key)?.toString() ?: ""
            if (localContent == remoteContent) return@forEach

            val localUpdatedAt = metadataTimestamp(localPayload, key)
            val remoteUpdatedAt = metadataTimestamp(remotePayload, key)
            val bothChanged = hasSyncConflict(
                forceConflictOnDifference = forceConflictOnDifference,
                localUpdatedAt = localUpdatedAt,
                remoteUpdatedAt = remoteUpdatedAt,
                lastSyncedAt = registeredDevice.lastSyncedAt(key)
            )
            if (bothChanged) {
                conflicts += SyncConflict(
                    datasetKey = key,
                    label = datasetLabel(key),
                    localUpdatedAt = localUpdatedAt,
                    remoteUpdatedAt = remoteUpdatedAt,
                    localDeviceName = localDeviceName,
                    remoteDeviceName = remoteDeviceName
                )
            }
        }
        return conflicts
    }

    fun buildMergedPayload(
        localPayload: JSONObject,
        remotePayload: JSONObject,
        remoteDeviceId: String,
        resolutions: Map<String, SyncChoice>
    ): JSONObject {
        requireCompatibleSyncProtocols(localPayload, remotePayload)
        val merged = JSONObject(localPayload.toString())
        val agreements = JSONObject()
        merged.put(jp.linkserver.nittcsc.data.RECORD_AGREEMENTS, agreements)
        val metadata = JSONObject()
        val now = nowProvider()
        val localMeta = localPayload.getJSONObject("metadata")
        val remoteMeta = remotePayload.getJSONObject("metadata")
        val commonDatasetKeys = commonDatasets(localPayload, remotePayload).toSet()

        commonDatasetKeys.forEach { key ->
            val localUpdatedAt = metadataTimestamp(localPayload, key)
            val remoteUpdatedAt = metadataTimestamp(remotePayload, key)
            if (key in recordDatasets) {
                val category = categorySnapshot(key, datasetLabel(key), localPayload, remotePayload, resolutions, null, agreements)
                val rows = if (category) agreements.getJSONObject(key).remove("rows")
                    else mergeRecords(key, datasetLabel(key), localPayload, remotePayload, resolutions)
                merged.put(key, rows)
                if (!category && localPayload.has("recordBases")) {
                    val groups = listOf(localPayload, remotePayload).map {
                        it.getJSONObject("recordBases").getJSONObject(key).getString("mode")
                    }.filter { it != jp.linkserver.nittcsc.data.NATIVE }.distinct()
                    if (groups.isNotEmpty()) merged.getJSONObject("recordBases").getJSONObject(key).put("mode", groups.single())
                }
                metadata.put(key, JSONObject().put("updatedAt", maxOf(localUpdatedAt, remoteUpdatedAt))
                    .put("updatedByDeviceId", localPayload.getJSONObject("device").optString("deviceId")))
                return@forEach
            }
            val choice = resolveSyncChoice(
                datasetKey = key,
                resolutions = resolutions,
                localUpdatedAt = localUpdatedAt,
                remoteUpdatedAt = remoteUpdatedAt
            )
            val sourcePayload = if (choice == SyncChoice.LOCAL || !remotePayload.has(key)) {
                localPayload
            } else {
                remotePayload
            }
            val sourceMeta = if (sourcePayload === localPayload) localMeta else remoteMeta
            merged.put(key, sourcePayload.get(key))
            metadata.put(
                key,
                JSONObject().also { item ->
                    val sourceUpdatedAt = sourceMeta.optJSONObject(key)?.optLong("updatedAt", 0L) ?: 0L
                    // 単なる転送で更新時刻を進めない。明示的な競合解決だけを新しい変更とする。
                    item.put("updatedAt", if (key in resolutions && localPayload.opt(key).toString() != remotePayload.opt(key).toString())
                        maxOf(now, localUpdatedAt, remoteUpdatedAt) else sourceUpdatedAt)
                    item.put(
                        "updatedByDeviceId",
                        sourceMeta.optJSONObject(key)?.optString(
                            "updatedByDeviceId",
                            if (sourcePayload === localPayload) "" else remoteDeviceId
                        ) ?: ""
                    )
                }
            )
        }

        syncDatasetKeys(localPayload, remotePayload)
            .filter { it !in commonDatasetKeys }
            .forEach { key ->
                val source = if (localPayload.has(key)) localPayload else remotePayload
                val sourceMeta = if (source === localPayload) localMeta else remoteMeta
                if (source.has(key)) merged.put(key, source.get(key))
                metadata.put(key, sourceMeta.optJSONObject(key) ?: JSONObject())
            }

        for (key in merged.lessonPartitionKeys()) {
            val rows = merged.getJSONArray(key)
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                if (row.optString("recordType") != "sktjf-timed-replacement") continue
                val source = key + "/" + row.getString("classId")
                for (peer in listOf(localPayload, remotePayload)) {
                    val available = peer.optJSONArray("timedSources")
                    require(available != null && (0 until available.length()).any { available.getString(it) == source }) {
                        "先に両端末で同じ公式時間割を取り込んでください。"
                    }
                }
            }
        }
        merged.put("metadata", metadata)
        return merged
    }

    private fun metadataTimestamp(payload: JSONObject, key: String): Long {
        return payload.getJSONObject("metadata").optJSONObject(key)?.optLong("updatedAt", 0L) ?: 0L
    }

    private fun commonDatasets(localPayload: JSONObject, remotePayload: JSONObject): List<String> {
        return syncDatasetKeys(localPayload, remotePayload)
            .filter { key -> localPayload.has(key) && remotePayload.has(key) }
    }

    private fun datasetLabel(key: String): String {
        lessonSyncPartition(key)?.let { partition ->
            return "${partition.academicYear}年度${if (partition.term.name == "FIRST") "前期" else "後期"}の時間割"
        }
        return when (key) {
        SchedulerRepository.DATASET_TASKS -> "課題"
        SchedulerRepository.DATASET_PLANS -> "予定"
        SchedulerRepository.DATASET_LESSONS -> "時間割"
        SchedulerRepository.DATASET_DAY_TYPES -> "A/B表"
        SchedulerRepository.DATASET_LONG_BREAKS -> "長期休み"
        SchedulerRepository.DATASET_CANCELLED_LESSONS -> "休講情報"
        SchedulerRepository.DATASET_CHANGED_LESSONS -> "授業変更"
        SchedulerRepository.DATASET_LESSON_NOTES -> "授業メモ"
        SchedulerRepository.DATASET_EXAM_TIMETABLES -> "テスト時間割"
        else -> key
        }
    }

    private fun SyncRegisteredDeviceEntity?.lastSyncedAt(key: String): Long {
        val device = this ?: return 0L
        return when (key) {
            SchedulerRepository.DATASET_TASKS -> device.lastTasksSyncAt
            SchedulerRepository.DATASET_PLANS -> device.lastPlansSyncAt
        SchedulerRepository.DATASET_LESSONS -> device.lastLessonsSyncAt
            SchedulerRepository.DATASET_DAY_TYPES -> device.lastDayTypesSyncAt
            SchedulerRepository.DATASET_LONG_BREAKS -> device.lastLongBreaksSyncAt
            SchedulerRepository.DATASET_CANCELLED_LESSONS -> device.lastCancelledLessonsSyncAt
            SchedulerRepository.DATASET_CHANGED_LESSONS -> device.lastChangedLessonsSyncAt
            SchedulerRepository.DATASET_LESSON_NOTES -> device.lastLessonNotesSyncAt
            SchedulerRepository.DATASET_EXAM_TIMETABLES -> device.lastExamTimetablesSyncAt
        else -> if (lessonSyncPartition(key) != null) {
            runCatching { JSONObject(device.lastLessonPartitionsSyncAt).optLong(key, 0L) }.getOrDefault(0L)
        } else 0L
        }
    }
}

internal fun hasSyncConflict(
    forceConflictOnDifference: Boolean,
    localUpdatedAt: Long,
    remoteUpdatedAt: Long,
    lastSyncedAt: Long
): Boolean {
    return forceConflictOnDifference ||
        lastSyncedAt <= 0L || (localUpdatedAt > lastSyncedAt) == (remoteUpdatedAt > lastSyncedAt)
}

internal fun resolveSyncChoice(
    datasetKey: String,
    resolutions: Map<String, SyncChoice>,
    localUpdatedAt: Long,
    remoteUpdatedAt: Long
): SyncChoice {
    return resolutions[datasetKey]
        ?: if (datasetKey == SchedulerRepository.DATASET_CANCELLED_LESSONS) {
            resolutions[SchedulerRepository.DATASET_LESSONS]
        } else {
            null
        }
        ?: if (remoteUpdatedAt > localUpdatedAt) SyncChoice.REMOTE else SyncChoice.LOCAL
}
