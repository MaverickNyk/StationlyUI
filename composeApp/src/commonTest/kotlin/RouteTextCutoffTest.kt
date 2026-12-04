package com.stationly.app.ui.station

import com.stationly.core.config.BoardPolicy
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.model.UserSelection
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The rename cutoff (`station.route_text.valid_after_ms`, 2026-12-04): which
 * boards and cached lists count as worded before the backend renamed a
 * direction, and what a fresh answer is stamped with.
 */
class RouteTextCutoffTest {

    private val cutoff = 1_764_000_000_000L

    @BeforeTest fun setUp() = BoardPolicyStore.refresh(
        mapOf(BoardPolicy.KEY_ROUTE_TEXT_VALID_AFTER to cutoff.toString()),
    )
    @AfterTest fun tearDown() = BoardPolicyStore.resetForTest()

    private fun board(mode: String, resolvedAt: Long) = UserSelection(
        mode = mode, line = "hammersmith-city", station = "940GZZLUKSX",
        stationName = "King's Cross St. Pancras", direction = "outbound",
        destinations = emptyList(), destinationIds = emptyList(),
        routeResolvedAt = resolvedAt,
    )

    @Test
    fun `a tube board resolved before the cutoff is outdated, after it is not`() {
        assertTrue(RouteTextBackfill.isOutdated(board("tube", cutoff - 1)))
        assertFalse(RouteTextBackfill.isOutdated(board("tube", cutoff)))
    }

    @Test
    fun `a bus board is never outdated by the cutoff`() {
        // Bus directions are named from the route, not platform signs: a sign
        // change must not re-ask for every bus board.
        assertFalse(RouteTextBackfill.isOutdated(board("bus", 0L)))
    }

    @Test
    fun `nothing is outdated while no cutoff is served`() {
        BoardPolicyStore.resetForTest()
        assertFalse(RouteTextBackfill.isOutdated(board("tube", 0L)))
    }

    @Test
    fun `a phone clock behind the server still stamps at least the cutoff`() {
        // Slow clock: stamped with the cutoff, so the board is not outdated and
        // the list it came from is trusted.
        val slow = cutoff - 600_000L
        assertEquals(cutoff, RouteTextBackfill.stamp(slow))
        assertFalse(RouteTextBackfill.isOutdated(board("tube", RouteTextBackfill.stamp(slow))))
        assertTrue(RouteTextBackfill.cacheIsCurrent(RouteTextBackfill.stamp(slow), "tube"))
        // A correct clock keeps its own time.
        assertEquals(cutoff + 5, RouteTextBackfill.stamp(cutoff + 5))
    }

    @Test
    fun `only non-bus direction caches saved before the cutoff are stale`() {
        assertFalse(RouteTextBackfill.cacheIsCurrent(cutoff - 1, "tube"))
        assertTrue(RouteTextBackfill.cacheIsCurrent(cutoff - 1, "bus"))
        assertTrue(RouteTextBackfill.cacheIsCurrent(cutoff, "dlr"))
    }
}
