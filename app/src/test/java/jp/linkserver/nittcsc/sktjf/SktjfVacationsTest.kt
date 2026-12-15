package jp.linkserver.nittcsc.sktjf

import jp.linkserver.nittcsc.data.DayType
import jp.linkserver.nittcsc.data.DayTypeEntity
import jp.linkserver.nittcsc.data.SchoolVacationBackup
import jp.linkserver.nittcsc.data.withSchoolVacations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.time.LocalDate

class SktjfVacationsTest {
    private val repository = "example/SKTJF"
    private val revision = "2026.F.1"
    private val url = "https://github.com/$repository/releases/download/$revision/vacations.json"
    private val document = """
        {"format":"SKTJF-VACATIONS","schemaVersion":1,"schoolId":"nittc","revision":"2026.F.1","periods":[{
          "id":"2026-year_end","type":"year_end","name":"学年末休業","start":"2027-02-20",
          "end":null,"confirmedThrough":"2027-03-31","estimatedEndMonth":4,
          "sources":[{"name":"calendar.pdf","url":null,"sha256":"${"a".repeat(64)}","page":1}]
        }]}
    """.trimIndent()

    private fun asset(json: String): SktjfVacationAsset {
        val digest = MessageDigest.getInstance("SHA-256").digest(json.toByteArray()).joinToString("") { "%02x".format(it) }
        val manifest = """
            {"format":"SKTJF-VACATIONS-MANIFEST","manifestVersion":1,"schoolId":"nittc","revision":"$revision",
             "asset":{"name":"vacations.json","url":"$url","sha256":"$digest","dataFormatVersion":1}}
        """.trimIndent().toByteArray()
        return SktjfVacationJson.manifest(manifest, repository, revision)
    }

    @Test fun unfinishedYearEndOnlyCoversTheConfirmedPeriod() {
        val period = SktjfVacationJson.periods(document.toByteArray(), asset(document)).single()
        assertEquals("2026-year_end", period.id)
        assertNull(period.end)
        assertTrue(period.covers(LocalDate.parse("2027-02-20")))
        assertTrue(period.covers(LocalDate.parse("2027-03-31")))
        assertFalse(period.covers(LocalDate.parse("2027-04-01")))
    }

    @Test fun explicitEndCanExtendTheSameEventIntoNextYear() {
        val resolved = document.replace("\"end\":null", "\"end\":\"2027-04-05\"")
            .replace("2027-03-31", "2027-04-05").replace("\"estimatedEndMonth\":4", "\"estimatedEndMonth\":null")
        val period = SktjfVacationJson.periods(resolved.toByteArray(), asset(resolved)).single()
        assertEquals("2026-year_end", period.id)
        assertTrue(period.covers(LocalDate.parse("2027-04-05")))
        assertFalse(period.covers(LocalDate.parse("2027-04-06")))
    }

    @Test fun rejectsTamperedDataAndInvalidFormatVersion() {
        assertThrows(IllegalArgumentException::class.java) {
            SktjfVacationJson.periods((document + " ").toByteArray(), asset(document))
        }
        val invalid = document.replace("\"schemaVersion\":1", "\"schemaVersion\":2")
        assertThrows(IllegalArgumentException::class.java) {
            SktjfVacationJson.periods(invalid.toByteArray(), asset(invalid))
        }
    }

    @Test fun removesOnlyTheOverlayWhenAnOpenEndedVacationIsDeleted() {
        val period = SktjfVacationJson.periods(document.toByteArray(), asset(document)).single()
        val vacation = updatedSchoolVacations(revision, listOf(period), emptyList()).single()
        val march = LocalDate.parse("2027-03-31")
        val april = march.plusDays(1)
        val base = listOf(DayTypeEntity(march, DayType.A), DayTypeEntity(april, DayType.B))
        val applied = base.withSchoolVacations(listOf(vacation)).associateBy { it.date }
        assertEquals(DayType.HOLIDAY, applied[march]?.dayType)
        assertEquals(DayType.B, applied[april]?.dayType)
        assertEquals(base, base.withSchoolVacations(listOf(vacation.copy(local = null))))
    }

