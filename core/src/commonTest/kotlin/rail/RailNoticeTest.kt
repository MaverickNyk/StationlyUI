package rail

import com.stationly.core.util.RailNotice
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Which notice an empty National Rail board may say under its title (UX review
 * rounds 2 and 3, 2026-12-25): not about the building first, saying trains are
 * not running, and about today.
 */
class RailNoticeTest {
    private val christmas = LocalDate(2026, 12, 25) // a Friday
    private val saturday = LocalDate(2026, 12, 26)

    private val noService = "There is no service across the National Rail network today, Friday 25 December. " +
        "For more information about when services resume please check before you travel."
    private val lifts = "Lifts are out of order at this station. Customers needing step-free access may experience delays."
    private val sundayWorks = "Engineering works will close the line between Oxford and Banbury. This takes place on Sunday 3 January."
    private val heathrow = "Trains to Heathrow may be delayed. Check before you travel."

    @Test
    fun aLiftNoticeIsAboutTheBuildingThoughItSaysDelays() {
        assertFalse(RailNotice.isService(lifts))
        assertTrue(RailNotice.isService(heathrow))
        assertTrue(RailNotice.isService(noService))
    }

    @Test
    fun aNoticeAboutAnotherDayIsNotTodaysReason() {
        assertTrue(RailNotice.isToday(noService, christmas))
        assertFalse(RailNotice.isToday(noService, saturday), "the 25th's notice read on the 26th")
        assertFalse(RailNotice.isToday(sundayWorks, christmas))
        assertTrue(RailNotice.isToday(heathrow, christmas), "a notice naming no day is today's")
        assertFalse(RailNotice.isToday("No trains will run tomorrow because of strike action.", christmas))
        assertFalse(RailNotice.isToday("Buses replace trains this weekend.", christmas))
        assertTrue(RailNotice.isToday("Buses replace trains this weekend.", saturday))
        assertFalse(RailNotice.isToday("Strike action on January 4th means no trains.", christmas))
        assertTrue(RailNotice.isToday("Strikes on 25th December mean no trains.", christmas))
        // "may" is a verb here, not the month.
        assertTrue(RailNotice.isToday("Customers may experience delays of 10 minutes.", christmas))
    }

    @Test
    fun theFirstNoticeThatCanStandUnderTheTitleIsChosen() {
        assertEquals(noService, RailNotice.service(listOf(lifts, noService), christmas))
        val suspended = "Services are suspended between Reading and Didcot."
        assertEquals(suspended, RailNotice.service(listOf(lifts, sundayWorks, heathrow, suspended), christmas))
        assertNull(RailNotice.service(listOf(lifts, sundayWorks), christmas))
        // Without a date the day is not checked (callers that have none).
        assertEquals(sundayWorks, RailNotice.service(listOf(lifts, sundayWorks)))
    }

    @Test
    fun theSentenceSaidIsTheOneAboutTheTrains() {
        assertEquals("There is no service across the National Rail network today, Friday 25 December", RailNotice.news(noService))
        assertEquals(
            "There is no service between Oxford and Banbury",
            RailNotice.news("Please allow extra time. There is no service between Oxford and Banbury."),
        )
        assertEquals("Please allow extra time", RailNotice.news("Please allow extra time."))
    }

    @Test
    fun onlyANoticeSayingTrainsAreNotRunningStandsUnderTheTitle() {
        // "may be delayed" hints a train is still coming (UX review round 3).
        assertNull(RailNotice.service(listOf(heathrow), christmas))
        assertNull(RailNotice.service(listOf("Trains may be cancelled at short notice."), christmas))
        assertNull(RailNotice.service(listOf("Short notice cancellations are possible."), christmas))
        val notRunning = "Trains are not running between Oxford and Banbury."
        assertEquals(notRunning, RailNotice.service(listOf(heathrow, notRunning), christmas))
        assertEquals("Trains are not running between Oxford and Banbury", RailNotice.news(notRunning))
        // "3 May" is a date, not a maybe.
        val may3 = LocalDate(2027, 5, 3) // a Monday
        val strike = "No trains will run on Monday 3 May because of strike action."
        assertEquals(strike, RailNotice.service(listOf(strike), may3))
        // Delays still order the strip.
        assertTrue(RailNotice.isService(heathrow))
    }

