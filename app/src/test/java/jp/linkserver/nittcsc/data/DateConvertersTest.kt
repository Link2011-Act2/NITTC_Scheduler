package jp.linkserver.nittcsc.data

import java.time.LocalDate
import java.time.format.DateTimeParseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DateConvertersTest {
    private val converter = Converters()

    @Test fun storedDatesMatchIsoParserAcrossLeapYearsAndExtendedYears() {
        assertNull(converter.toLocalDate(null))
        for (year in listOf(-1, 0, 1, 1900, 2000, 2026, 2028, 9999, 10000)) {
            val start = LocalDate.of(year, 1, 1)
            repeat(start.lengthOfYear()) { index ->
                val date = start.plusDays(index.toLong())
                assertEquals(date, converter.toLocalDate(converter.fromLocalDate(date)))
            }
        }
    }

    @Test fun malformedDatesKeepIsoParserErrors() {
        for (input in listOf("2026-02-29", "2026-13-01", "2026-01-00", "2026-0A-01", "2026-1-3", "2026/01/01", "")) {
            assertThrows(DateTimeParseException::class.java) { converter.toLocalDate(input) }
        }
    }
}
