package jp.linkserver.nittcsc.sync

import jp.linkserver.nittcsc.data.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class RecordMergeTest {
    private val engine = SyncPayloadCoordinator { 200 }
    private fun row(title: String): JSONObject {
        val id = UUID.randomUUID().toString()
        return JSONObject().put("syncId", id).put("title", title).put("subject", "")
            .put("dueDate", "2026-12-19").put("createdDate", "2026-12-18")
            .put("dueHour", 23).put("dueMinute", 59).put("reminderHour", 20).put("reminderMinute", 0)
            .put("isCompleted", false).put("reminderEnabled", false).put("useTeacherMatching", false)
            .put("updatedAt", 100L).put("revisions", JSONArray().put(id))
    }
    private fun payload(vararg rows: JSONObject) = JSONObject().putCurrentSyncProtocolVersion()
        .put(SECOND_TERM_START_SYNC_KEY, "10-1").put("device", JSONObject())
        .put("metadata", JSONObject()).put("tasks", JSONArray(rows.toList()))
    private fun edit(row: JSONObject, title: String?): JSONObject = JSONObject(row.toString()).apply {
        getJSONArray("revisions").put(UUID.randomUUID().toString())
        if (title == null) {
            keys().asSequence().toList().filterNot { it in setOf("syncId", "updatedAt", "revisions") }.forEach { remove(it) }
            put("deleted", true)
        } else put("title", title)
    }
    private fun merge(a: JSONObject, b: JSONObject, choices: Map<String, SyncChoice> = emptyMap()) =
        engine.buildMergedPayload(a, b, "b", choices)
    private fun conflicts(a: JSONObject, b: JSONObject) = engine.detectConflicts(a, b, null, true)
    private fun JSONObject.rows() = getJSONArray("tasks").let { rows ->
        (0 until rows.length()).map { rows.getJSONObject(it) }
    }

    @Test fun independentAddsAndEditsConvergeWithoutClockOrdering() {
        val x = row("同名")
        val y = row("同名")
        val shared = merge(payload(x), payload(y))
        assertEquals(2, shared.rows().size)
        val a = payload(edit(x, "A"), y)
        val b = payload(x, edit(y, "B"))
        assertTrue(conflicts(a,b).isEmpty())
        assertEquals(setOf("A", "B"), merge(a,b).rows().map { it.getString("title") }.toSet())
        assertEquals(merge(a,b).getJSONArray("tasks").toString(), merge(b,a).getJSONArray("tasks").toString())
        assertTrue(conflicts(shared, a).isEmpty())
    }

    @Test fun editConflictRequiresOneDecisionWhichDominatesBothBranches() {
        val x = row("X")
        val y = row("Y")
        val a = payload(edit(x,"A"), y)
        val b = payload(edit(x,"B"), edit(y, "C"))
        val key = conflicts(a,b).single().datasetKey
        assertTrue(runCatching { merge(a,b) }.isFailure)
        val result = merge(a,b,mapOf(key to SyncChoice.REMOTE))
        for (peer in listOf(a,b,payload(x,y))) {
            assertTrue(conflicts(result,peer).isEmpty())
            assertEquals(setOf("B","C"), merge(peer,result).rows().map { it.getString("title") }.toSet())
        }
    }

    @Test fun deletionSurvivesLongOfflineThirdPeerAndConcurrentEditNeedsChoice() {
        val x = row("X")
        val stale = payload(x)
        val a = payload(edit(x,null))
        val b = merge(stale,a)
        val c = merge(b,stale)
        assertTrue(merge(c,a).rows().single().getBoolean("deleted"))
        val concurrent = payload(edit(x,"edited"))
        val key = conflicts(c,concurrent).single().datasetKey
        val resolved = merge(c,concurrent,mapOf(key to SyncChoice.LOCAL))
        assertTrue(merge(concurrent,resolved).rows().single().getBoolean("deleted"))
        val restored = merge(c,concurrent,mapOf(key to SyncChoice.REMOTE))
        assertEquals("edited", merge(a,restored).rows().single().getString("title"))
        assertEquals(1, conflicts(restored,resolved).size)
    }

    private fun legacy(vararg items: JSONObject, id: String = UUID.randomUUID().toString()) =
        payload(*items).put(RECORD_BASES, JSONObject().put("tasks",
            JSONObject().put("mode", UNBASED).put("origin", id).put("generation", 1)))

    @Test fun legacyDifferencesRequireOneOrdinaryCategoryChoice() {
        val a = legacy(row("左"))
        for (b in listOf(legacy(row("右")), legacy(), legacy(row("右"), row("右")))) {
            val conflict = conflicts(a, b).single()
            assertEquals("tasks", conflict.datasetKey)
            assertFalse(conflict.isRecord)
            assertTrue(runCatching { merge(a, b) }.isFailure)
            assertEquals(b.rows().size, merge(a, b, mapOf("tasks" to SyncChoice.REMOTE)).rows().size)
        }
    }

    @Test fun equalCategoriesReuseOneSnapshotWithoutCollapsingDuplicates() {
        val a = legacy(row("同名"), row("同名"))
        val b = legacy(row("同名"), row("同名"))
        assertTrue(conflicts(a,b).isEmpty())
        val merged = merge(a,b)
        assertEquals(2, merged.rows().map { it.getString("syncId") }.distinct().size)
        assertEquals(merged.getJSONArray("tasks").recordHash(), merge(b,a).getJSONArray("tasks").recordHash())
    }

    @Test fun timedReplacementRequiresBothSources() {
        val partition = "lessons/2026/FIRST"
        val a = payload().put(partition, JSONArray().put(JSONObject().put("recordType","sktjf-timed-replacement").put("classId","1-1")))
        val b = payload()
        a.put("timedSources", JSONArray().put("$partition/1-1"))
        assertTrue(runCatching { merge(a,b) }.isFailure)
        b.put("timedSources", JSONArray().put("$partition/1-1"))
        assertTrue(merge(a,b).has(partition))
    }

    @Test fun staleScheduleOrNewPartitionInvalidatesSnapshot() {
        val p = payload().put("examTimetables", JSONObject())
        val digest = p.ownerDigests()
        assertTrue(p.ownerDigests().matchesOwnerDigests(digest))
        p.put("lessons/2026/FIRST",JSONArray())
        assertFalse(p.ownerDigests().matchesOwnerDigests(digest))
        p.remove("lessons/2026/FIRST")
        p.getJSONObject("examTimetables").put("days", JSONArray())
        assertFalse(p.ownerDigests().matchesOwnerDigests(digest))
    }

    @Test fun snapshotIncludesTheMetadataUsedToChooseACollection() {
        val p = payload().put("examTimetables", JSONObject())
        val base = p.ownerDigests()
        p.getJSONObject("metadata").put("examTimetables", JSONObject().put("updatedAt", 300L))
        assertFalse(p.ownerDigests().matchesOwnerDigests(base))
    }

    @Test fun inconsistentDeletionAndDuplicateRevisionsAreRejected() {
        val x = row("X")
        val bad = edit(x, null).put("title", "X")
        assertThrows(IllegalArgumentException::class.java) { merge(payload(x), payload(bad)) }
        bad.remove("title")
        bad.put("deleted", "true")
        assertThrows(IllegalArgumentException::class.java) { merge(payload(x), payload(bad)) }
        x.getJSONArray("revisions").put(x.getString("syncId"))
        assertThrows(IllegalArgumentException::class.java) { merge(payload(x), payload()) }
    }

    @Test fun lanLineLimitIsMeasuredInBytes() {
        assertEquals("数学", readSyncLine("数学\n".byteInputStream(), 6))
        assertThrows(IllegalArgumentException::class.java) { readSyncLine("数学".byteInputStream(), 5) }
    }
}
