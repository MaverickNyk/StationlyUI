package com.stationly.mobile.widget

import com.stationly.core.util.PlatformPages
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which platform a stepping widget is currently showing.
 *
 * The store itself is a `SharedPreferences` int keyed by `appWidgetId`, which
 * needs no test. What needs one is the arithmetic around it, because every
 * interesting case is a stored index meeting a board that has changed shape
 * since it was written — and a widget is redrawn from broadcasts that arrive
 * long after anybody looked at it.
 */
class WidgetPageStoreTest {

    private fun header(t: String) = com.stationly.core.util.MultiLineBoardProcessor.Row.PlatformHeader(t)
    private fun dep(d: String) = com.stationly.core.util.MultiLineBoardProcessor.Row.Departure("", d, "2 min")

    private val threePlatforms = listOf(
        header("Platform 1"), dep("A"),
        header("Platform 2"), dep("B"),
        header("Platform 3"), dep("C"),
    )

    /** The key is per WIDGET, not per station: two widgets on one station step independently. */
    @Test
    fun `each widget has its own page key`() {
        assertEquals("page_6", WidgetPageStore.keyFor(6))
        assertEquals("page_11", WidgetPageStore.keyFor(11))
    }

    /**
     * **The nightly one.** A widget parked on the third platform is redrawn
     * against a board that now has two, because TfL stopped serving one. It
     * must land on a real platform rather than draw nothing.
     */
    @Test
    fun `a page index outliving its board lands on the last real platform`() {
        val twoPlatforms = threePlatforms.dropLast(2)
        assertEquals(1, PlatformPages.clamp(2, PlatformPages.count(twoPlatforms)))
    }

    @Test
    fun `stepping forward through three platforms comes back round`() {
        val n = PlatformPages.count(threePlatforms)
        assertEquals(3, n)
        var page = 0
        page = PlatformPages.step(page, 1, n); assertEquals(1, page)
        page = PlatformPages.step(page, 1, n); assertEquals(2, page)
        page = PlatformPages.step(page, 1, n); assertEquals(0, page)
    }

    @Test
    fun `stepping back from the first goes to the last`() {
        assertEquals(2, PlatformPages.step(0, -1, PlatformPages.count(threePlatforms)))
    }

    /**
     * A widget rebound to another station starts at that station's first
     * platform. Keeping the old index would open a Bank widget on "the third
     * one", which means nothing about Bank.
     */
    @Test
    fun `rebinding resets to the first platform`() {
        assertEquals(0, WidgetPageStore.PAGE_ON_REBIND)
    }

    @Test
    fun `an arrow tap holds the turning page on older Android, then turns on from it`() {
        // PR #126 review: Android 8 to 11 rebuilt the pages from the clock and
        // snapped back 0.9 s after the tap.
        val tap = 1_000_000L
        val turn = 8_000L
        assertEquals(2, DepartureWidgetProvider.turnFrom(tap + 900, turn, 4, anchorPage = 2, anchorMs = tap))
        assertEquals(3, DepartureWidgetProvider.turnFrom(tap + 8_000, turn, 4, anchorPage = 2, anchorMs = tap))
        assertEquals(0, DepartureWidgetProvider.turnFrom(tap + 16_000, turn, 4, anchorPage = 2, anchorMs = tap))
        // Never tapped: the clock, as before.
        assertEquals(DepartureWidgetProvider.turnAt(tap, turn, 4), DepartureWidgetProvider.turnFrom(tap, turn, 4, anchorPage = 2, anchorMs = null))
        // A page past a board that shrank, and a clock set back, stay in range.
        assertEquals(1, DepartureWidgetProvider.turnFrom(tap - 5_000, turn, 2, anchorPage = 7, anchorMs = tap))
    }

    @Test
    fun `turning pages stay inside Android's one parcel`() {
        // PR #126 review: every page and every company mark cross to the
        // launcher at once, and over 1 MB the widget update fails.
        val mark = 110 * 4 * 16 * 4 * 4 // a 110 dp mark at 4x density, ARGB
        var used = 0
        var fitted = 0
        repeat(20) { if (DepartureWidgetProvider.markFits(used, mark)) { used += mark; fitted++ } }
        assert(used <= DepartureWidgetProvider.MARK_BUDGET_BYTES)
        assert(fitted in 1 until 20) { "some marks fit, the rest spell the name: $fitted" }
        assert(DepartureWidgetProvider.MARK_BUDGET_BYTES < 1024 * 1024 / 2)
        assert(DepartureWidgetProvider.MAX_TURNING_PAGES in 2..12)
    }
}
