package nl.lrvdlinden.weekdot

import nl.lrvdlinden.weekdot.core.ConferenceDetector
import nl.lrvdlinden.weekdot.core.ConferenceService
import nl.lrvdlinden.weekdot.core.RecurrenceSpec
import nl.lrvdlinden.weekdot.data.IcsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

class CoreTest {
    @Test fun rruleWeekly() {
        val r = RecurrenceSpec(RecurrenceSpec.Frequency.WEEKLY, 2, setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))
        assertEquals("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,FR", r.rrule(LocalDateTime.of(2026, 12, 7, 9, 0), false))
    }

    @Test fun rruleRoundTrip() {
        val r = RecurrenceSpec(RecurrenceSpec.Frequency.MONTHLY, until = LocalDate.of(2027, 3, 1))
        val parsed = RecurrenceSpec.parse(r.rrule(LocalDateTime.of(2026, 12, 7, 9, 0), true))
        assertEquals(RecurrenceSpec.Frequency.MONTHLY, parsed?.frequency)
        assertEquals(LocalDate.of(2027, 3, 1), parsed?.until)
    }

    @Test fun detectsTeams() {
        val c = ConferenceDetector.detect(null, "Join: https://teams.microsoft.com/l/meetup-join/19%3ameeting_abc")
        assertNotNull(c)
        assertEquals(ConferenceService.TEAMS, c!!.service)
    }

    @Test fun parsesIcs() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:1
            DTSTART;VALUE=DATE:20261225
            DTEND;VALUE=DATE:20261226
            SUMMARY:Eerste Kerstdag
            END:VEVENT
            BEGIN:VEVENT
            UID:2
            DTSTART:20261207T090000Z
            DTEND:20261207T100000Z
            SUMMARY:Overleg\, team
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val events = IcsParser.parse(ics)
        assertEquals(2, events.size)
        assertTrue(events.any { it.title == "Overleg, team" })
    }
}
