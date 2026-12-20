package app.kaan.domain

import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * ENG-5 of the v0.5.0 review: "yesterday" was said for any gap of 24 to 48 hours without looking at the date. Past the first
 * hour the words now follow the calendar date in the supplied zone, so a check made late on one date and read just after
 * midnight two dates later is "2 days ago", not "yesterday".
 */
class RelativeTimeCalendarDayTest {

    private val kolkata = ZoneId.of("Asia/Kolkata")
    private val utc = ZoneId.of("UTC")

    private fun at(zone: ZoneId, year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun jan(day: Int, hour: Int, minute: Int): Long = at(kolkata, 2027, 1, day, hour, minute)

    private fun label(then: Long, now: Long, lang: Language = Language.EN, zone: ZoneId = kolkata): String =
        Explainer.relativeTime(then, now, lang, zone)

    @Test
    fun aGapJustOver24HoursThatCrossesTwoMidnightsIsTwoDaysAgoNotYesterday() {
        val then = jan(12, 23, 50)
        val now = jan(14, 0, 20)
        assertEquals("2 days ago", label(then, now))
        assertEquals("2 दिन पहले", label(then, now, Language.HI))
    }

    @Test
    fun aGapJustUnder24HoursFromTheDateBeforeIsYesterdayNotHoursAgo() {
        val then = jan(13, 8, 0)
        val now = jan(14, 7, 59)
        assertEquals("yesterday", label(then, now))
        assertEquals("कल", label(then, now, Language.HI))
    }

    @Test
    fun theWholeOfTheDateBeforeIsYesterdayFromItsFirstMinuteToItsLast() {
        assertEquals("yesterday", label(jan(13, 0, 10), jan(14, 23, 50)))
        assertEquals("yesterday", label(jan(13, 23, 50), jan(14, 1, 5)))
    }

    @Test
    fun aCheckEarlierOnTheSameDateIsMinutesOrHoursAgo() {
        assertEquals("25 min ago", label(jan(14, 23, 30), jan(14, 23, 55)))
        assertEquals("1 hour ago", label(jan(14, 12, 25), jan(14, 13, 30)))
        assertEquals("23 hours ago", label(jan(14, 0, 5), jan(14, 23, 55)))
        assertEquals("1 घंटा पहले", label(jan(14, 12, 25), jan(14, 13, 30), Language.HI))
        assertEquals("23 घंटे पहले", label(jan(14, 0, 5), jan(14, 23, 55), Language.HI))
    }

    @Test
    fun aGapUnderAnHourIsNeverYesterdayEvenAcrossMidnight() {
        assertEquals("30 min ago", label(jan(13, 23, 50), jan(14, 0, 20)))
        assertEquals("30 मिनट पहले", label(jan(13, 23, 50), jan(14, 0, 20), Language.HI))
        assertEquals("1 min ago", label(jan(13, 23, 59), jan(14, 0, 0)))
    }

    @Test
    fun theCalendarDateIsTakenInTheSuppliedZone() {
        val then = at(utc, 2027, 1, 15, 20, 0)
        val now = at(utc, 2027, 1, 16, 4, 0)
        // The same eight hours: two dates in UTC, one date in India (01:30 to 09:30 on 16 January).
        assertEquals("yesterday", label(then, now, zone = utc))
        assertEquals("8 hours ago", label(then, now, zone = kolkata))
    }

    @Test
    fun fewerThanSevenDatesBackIsDaysAgoAndSevenOrMoreIsTheDate() {
        val now = jan(14, 0, 20)
        assertEquals("6 days ago", label(jan(8, 23, 50), now))
        assertEquals("6 दिन पहले", label(jan(8, 23, 50), now, Language.HI))
        assertEquals("7 Jan", label(jan(7, 23, 50), now))
        assertEquals("7 जनवरी", label(jan(7, 23, 50), now, Language.HI))
    }

    @Test
    fun theCalendarCountWorksAcrossTheNewYear() {
        val then = at(kolkata, 2026, 12, 30, 12, 0)
        val now = at(kolkata, 2027, 1, 1, 0, 20)
        assertEquals("2 days ago", label(then, now))
        assertEquals("20 Dec 2026", label(at(kolkata, 2026, 12, 20, 10, 0), jan(14, 13, 30)))
        assertEquals("20 दिसंबर 2026", label(at(kolkata, 2026, 12, 20, 10, 0), jan(14, 13, 30), Language.HI))
    }

    @Test
    fun aClockThatRanBackwardsStillSaysJustNow() {
        assertEquals("just now", label(jan(14, 13, 40), jan(14, 13, 30)))
    }
}