    @Test fun onlyANewerReleaseReplacesEditsAndDeletions() {
        val period = SktjfVacationJson.periods(document.toByteArray(), asset(document)).single()
        val initial = updatedSchoolVacations(revision, listOf(period), emptyList()).single()
        val edited = initial.copy(local = initial.base.copy(name = "春休み"))
        val end = LocalDate.parse("2027-04-05")
        val remote = period.copy(end = end, confirmedThrough = end, estimatedEndMonth = null)
        for (local in listOf(edited, edited.copy(local = null))) {
            assertTrue(updatedSchoolVacations(revision, listOf(period), listOf(local)).isEmpty())
            val change = updatedSchoolVacations("2027.S.1", listOf(remote), listOf(local)).single()
            assertEquals(initial.id, change.id)
            assertEquals(end, change.local?.end)
            assertEquals(change.base, change.local)
            assertTrue(updatedSchoolVacations(revision, listOf(period), listOf(change)).isEmpty())
            assertEquals(listOf(local), SchoolVacationBackup.decode(SchoolVacationBackup.encode(listOf(local))))
        }
    }

    @Test fun oldSplitReleasesRespectGapsAndNeverRestoreAnObsoleteSpring() {
        val old = SktjfVacationJson.periods(document.toByteArray(), asset(document)).single()
        val april = old.confirmedThrough.plusDays(1)
        val last = april.plusDays(4)
        val spring = old.copy(id = "2027-spring", type = "spring", name = "春季休業", start = april,
            end = last, confirmedThrough = last, estimatedEndMonth = null, sources = old.sources.map { it.copy(page = 2) })
        val prior = updatedSchoolVacations(revision, listOf(old), emptyList())
        val merged = updatedSchoolVacations("2027.S.0", listOf(spring, old), emptyList()).single()
        assertEquals(merged, updatedSchoolVacations("2027.S.0", listOf(spring), prior).single())
        assertEquals(old.id, merged.id)
        assertEquals(old.start, merged.base.start)
        assertEquals(last, merged.base.end)
        assertEquals(2, org.json.JSONArray(merged.sources).length())
        for (periods in listOf(listOf(spring), listOf(old, spring))) {
            assertEquals(listOf(merged), reconfirmedSchoolVacations("2027.S.0", periods, listOf(merged)))
            assertTrue(reconfirmedSchoolVacations("2027.S.0.Beta", periods, listOf(merged)).isEmpty())
        }
        assertTrue(reconfirmedSchoolVacations("2027.S.0", listOf(old), listOf(merged)).isEmpty())
        val deleted = listOf(merged.copy(local = null))
        for (tag in listOf("2027.S.0", "2027.S.0.Beta")) {
            assertTrue(updatedSchoolVacations(tag, listOf(spring), deleted).isEmpty())
        }
        val separate = spring.copy(start = april.plusDays(1))
        val split = updatedSchoolVacations("2027.S.1", listOf(old, separate), emptyList())
        assertEquals(2, split.size)
        assertTrue(supersededSpringIds(prior, split).isEmpty())
        for (label in listOf("春季休業", "春期休業", "春休み", "学年末休業")) {
            val day = DayTypeEntity(april, DayType.HOLIDAY, schoolEventName = label)
            assertEquals(DayType.A, listOf(day).withSchoolVacations(deleted, april, april).single().dayType)
            assertEquals(DayType.HOLIDAY, listOf(day).withSchoolVacations(listOf(merged), april, april).single().dayType)
        }
    }

