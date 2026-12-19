package app.kaan.domain

import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Owner decision D5: dates are day first with a 24-hour clock. One implementation serves the history list and the
 * shared record, so the two can never show the same moment in two shapes, and Hindi has Hindi month names.
 */
class DateTextTest {

    private val kolkata = ZoneId.of("Asia/Kolkata")

    private fun at(zone: ZoneId, year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun englishIsDayFirstWithA24HourClock() {
        assertEquals("19 Dec 2026, 20:03", Explainer.dateTimeText(at(kolkata, 2026, 12, 19, 20, 3), Language.EN, kolkata))
        assertEquals("5 Jan 2027, 07:09", Explainer.dateTimeText(at(kolkata, 2027, 1, 5, 7, 9), Language.EN, kolkata))
    }

    @Test
    fun hindiHasHindiMonthNamesAndTheSameClock() {
        assertEquals("19 दिसंबर 2026, 20:03", Explainer.dateTimeText(at(kolkata, 2026, 12, 19, 20, 3), Language.HI, kolkata))
    }

    @Test
    fun theTimeZoneIsReadEachTimeNotRememberedFromTheFirstCall() {
        val moment = at(kolkata, 2026, 12, 19, 20, 3)
        val london = ZoneId.of("Europe/London")
        assertNotEquals(Explainer.dateTimeText(moment, Language.EN, kolkata), Explainer.dateTimeText(moment, Language.EN, london))
        assertEquals("19 Dec 2026, 14:33", Explainer.dateTimeText(moment, Language.EN, london))
    }
}
