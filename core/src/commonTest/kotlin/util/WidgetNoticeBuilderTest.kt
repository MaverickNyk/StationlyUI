package com.stationly.core.util

import com.stationly.core.model.StationNotice
import com.stationly.core.model.UserSelection
import com.stationly.core.model.forBoard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** I12-13: what the iOS widget is told about a station closure. Same rules as Android's widget. */
class WidgetNoticeBuilderTest {

    private val now = 1_764_500_000_000L
    private val hour = 3_600_000L

    private fun board(line: String, direction: String, station: String = "940GZZLUEMB") = UserSelection(
        mode = "tube", line = line, station = station, stationName = "Embankment",
        direction = direction, destinations = emptyList(), destinationIds = emptyList(),
    )

    private fun notice(kind: String, from: Long = now - hour, to: Long = now + 5 * hour, lines: List<String> = emptyList()) = StationNotice(
        id = "n1", kind = kind, title = if (kind == "exit_only") "Exit only" else "Station closed",
        details = listOf("Closed for works", "Use Charing Cross"),
        strip = "Station closed", reason = "Embankment station is closed due to engineering works. Please use Charing Cross.",
        lines = lines, certain = true, from = from, to = to, expiresAt = to + hour, at = now - hour,
    )

    private fun build(boards: List<UserSelection>, n: StationNotice, status: Pair<String, String>? = null) =
        WidgetNoticeBuilder.build(
            boards = boards,
            noticed = boards.mapNotNull { b -> n.forBoard(b, now)?.let { b to it } }.toMap(),
            raw = mapOf(boards.first().station to n),
            openStatus = status,
            nowMs = now,
        )

    @Test
    fun `a closed station hides every board and the message replaces the rows`() {
        val boards = listOf(board("district", "eastbound"), board("circle", "westbound"))
        val w = build(boards, notice("closed"))!!
        assertTrue(w.closed)
        assertEquals("Station closed", w.title)
        assertEquals(listOf("940GZZLUEMB|district|eastbound", "940GZZLUEMB|circle|westbound"), w.hidden)
        assertTrue(w.rowsWide.isNotEmpty() && w.rowsWide.size <= WidgetNoticeBuilder.WIDE_ROWS)
        assertTrue(w.rowsNarrow.isNotEmpty() && w.rowsNarrow.size <= WidgetNoticeBuilder.NARROW_ROWS)
        assertEquals((now + 5 * hour) / 1000, w.validUntil, "valid until the closure ends")
    }

    @Test
    fun `a closure of one line hides that board only, and the strip names the open line's status`() {
        val boards = listOf(board("district", "eastbound"), board("northern", "southbound"))
        val w = build(boards, notice("part_closed", lines = listOf("district")), status = "Northern Minor Delays" to "Signal failure")!!
        assertFalse(w.closed, "the Northern board is still open: its trains show")
        assertEquals(listOf("940GZZLUEMB|district|eastbound"), w.hidden)
        assertTrue(w.rowsWide.isEmpty(), "no message when departures still show")
        assertTrue(w.stripText.contains("Signal failure"), "the open line's status travels with the notice: ${w.stripText}")
    }

    @Test
    fun `exit only hides nothing`() {
        val w = build(listOf(board("district", "eastbound")), notice("exit_only"))!!
        assertFalse(w.closed)
        assertTrue(w.hidden.isEmpty())
        assertEquals("Exit only", w.title)
    }

    @Test
    fun `a closing notice hides nothing yet, and stops being valid when the closure starts`() {
        val starts = now + 2 * hour
        val w = build(listOf(board("district", "eastbound")), notice("closing", from = starts))!!
        assertFalse(w.closed)
        assertTrue(w.hidden.isEmpty())
        assertEquals(starts / 1000, w.validUntil, "the extension drops it at `from`, when the app must decide again")
    }

    @Test
    fun `a hidden feed names its stop, so another stop of the card with the same line stays open`() {
        val a = board("25", "outbound", station = "490000001A")
        val b = board("25", "outbound", station = "490000001B")
        val n = notice("closed")
        val w = WidgetNoticeBuilder.build(
            boards = listOf(a, b),
            noticed = mapOf(a to n.forBoard(a, now)!!),
            raw = mapOf(a.station to n),
            openStatus = null,
            nowMs = now,
        )!!
        assertEquals(listOf("490000001A|25|outbound"), w.hidden)
        assertFalse(w.closed, "stop B is still open")
    }

    @Test
    fun `a station with no notice gets none`() {
        val boards = listOf(board("district", "eastbound"))
        assertNull(WidgetNoticeBuilder.build(boards, emptyMap(), emptyMap(), null, now))
    }

    @Test
    fun `an ended closure says nothing`() {
        val boards = listOf(board("district", "eastbound"))
        val ended = notice("closed", from = now - 5 * hour, to = now - hour)
        assertNull(build(boards, ended))
    }

    @Test
    fun `message lines respect the cell widths`() {
        val w = build(listOf(board("district", "eastbound")), notice("closed"))!!
        assertTrue(w.rowsNarrow.all { it.length <= WidgetNoticeBuilder.NARROW_CHARS } || w.rowsNarrow == listOf("Closed for works", "Use Charing Cross"),
            "TfL's words when they fit, else the short details: ${w.rowsNarrow}")
        assertTrue(w.rowsWide.all { it.length <= WidgetNoticeBuilder.WIDE_CHARS } || w.rowsWide == listOf("Closed for works", "Use Charing Cross"),
            "${w.rowsWide}")
    }
}
