package com.stationly.mobile.widget

import com.stationly.app.ui.util.RailCopy
import com.stationly.core.model.RailStatus
import com.stationly.core.model.RailStop
import com.stationly.core.model.user.PlatformNav
import com.stationly.core.util.MultiLineBoardProcessor.Row
import com.stationly.core.util.PlatformPages
import com.stationly.core.util.RailColumns
import com.stationly.core.util.RailQuiet
import com.stationly.core.util.RailRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The widget's National Rail board: what it shows and where, without drawing it. */
class WidgetRailTest {
    private var n = 0
    private fun train(dest: String, op: String, status: RailStatus = RailStatus.ON_TIME, stops: List<String> = listOf(dest)) = RailRow(
        key = "k${++n}", scheduledMs = n * 60_000L, scheduled = "18:${n.toString().padStart(2, '0')}", destination = dest,
        platform = "1", status = status, statusLabel = if (status == RailStatus.CANCELLED) "Cancelled" else "On time",
        statusStale = false, expected = null, uncertain = false, reason = null, operator = null, operatorCode = op,
        coaches = null, isBus = false, isFerry = false, lineHint = null, circular = false, departsInMin = 5,
        callsAt = listOf(dest), matchesFilter = true, stops = stops.map { RailStop(name = it, st = "18:30") },
    )

    private val farringdon = listOf(
        train("Brighton", "TL"), train("Abbey Wood", "XR"), train("Bedford", "TL"), train("Heathrow Terminal 4", "XR"), train("Rainham", "TL"),
    )

    private fun page(rail: WidgetRail, i: Int) = PlatformPages.page(rail.boardRows, i)
    private fun trains(rows: List<Row>) = rows.filterIsInstance<Row.Departure>().map { it.destination }

    @Test
    fun `pages name the company and a list shows every train once`() {
        val pages = WidgetRail.of(farringdon, emptyList(), PlatformNav.STEP)
        // Three trains to two is as busy as each other (RailOperators.companies): by name, so they never swap.
        // No "All trains" page: the companies' pages are every train (owner, 2026-12-18).
        assertEquals(listOf("Elizabeth line", "Thameslink"), PlatformPages.split(pages.boardRows).map { PlatformPages.title(it) })
        assertEquals(farringdon.map { it.destination }, trains(WidgetRail.of(farringdon, emptyList(), PlatformNav.SCROLL).boardRows))
    }

    @Test
    fun `trains to show narrows the widget too`() {
        val only = WidgetRail.of(farringdon, listOf("XR"), PlatformNav.STEP)
        assertEquals(listOf("Elizabeth line"), PlatformPages.split(only.boardRows).map { PlatformPages.title(it) })
        assertTrue(WidgetRail.of(farringdon, listOf("SE"), PlatformNav.STEP).boardRows.isEmpty())
        listOf(RailCopy.noPickedTitle(listOf("SE")), RailCopy.NO_PICKED_DETAIL).forEach { assertTrue(it, it.length <= 30) }
    }

    @Test
    fun `a quiet widget says when its next train is and when the last has gone`() {
        // Five trains within the same five minutes just after midnight, read an hour and a half before; known for hours after.
        val night = RailQuiet(nowMs = -90 * 60_000L, coversUntilMs = 210 * 60_000L)
        fun lines(nav: PlatformNav) = trains(WidgetRail.of(farringdon, emptyList(), nav, quiet = night).boardRows)
        assertEquals(listOf("No trains until 18:01") + farringdon.map { it.destination } + "No more trains tonight", lines(PlatformNav.SCROLL))
        // The first page is the Elizabeth line's, whose first train is the 18:02.
        assertEquals("No trains until 18:02", lines(PlatformNav.STEP).first())
        val words = listOf(RailQuiet.WAIT.replace("{time}", "00:00"), RailQuiet.NIGHT, RailQuiet.NONE.replace("{hours}", "4"), RailQuiet.NONE_HOUR, RailQuiet.NEXT)
        words.forEach { assertTrue(it, it.length <= 30) }
    }