    @Test
    fun theDayIsJudgedByTheSentenceSaid() {
        val resume = "There is no service across the National Rail network today, Friday 25 December. " +
            "Services resume on Saturday 26 December."
        assertEquals(resume, RailNotice.service(listOf(resume), christmas))
        assertNull(RailNotice.service(listOf(resume), saturday), "the 25th's notice read on the 26th")
        // The day trains come back is not another day, until it has passed.
        val oneSentence = "There is no service today; services resume on Saturday 26 December."
        assertEquals(oneSentence, RailNotice.service(listOf(oneSentence), christmas))
        assertNull(RailNotice.service(listOf(oneSentence), LocalDate(2026, 12, 27)))
        val untilThen = "There is no service between Oxford and Banbury. Services resume on Saturday 26 December."
        assertEquals(untilThen, RailNotice.service(listOf(untilThen), christmas))
        assertNull(RailNotice.service(listOf(untilThen), LocalDate(2026, 12, 27)))
        val untilMonday = "No trains between Oxford and Banbury until Monday."
        assertEquals(untilMonday, RailNotice.service(listOf(untilMonday), christmas))
    }

    @Test
    fun aSpanThatHoldsTodayIsToday() {
        val works = "Buses replace trains between Oxford and Banbury from Saturday 26 December until Monday 28 December."
        for (d in 26..28) assertEquals(works, RailNotice.service(listOf(works), LocalDate(2026, 12, d)), "on the ${d}th")
        assertNull(RailNotice.service(listOf(works), christmas))
        assertNull(RailNotice.service(listOf(works), LocalDate(2026, 12, 29)))
        assertNull(RailNotice.service(listOf(works), LocalDate(2027, 1, 3)), "a Sunday a week later")
        val weekdays = "No trains between Oxford and Banbury from Saturday until Monday."
        assertEquals(weekdays, RailNotice.service(listOf(weekdays), LocalDate(2026, 12, 27))) // a Sunday
        assertNull(RailNotice.service(listOf(weekdays), LocalDate(2026, 12, 30))) // a Wednesday
        val newYear = "Engineering works close the line from 20 December until 4 January."
        assertEquals(newYear, RailNotice.service(listOf(newYear), christmas))
        assertNull(RailNotice.service(listOf(newYear), LocalDate(2027, 1, 5)))
        val between = "No trains between Saturday 26 December and Monday 28 December."
        assertEquals(between, RailNotice.service(listOf(between), LocalDate(2026, 12, 27)))
    }

    @Test
    fun twoDaysNamedAreNotTheDaysBetweenThem() {
        // PR #126 review: any two dates read as a span that held today.
        val sunday = LocalDate(2026, 12, 27)
        val gap = "No trains on Saturday 26 December and Monday 28 December."
        assertNull(RailNotice.service(listOf(gap), sunday))
        assertEquals(gap, RailNotice.service(listOf(gap), LocalDate(2026, 12, 26)))
        val resume = "No service on Friday 25 December; services resume on Sunday 27 December."
        assertNull(RailNotice.service(listOf(resume), sunday))
    }

    @Test
    fun aSpanIsFoundAmongOtherDates() {
        // PR #126 re-review: only the first and last dates were read, so a third
        // date hid a real span, and a span with a later date ran on to that date.
        val works = "No trains from 26 December until 28 December (next closure 4 January)."
        assertEquals(works, RailNotice.service(listOf(works), LocalDate(2026, 12, 27)))
        assertNull(RailNotice.service(listOf(works), LocalDate(2026, 12, 30)), "not the days up to the next closure")
        val listed = "No trains on 24 December, or from 26 December until 28 December."
        assertEquals(listed, RailNotice.service(listOf(listed), LocalDate(2026, 12, 27)))
        assertNull(RailNotice.service(listOf(listed), christmas), "the day between the closures runs")
    }

    @Test
    fun aNumberAfterADateIsNotASecondDate() {
        // PR #126 re-review: "28 December 2 …" also read as "December 2", and the
        // two overlapping dates made the span check cut backwards and crash.
        val buses = "No trains until 28 December 2 replacement buses run."
        val cancelled = "On 26 December 15 trains are cancelled."
        for (d in listOf(christmas, saturday, LocalDate(2026, 12, 27), LocalDate(2026, 12, 2))) {
            RailNotice.service(listOf(buses, cancelled), d) // must not throw
        }
        assertEquals(cancelled, RailNotice.service(listOf(cancelled), saturday))
        assertNull(RailNotice.service(listOf(cancelled), LocalDate(2026, 12, 15)), "not 15 December")
        val spanThenNumber = "No trains from 26 December until 28 December 2 buses an hour run instead."
        assertEquals(spanThenNumber, RailNotice.service(listOf(spanThenNumber), LocalDate(2026, 12, 27)))
    }
}
