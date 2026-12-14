package jp.linkserver.nittcsc.sktjf

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import jp.linkserver.nittcsc.data.*
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class SchoolDataUpdateTest {
    private val date = LocalDate.of(2026, 4, 6)
    private val published = "2026-04-01T00:00:00Z"

    private fun releaseFile(tag: String, file: String): String {
        val ref = """[{"sourceId":"src","page":1}]"""
        val slots = (1..5).joinToString { day ->
            val state = if (day == 1) "PRESENT" else "EMPTY"
            """{"dayOfWeek":$day,"period":1,"state":"$state","sources":$ref}"""
        }
        val type = if (tag == "2026.S.1") "B" else "A"
        val subject = if (tag == "2026.S.2") "英語" else "数学"
        val data = """{"format":"SKTJF","schemaVersion":1,"schoolId":"nittc","academicYear":2026,
            "term":{"code":"S","start":"$date","end":"$date"},"revision":"$tag","classId":"1-1",
            "sources":[{"id":"src","name":"synthetic.pdf","sha256":"${"a".repeat(64)}"}],
            "periods":[{"number":1,"start":"08:40","end":"10:10"}],"slotCoverage":[$slots],
            "lessons":[{"id":"math","cycle":"WEEKLY","dayOfWeek":1,"period":1,"subject":"$subject",
            "teachers":[],"rooms":[],"conditions":{"all":[],"none":[]},"kind":"NORMAL","sources":$ref}],
            "calendar":[{"date":"$date","dayType":"$type","sources":$ref}]}"""
        if (file != "manifest.json") return data
        val digest = MessageDigest.getInstance("SHA-256").digest(data.toByteArray()).joinToString("") { "%02x".format(it) }
        return """{"format":"SKTJF-MANIFEST","manifestVersion":1,"schoolId":"nittc","academicYear":2026,
            "term":"S","revision":"$tag","publishedAt":"$published","dataFormatVersion":1,"classIds":["1-1"],
            "assets":[{"classId":"1-1","name":"1-1.sktjf.json","dataFormatVersion":1,"sha256":"$digest",
            "url":"https://github.com/example/SKTJF/releases/download/$tag/1-1.sktjf.json"}]}"""
    }

    @Test fun onlyVerifiedEqualTimetablesSkipDownloadsAndMissingHistoryNeverHidesUpdates() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.schedulerDao()
            dao.upsertSettings(SettingsEntity(termStart = date, termEnd = date))
            dao.upsertUsageMode(UsageModeEntity(mode = "NITTC"))
            dao.upsertNittcProfiles(listOf(NittcProfileEntity(2026, "UNDERGRADUATE", 1, "1-1", false, false)))
            var latest = "2026.S.0"
            var oldStatus = 200
            var invalidVacation = false
            val downloads = mutableListOf<String>()
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                var status = 200
                val body = if (url.host == "api.github.com") {
                    val assets = if (invalidVacation) """[{"name":"$VACATION_MANIFEST_NAME"},{"name":"$VACATION_ASSET_NAME"}]""" else "[]"
                    """[{"tag_name":"$latest","draft":false,"prerelease":false,"published_at":"$published","assets":$assets}]"""
                } else {
                    val tag = url.pathSegments[4]
                    downloads.add(tag)
                    if (tag == "2026.S.0") status = oldStatus
                    releaseFile(tag, url.pathSegments.last())
                }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("test")
                    .body(body.toResponseBody()).build()
            }.build()
            val client = SktjfDistributionClient("example/SKTJF", http)
            fun repo() = SchedulerRepository(db, UiDesignPreferences(context))
            suspend fun check(): SktjfAutomaticCheckResult {
                downloads.clear()
                return checkSchoolData(repo(), client, 2026, "S", true, null, { null }, { false }, true, {})
            }
            val first = (check() as SktjfAutomaticCheckResult.Available).offer.document
            val preview = (repo().previewSktjf(first) as SktjfPreviewResult.Ready).preview
            assertEquals(SktjfApplyResult.Applied, preview.applyToEmptyTerm(repo()::applySktjf))
            latest = "2026.S.1"
            oldStatus = 503
            assertEquals(SktjfAutomaticCheckResult.Failed, check())
            assertEquals(DayType.B, dao.getDayType(date)?.dayType)
            assertNull(dao.getSchoolCalendarRevision(2026, "S")!!.equivalentTo)
            oldStatus = 200
            assertEquals(SktjfAutomaticCheckResult.NoUpdate, check())
            assertEquals(listOf(latest, latest, first.revision, first.revision), downloads)
            assertEquals(SktjfAutomaticCheckResult.NoUpdate, check())
            assertTrue(downloads.isEmpty())
            val payload = repo().exportSyncPayload()
            val days = payload.getJSONArray(SchedulerRepository.DATASET_DAY_TYPES)
            days.getJSONObject(0).put("dayType", "A")
            repo().applySyncPayload(JSONObject().putCurrentSyncProtocolVersion()
                .put(SECOND_TERM_START_SYNC_KEY, payload.getString(SECOND_TERM_START_SYNC_KEY))
                .put(SchedulerRepository.DATASET_DAY_TYPES, days))
            assertFalse(dao.getSktjfSourceStates().single().requiresRelinking)
            assertTrue(dao.getSchoolCalendarRevision(2026, "S")!!.needsRefresh)
            assertNull(dao.getSchoolCalendarRevision(2026, "S")!!.equivalentTo)
            latest = "2026.S.0"
            assertEquals(SktjfAutomaticCheckResult.NoUpdate, check())
            assertTrue(downloads.isEmpty())
            latest = "2026.S.1"
            assertEquals(SktjfAutomaticCheckResult.NoUpdate, check())
            assertEquals(DayType.B, dao.getDayType(date)?.dayType)
            latest = "2026.S.2"
            repeat(2) {
                assertEquals(latest, (check() as SktjfAutomaticCheckResult.Available).offer.document.revision)
                assertEquals(DayType.A, dao.getDayType(date)?.dayType)
                assertEquals(first.revision, dao.getSktjfSourceStates().single().revision)
                assertNull(dao.getSchoolCalendarRevision(2026, "S")!!.equivalentTo)
            }
            oldStatus = 404
            val missingHistory = check() as SktjfAutomaticCheckResult.Available
            assertEquals(latest, missingHistory.offer.document.revision)
            assertFalse(missingHistory.retryCalendar)
            invalidVacation = true
            val partial = check() as SktjfAutomaticCheckResult.Available
            assertEquals(missingHistory.offer, partial.offer)
            assertTrue(partial.retryCalendar)
            assertTrue(dao.getSchoolVacations().isEmpty())
        } finally { db.close() }
    }
}
