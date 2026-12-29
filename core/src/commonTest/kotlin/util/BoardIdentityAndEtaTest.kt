package util

import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.UserSelection
import com.stationly.core.util.StationlyFormatters
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Board identity, and the two different questions you can ask about a departure's
 * time. Both are places where a plausible-looking shortcut is wrong.
 */
class BoardIdentityAndEtaTest {

    private fun selection(
        line: String = "circle",
        station: String = "940GZZLUKSX",
        direction: String = "Eastbound",
        parent: String = "",
    ) = UserSelection(
        mode = "tube",
        line = line,
        station = station,
        parentStationId = parent,
        stationName = "King's Cross",
        direction = direction,
        destinations = emptyList(),
        destinationIds = emptyList(),
    )

    // ── Identity ──

    @Test
    fun `board key separates two lines at one station`() {
        // Keyed on station alone, the second board written would silently erase
        // the first's departures — correct only while the product was one line.
        val circle = selection(line = "circle")
        val district = selection(line = "district")
        assertTrue(circle.boardKey != district.boardKey)
    }

    @Test
    fun `board key separates two directions on one line`() {
        assertTrue(selection(direction = "Eastbound").boardKey != selection(direction = "Westbound").boardKey)
    }

    @Test
    fun `grouping id is the hub — so several bus poles render as one card`() {
        // Every bus pole has its own naptan; the hub is what the user picked.
        val inbound = selection(line = "39", station = "490008805N", parent = "HUBSMT")
        val outbound = selection(line = "39", station = "490012211N", parent = "HUBSMT")
        assertEquals(inbound.groupingId, outbound.groupingId, "one stop is one card")
        assertTrue(inbound.boardKey != outbound.boardKey, "but two poles are two boards")
    }

    @Test
    fun `grouping id falls back to the station when there is no hub`() {
        assertEquals("940GZZLUKSX", selection().groupingId)
    }

    // ── The two time questions ──

    private fun pred(eta: String, isDue: Boolean = false, target: Long? = null) =
        PredictionDisplay(
            destination = "Morden", platform = "Platform 1",
            eta = eta, isDue = isDue, targetEpochMs = target,
        )

    @Test
    fun `sort key uses the absolute time — never the rounded label`() {
        // The label is rounded AND deliberately bumped so two same-platform
        // trains never read the same, so it does not round-trip to a number.
        val bumped = pred(eta = "3 min", target = 90_000L)
        assertEquals(90_000L, StationlyFormatters.arrivalSortKey(bumped))
    }

    @Test
    fun `sort key falls back to the label only when there is no timestamp`() {
        assertEquals(0L, StationlyFormatters.arrivalSortKey(pred("Due", isDue = true)))
        assertEquals(5 * 60_000L, StationlyFormatters.arrivalSortKey(pred("5 min")))
    }

    @Test
    fun `an unparseable eta sorts to the end — not the front`() {
        val key = StationlyFormatters.arrivalSortKey(pred("¯\\_(ツ)_/¯"))
        assertTrue(key >= 999 * 60_000L, "junk must not masquerade as the next train")
    }

    @Test
    fun `displayed minutes reads the label — so the hero cannot contradict the row`() {
        // The opposite of arrivalSortKey, on purpose: recomputing from the
        // timestamp here would undo the per-platform bump that the row below is
        // already showing.
        val bumped = pred(eta = "3 min", target = 90_000L)
        assertEquals(3, StationlyFormatters.displayedMinutes(bumped))
    }

    @Test
    fun `displayed minutes treats Due as zero however it is flagged`() {
        assertEquals(0, StationlyFormatters.displayedMinutes(pred("Due", isDue = true)))
        assertEquals(0, StationlyFormatters.displayedMinutes(pred("Due")))
        assertEquals(0, StationlyFormatters.displayedMinutes(pred("due")))
    }

    @Test
    fun `sorting orders by real arrival even when labels disagree`() {
        val sorted = StationlyFormatters.sortPredictions(listOf(
            pred(eta = "3 min", target = 180_000L),
            pred(eta = "3 min", target = 90_000L),
        ))
        assertEquals(90_000L, sorted.first().targetEpochMs)
    }

    // ── A long wait in hours (owner, 2026-12-18: "160 min", "120 min") ──────

    @Test
    fun `a wait of an hour or more is said in hours`() {
        assertEquals(listOf("1 min", "59 min", "1h", "1h 1m", "2h", "2h 40m"), listOf(1, 59, 60, 61, 120, 160).map(StationlyFormatters::formatMinutes))
        val now = 1_000_000_000_000L
        assertEquals("2h 40m", StationlyFormatters.formatMinutesRemaining(now + 160 * 60_000L + 30_000L, now, ""))
        assertEquals("59 min", StationlyFormatters.formatMinutesRemaining(now + 59 * 60_000L + 59_000L, now, ""))
    }

    @Test
    fun `every label reads back as the minutes it says`() {
        listOf(0, 1, 59, 60, 61, 120, 160, 600).forEach { m ->
            val label = if (m == 0) "Due" else StationlyFormatters.formatMinutes(m)
            assertEquals(m, StationlyFormatters.parseMinutes(label), label)
        }
        assertEquals(5, StationlyFormatters.parseMinutes(" 5 MIN "))
        assertEquals(5, StationlyFormatters.parseMinutes("5"))
        assertEquals(null, StationlyFormatters.parseMinutes("soon"))
        assertEquals(null, StationlyFormatters.parseMinutes(""))
        // PR #126 review: hours past what fits in minutes are nothing, never a throw.
        assertEquals(null, StationlyFormatters.parseMinutes("99999999999h"))
        assertEquals(null, StationlyFormatters.parseMinutes("40000000h 5m"))
    }

    @Test
    fun `the hero puts the hours above the minutes`() {
        assertEquals("12" to "min", StationlyFormatters.heroCountdown(12))
        assertEquals("2h" to "40m", StationlyFormatters.heroCountdown(160))
        assertEquals("2h" to null, StationlyFormatters.heroCountdown(120))
        assertEquals("9" to "mins", StationlyFormatters.heroCountdown(9, "mins"))
    }

    @Test
    fun `a board's age reads in hours once it is hours old`() {
        assertEquals("0:15 ago", StationlyFormatters.formatAgo(15_000))
        assertEquals("59:59 ago", StationlyFormatters.formatAgo(3_599_000))
        assertEquals("1h ago", StationlyFormatters.formatAgo(3_600_000))
        assertEquals("23h 2m ago", StationlyFormatters.formatAgo((1382 * 60 + 14) * 1000L))
        assertEquals("0:00 ago", StationlyFormatters.formatAgo(-5_000))
    }
}
