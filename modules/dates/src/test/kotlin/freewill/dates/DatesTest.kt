package freewill.dates

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DatesTest {
    private val zone = ZoneId.of("Europe/Stockholm")
    private fun at(time: String) = LocalDateTime.parse(time).atZone(zone).toInstant().toEpochMilli()
    /** A Tuesday. */
    private val now = at("2026-12-29T10:00")
    private fun find(text: String) = Dates(zone).find(text, now, now)

    @Test fun `finds a day with its time`() = mapOf(
        "Dinner at the harbour on Thursday, half past six?" to "2026-12-31T18:30", "Tomorrow at 8 then" to "2026-12-30T08:00", "See you Friday 15:00" to "2027-01-01T15:00", "Tonight at 7?" to "2026-12-29T19:00",
        "The meeting is on 5 January at 9:30 am" to "2027-01-05T09:30", "Jan 12, 4pm works" to "2027-01-12T16:00", "Lunch tomorrow, quarter to one" to "2026-12-30T12:45", "2027-02-01 14:00" to "2027-02-01T14:00",
    ).forEach { (text, time) -> assertEquals(text, at(time), find(text)?.at) }

    @Test fun `says it as people do`() {
        assertEquals("Thursday 18:30", find("Thursday, half past six?")?.words)
        assertEquals("12 January 16:00", find("Jan 12, 4pm works")?.words)
    }

    @Test fun `finds nothing where a day or time is missing or past`() = listOf("See you on Thursday", "At half past six", "Today at 9:00 am", "I have 3 of them", "31 June at 12:00").forEach { assertNull(it, find(it)) }
}
