import com.stationly.app.ui.summary.components.RailFareKind
import com.stationly.app.ui.summary.components.railFareCardSubtitle
import com.stationly.app.ui.summary.components.railFareCardTitle
import com.stationly.app.ui.summary.components.railFareState
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

/** National Rail's peak, as the card says it (RailFares.kt). */
class RailFaresTest {
    private val holidays = setOf(LocalDate.parse("2026-12-25"), LocalDate.parse("2026-12-28"))
    private fun at(s: String) = railFareState(LocalDateTime.parse(s), holidays)

    @Test fun `weekday mornings are peak until 09-30`() {
        val s = at("2026-12-22T08:10")
        assertEquals(RailFareKind.PEAK, s.kind)
        assertEquals("09:30", s.untilLabel)
        assertTrue(s.isPeak)
        assertEquals(RailFareKind.OFF_PEAK, at("2026-12-22T09:30").kind)
        assertEquals(RailFareKind.PEAK, at("2026-12-22T04:30").kind)
        assertEquals(RailFareKind.OFF_PEAK, at("2026-12-22T04:29").kind)
    }

    @Test fun `the evening peak is named for London, 16-00 to 19-00`() {
        val s = at("2026-12-22T17:40")
        assertEquals(RailFareKind.LONDON_EVENING_PEAK, s.kind)
        assertEquals("19:00", s.untilLabel)
        assertEquals("Evening Peak", railFareCardTitle(s, emptyMap()))
        assertEquals("Leaving London", railFareCardSubtitle(s, emptyMap()))
        assertEquals(RailFareKind.OFF_PEAK, at("2026-12-22T19:00").kind)
        assertEquals("16:00", at("2026-12-22T12:00").untilLabel)
    }

    @Test fun `after the evening it is off-peak until the next weekday morning, past weekends and holidays`() {
        assertEquals("tomorrow 04:30", at("2026-12-22T21:00").untilLabel)
        // Thursday 24th: Friday 25th and Monday 28th are holidays, so Tuesday.
        assertEquals("Tue 04:30", at("2026-12-24T20:00").untilLabel)
    }

    @Test fun `weekends and bank holidays are off-peak all day, until the next weekday morning`() {
        for (s in listOf(at("2026-12-26T08:00"), at("2026-12-25T17:30"), at("2026-12-28T08:00"))) {
            assertEquals(RailFareKind.OFF_PEAK_ALL_DAY, s.kind)
            assertFalse(s.isPeak)
        }
        assertEquals("Tue 04:30", at("2026-12-26T08:00").untilLabel)
        assertEquals("tomorrow 04:30", at("2026-12-28T08:00").untilLabel)
        assertEquals("Until Tue 04:30", railFareCardSubtitle(at("2026-12-25T17:30"), emptyMap()))
    }

    @Test fun `every word can be served`() {
        val s = at("2026-12-22T08:10")
        assertEquals("Busy", railFareCardTitle(s, mapOf("explore.fares.rail.peak.title" to "Busy")))
        assertEquals("To 09:30", railFareCardSubtitle(s, mapOf("explore.fares.sheet.until" to "To {t}")))
    }
}
