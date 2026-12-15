package jp.linkserver.nittcsc.sktjf

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.data.AppDatabase
import jp.linkserver.nittcsc.data.DayType
import jp.linkserver.nittcsc.data.DayTypeEntity
import jp.linkserver.nittcsc.data.SchedulerRepository
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import jp.linkserver.nittcsc.data.UiDesignPreferences
import jp.linkserver.nittcsc.data.UsageModeEntity
import jp.linkserver.nittcsc.data.getEffectiveDayType
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class SchoolVacationDistributionTest {
    @Test fun standaloneCandidateUpdatesTheSameVacationWithoutAffiliation() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
        val firstTag = "vacations-2026.F.0.Beta"
        val nextTag = "vacations-2027.S.0.Beta"
        var tags = listOf("2026.F.1.Beta", firstTag)
        var pageReads = 0
        var offline = false
        var corrupt = false
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            if (offline) throw java.io.IOException("offline")
            val request = chain.request()
            val url = request.url
            val body = if (url.host == "api.github.com") {
                pageReads++
                JSONArray(tags.map { tag ->
                    val assets = if (tag.startsWith(VACATION_TAG_PREFIX)) listOf(VACATION_MANIFEST_NAME, VACATION_ASSET_NAME)
                        else listOf("manifest.json", "1-1.sktjf.json")
                    JSONObject().put("tag_name", tag).put("draft", false).put("prerelease", true)
                        .put("published_at", "2026-04-01T00:00:00Z")
                        .put("assets", JSONArray(assets.map { JSONObject().put("name", it) }))
                }).toString().toByteArray()
            } else {
                assertEquals("github.com", url.host)
                assertEquals(listOf("example", "SKTJF", "releases", "download"), url.pathSegments.take(4))
                val tag = url.pathSegments[4]
                assertTrue(tag in listOf(firstTag, nextTag))
                if (corrupt && url.pathSegments.last() == VACATION_ASSET_NAME) byteArrayOf(0) else testAssets.open("school-vacations/$tag/${url.pathSegments.last()}").use { it.readBytes() }
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val client = SktjfDistributionClient("example/SKTJF", http, beta = true)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.schedulerDao()
            val repo = SchedulerRepository(db, UiDesignPreferences(context))
            val march = LocalDate.parse("2027-03-31")
            val april = march.plusDays(1)
            val id = "2026-year_end"
            dao.upsertUsageMode(UsageModeEntity(mode = SchedulerUsageMode.NITTC.name))
            dao.upsertDayTypes(listOf(DayTypeEntity(march, DayType.A), DayTypeEntity(april, DayType.A)))
            assertEquals(SktjfDiscoveryResult.Found("2026.F.1.Beta"), client.discover(2026, "F"))
            assertEquals(SktjfDiscoveryResult.Found(firstTag), client.discoverVacations(2026))
            var calendarChanges = 0
            suspend fun refresh(year: Int = 2026) = checkSchoolData(repo, client, year, "F", true, null, { null }, { false }, true) {
                calendarChanges++
            }
            val start = LocalDate.parse("2027-02-20")
            val end = LocalDate.parse("2027-04-05")
            repo.upsertLongBreak(null, "春休み", start, march)
            pageReads = 0
            assertEquals(SktjfAutomaticCheckResult.NoUpdate, refresh())
            assertEquals(1, pageReads)
            assertEquals(DayType.HOLIDAY, dao.getEffectiveDayType(march)?.dayType)
            assertEquals(DayType.A, dao.getEffectiveDayType(april)?.dayType)
            val original = dao.getSchoolVacations().single()
            assertNull(original.base.end)
            assertEquals(4, original.base.estimatedEndMonth)
            assertEquals(SktjfDiscoveryResult.NotPublished, client.discoverVacations(2027))
            assertTrue(repo.deleteLongBreak(dao.getLongBreaksOnce().single()))
            repo.upsertLongBreak(null, "春休み", start, end)

            assertTrue(repo.editSchoolVacation(original, original.base.copy(name = "手動編集")))
            refresh()
            assertEquals("手動編集", dao.getSchoolVacations().single().local?.name)
            assertEquals(end, dao.getLongBreaksOnce().single().endDate)
            assertTrue(repo.editSchoolVacation(dao.getSchoolVacations().single(), null))
            refresh()
            assertNull(dao.getSchoolVacations().single().local)
            tags = tags + nextTag
            val saved = dao.getSchoolVacations()
            offline = true
            assertEquals(SktjfAutomaticCheckResult.Failed, refresh())
            offline = false
            corrupt = true
            assertEquals(SktjfAutomaticCheckResult.Failed, refresh())
            assertEquals(saved, dao.getSchoolVacations())
            assertEquals(end, dao.getLongBreaksOnce().single().endDate)
            corrupt = false
            refresh()
            assertTrue(dao.getLongBreaksOnce().isEmpty())
            refresh(2027)
            val final = dao.getSchoolVacations().single()
            assertEquals(id, final.id)
            assertEquals(final.base, final.local)
            assertEquals(DayType.HOLIDAY, dao.getEffectiveDayType(april)?.dayType)
            assertEquals(DayType.A, dao.getDayType(april)?.dayType)
            assertEquals(end, final.local?.end)
            assertEquals("2027.S.0.Beta", final.revision)

            repo.upsertLongBreak(null, "春期休業", start.plusDays(2), end)
            calendarChanges = 0
            offline = true
            assertEquals(SktjfAutomaticCheckResult.Failed, refresh(2027))
            offline = false
            corrupt = true
            assertEquals(SktjfAutomaticCheckResult.Failed, refresh(2027))
            assertEquals(1, dao.getLongBreaksOnce().size)
            assertEquals(0, calendarChanges)
            corrupt = false
            refresh(2027)
            assertTrue(dao.getLongBreaksOnce().isEmpty())
            assertEquals(1, calendarChanges)
            refresh(2027)
            assertEquals(1, calendarChanges)
            assertEquals(final, dao.getSchoolVacations().single())
        } finally {
            db.close()
        }
    }
}