    @Test
    fun `the strip says what matters most and never claims a good service`() {
        // Each ends with the NRE credit: their data is on the board (6.5).
        val credit = "  ·  ${RailCopy.CREDIT}"
        val fresh = WidgetRail.of(farringdon, emptyList(), PlatformNav.STEP, syncedAtMs = 1L)
        assertEquals("The 18:02 calls at Abbey Wood 18:30 only.$credit", fresh.strip(page(fresh, 0)).text)
        assertFalse(fresh.strip(page(fresh, 0)).warns)
        // Shared by pages that turn by themselves (the first page's next
        // train), the line is under the Thameslink page as well, so it says
        // where its train goes.
        assertEquals("The 18:02 to Abbey Wood calls at Abbey Wood 18:30 only.$credit", fresh.strip(fresh.boardRows, shared = true).text)

        val told = WidgetRail.of(farringdon, emptyList(), PlatformNav.STEP, messages = listOf("Lifts are out of order.", "Buy before you board."), syncedAtMs = 1L)
        assertEquals(RailCopy.Strip("Lifts are out of order.  ·  Buy before you board.$credit", warns = true), told.strip(page(told, 0)))

        val old = WidgetRail.of(farringdon, emptyList(), PlatformNav.STEP, messages = listOf("Lifts are out of order."), stale = true, syncedAtMs = 1L)
        assertEquals("Live times paused. Showing the timetable.$credit", old.strip(page(old, 0)).text)

        // Never heard from: no data of theirs, so no credit.
        val empty = WidgetRail.of(emptyList(), emptyList(), PlatformNav.STEP, stale = true)
        assertEquals("", empty.strip(emptyList()).text)

        // National Rail switched off: nothing scrolls, the board's message says it.
        val paused = WidgetRail.of(emptyList(), emptyList(), PlatformNav.STEP, messages = listOf("Lifts are out of order."), syncedAtMs = 1L, paused = true)
        assertEquals(RailCopy.Strip("", warns = false), paused.strip(emptyList()))
    }

    @Test
    fun `an ordinary widget shows three trains and a taller one more`() {
        assertEquals(3, WidgetRail.trainsPerPage(214, WidgetSize.MEDIUM, 1f, pager = true))
        assertEquals(3, WidgetRail.trainsPerPage(0, WidgetSize.MEDIUM, 1f, pager = true))
        assertEquals(6, WidgetRail.trainsPerPage(300, WidgetSize.MEDIUM, 1f, pager = true))
        assertTrue(WidgetRail.trainsPerPage(480, WidgetSize.LARGE, 1f, pager = true) >= 10)
    }

    /** Every size, text size and Android version: no row under its own text, and a single page never scrolls. */
    @Test
    fun `more trains are shown only where they all fit`() {
        for (sdk in listOf(29, 31)) for (height in 158..700 step 3) for (width in listOf(170, 250, 329, 394))
            for (scale in listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f)) for (pager in listOf(true, false)) {
                val size = WidgetSize.of(width, height, scale, pager, sdk = sdk)
                val rows = WidgetRail.trainsPerPage(height, size, scale, pager)
                if (rows == DepartureWidgetProvider.ROWS_PER_PLATFORM) continue
                val at = "$width x $height at $scale pager=$pager sdk=$sdk $size: $rows"
                val needed = size.fixedDp(scale, pager, status = true, sdk = sdk) + rows * (2f + size.row * scale * WidgetSize.TEXT_LINE)
                if (pager) {
                    assertTrue("$at needs $needed", needed <= height)
                    assertEquals(at, size.row, size.fixedRowSp(height, scale, rows, pager = true, status = true, sdk = sdk), 0.001f)
                } else {
                    assertTrue(at, ScrollFit.allRowsFit(rows + 1, height, scale, size.rowScale, headerCount = 1, size = size, sdk = sdk))
                }
            }
    }

    @Test
    fun `a taller widget never shows fewer trains`() {
        for (width in listOf(170, 394)) for (scale in listOf(1f, 1.3f)) {
            var before = 0
            for (height in 158..700) {
                val size = WidgetSize.of(width, height, scale, pager = true)
                // The larger type starts here, so fewer fit once, by at most one or two.
                val rows = WidgetRail.trainsPerPage(height, size, scale, pager = true)
                if (height != WidgetSize.LARGE_FROM_HEIGHT_DP) assertTrue("$width x $height at $scale: $before to $rows", rows >= before - 2)
                before = rows
            }
        }
    }

    /** Average character widths of the phone's font: 0.55 of the size, bold a little more. */
    private val measure = { text: String, sp: Float, bold: Boolean -> text.length * sp * if (bold) 0.58f else 0.54f }

    @Test
    fun `a wide widget has a column each and a narrow one shares`() {
        val wide = RailColumns.of(358f, 15f, emptyList(), measure)
        assertTrue(wide.split && wide.statusDp > 0f && !wide.short)
        val narrow = RailColumns.of(224f, 15f, emptyList(), measure)
        assertFalse(narrow.split)
        assertFalse(narrow.short)
        val smallest = RailColumns.of(134f, 13f, emptyList(), measure)
        assertTrue(!smallest.split && smallest.short)
    }

    @Test
    fun `the destination always keeps some room`() {
        for (width in 170..600 step 5) for (height in listOf(158, 214, 400)) {
            val sp = WidgetSize.of(width, height, pager = true).row
            val c = RailColumns.of(width - 36f, sp, emptyList(), measure)
            val taken = if (c.split) c.platformDp + c.statusDp else measure(if (c.short) "Delayed" else "Cancelled", sp * RailColumns.STATUS_SCALE, true) + RailColumns.GAP_DP
            assertTrue("$width at $sp: ${c.roomDp - taken}", c.roomDp - taken > 25f)
        }
    }
}