    @Test fun oldAndNewSeasonLabelsIdentifyTheSameOfficialHoliday() {
        val old = SktjfVacationJson.periods(document.toByteArray(), asset(document)).single()
        for ((type, season) in listOf("summer" to "夏", "winter" to "冬")) {
            val period = old.copy(id = "2026-$type", type = type, name = "${season}休み")
            val deleted = updatedSchoolVacations(revision, listOf(period), emptyList()).single().copy(local = null)
            for (suffix in listOf("期休業", "季休業", "休み")) {
                val day = DayTypeEntity(old.confirmedThrough, DayType.HOLIDAY, schoolEventName = season + suffix)
                assertEquals(DayType.A, listOf(day).withSchoolVacations(listOf(deleted)).single().dayType)
            }
        }
    }

    @Test fun keepsTransferredSchoolDays() {
        val period = SktjfVacationJson.periods(document.toByteArray(), asset(document)).single()
        val transferred = DayTypeEntity(period.start, DayType.A, overrideLessonDayOfWeek = 1)
        val change = updatedSchoolVacations(revision, listOf(period), emptyList()).single()
        assertEquals(transferred, listOf(transferred).withSchoolVacations(listOf(change)).first())
    }

    @Test fun preservesExplicitCycleOverridesWithinVacation() {
        val period = SktjfVacationJson.periods(document.toByteArray(), asset(document)).single()
        val override = DayTypeEntity(period.start, DayType.A, overrideLessonDayType = DayType.B)
        val change = updatedSchoolVacations(revision, listOf(period), emptyList()).single()
        assertEquals(override, listOf(override).withSchoolVacations(listOf(change)).first())
        assertEquals(listOf(override), listOf(override).withSchoolVacations(listOf(change.copy(local = null))))
    }

    @Test fun aprilYearEndLabelUsesPreviousYearsConfirmedRange() {
        val period = SktjfVacationJson.periods(document.toByteArray(), asset(document)).single()
        val event = updatedSchoolVacations(revision, listOf(period), emptyList()).single()
        val april = LocalDate.parse("2027-04-01")
        val days = listOf(DayTypeEntity(april, DayType.HOLIDAY, schoolEventName = "学年末休業"))
        assertEquals(DayType.A, days.withSchoolVacations(listOf(event), april, april).single().dayType)
        val confirmed = period.copy(end = april, confirmedThrough = april, estimatedEndMonth = null)
        val next = updatedSchoolVacations("2027.S.1", listOf(confirmed), listOf(event))
        assertEquals(DayType.HOLIDAY, days.withSchoolVacations(next, april, april).single().dayType)
    }

    @Test fun shorteningClearsOnlyStaleVacationLabelsAndExtensionKeepsUnderlyingB() {
        val period = SktjfVacationJson.periods(document.toByteArray(), asset(document)).single()
        val original = updatedSchoolVacations(revision, listOf(period), emptyList()).single()
        val last = LocalDate.parse("2027-03-31")
        val days = listOf(
            DayTypeEntity(last.minusDays(2), DayType.HOLIDAY, schoolEventName = "卒業式"),
            DayTypeEntity(last.minusDays(1), DayType.B),
            DayTypeEntity(last, DayType.HOLIDAY, schoolEventName = "学年末休業", schoolEventKind = "OTHER")
        )
        val short = period.copy(confirmedThrough = last.minusDays(3), start = period.start.plusDays(2))
        val updated = updatedSchoolVacations("2026.F.2", listOf(short), listOf(original)).single()
        val result = days.withSchoolVacations(listOf(updated)).associateBy { it.date }
        assertEquals(days[0], result[days[0].date])
        assertEquals(days[1], result[days[1].date])
        assertEquals(DayTypeEntity(last, DayType.A), result[last])
        val extended = updatedSchoolVacations("2026.F.3", listOf(period), listOf(updated)).single()
        assertEquals(DayType.HOLIDAY, days.withSchoolVacations(listOf(extended)).single { it.date == days[1].date }.dayType)
        assertThrows(IllegalArgumentException::class.java) { updatedSchoolVacations("2028.S.0", listOf(period), emptyList()) }
    }
}
