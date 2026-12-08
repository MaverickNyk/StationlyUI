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

    private fun board(mode: String, resolvedAt: Long, name: String = "") = UserSelection(
        mode = mode, line = "hammersmith-city", station = "940GZZLUKSX",
        stationName = "King's Cross St. Pancras", direction = "outbound",
        destinations = emptyList(), destinationIds = emptyList(),
        routeResolvedAt = resolvedAt, directionName = name,
    )

    private val day = 86_400_000L
    private val maxAge get() = BoardPolicyStore.current.routeTextMaxAgeMs

    @Test
    fun `a board with no words is due whatever its stamp`() {
        val now = cutoff + 30 * day
        // Never asked: due.
        assertTrue(RouteTextBackfill.isDue(board("bus", 0L), now))
        // Restored from the account on a new phone: saved a day ago, no words
        // (the cloud keeps none). Due, or it reads "Bus 498" for 14 days
        // (final PR #111 review, 2026-12-08).
        assertTrue(RouteTextBackfill.isDue(board("bus", now - day), now))
        assertTrue(RouteTextBackfill.isDue(board("tube", now - 60_000L), now))
        // A board WITH words a day old is not due.
        assertFalse(RouteTextBackfill.isDue(board("bus", now - day, "Towards Croydon"), now))
    }

    @Test
    fun `a named board is due when outdated or past the max age, not before`() {
        val now = cutoff + 30 * day
        assertFalse(RouteTextBackfill.isDue(board("tube", now - day, "Westbound"), now))
        assertTrue(RouteTextBackfill.isDue(board("tube", cutoff - 1, "Westbound"), now))
        assertTrue(RouteTextBackfill.isDue(board("tube", now - maxAge - 1, "Westbound"), now))
    }

    @Test
    fun `a cached list is answered from only while young`() {
        val now = cutoff + 30 * day
        assertTrue(RouteTextBackfill.listIsYoung(now - 60_000L, now))
        // Never older than half a board's max age, so a board stamped with the
        // list's time is not due again at once, whatever TTL is served.
        assertFalse(RouteTextBackfill.listIsYoung(now - maxAge / 2, now))
        assertFalse(RouteTextBackfill.listIsYoung(now - BoardPolicyStore.current.dropdownCacheTtlMs, now))
    }

    @Test
    fun `a board stamped from a list cached before a newer cutoff is outdated under it`() {
        // Worded by a list cached at the old cutoff; the served cutoff moved on.
        val listAt = cutoff
        BoardPolicyStore.refresh(mapOf(BoardPolicy.KEY_ROUTE_TEXT_VALID_AFTER to (cutoff + day).toString()))
        assertTrue(RouteTextBackfill.isOutdated(board("tube", listAt, "Westbound")))
        assertFalse(RouteTextBackfill.cacheIsCurrent(listAt, "tube"))
    }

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

    @Test
    fun `a cutoff served far ahead is ignored when stamping`() {
        val now = cutoff - 7 * day
        // The cutoff is a week in the future (a typo, or set ahead).
        assertEquals(now, RouteTextBackfill.stamp(now))
        // A phone a few minutes behind still stamps the cutoff itself.
        assertEquals(cutoff, RouteTextBackfill.stamp(cutoff - 600_000L))
    }

    @Test
    fun `a cutoff served far ahead does not make boards and caches stale forever`() {
        val now = cutoff - 7 * day
        val stamped = RouteTextBackfill.stamp(now)
        // What was resolved now is not outdated, and its list is current.
        assertFalse(RouteTextBackfill.isOutdated(board("tube", stamped), now))
        assertTrue(RouteTextBackfill.cacheIsCurrent(stamped, "tube", now))
        assertFalse(RouteTextBackfill.isDue(board("tube", stamped, "Westbound"), now))
        // Still true later, with the clock moved on (the first fix failed here).
        for (later in listOf(now + 60_000L, now + day, now + 5 * day)) {
            assertFalse(RouteTextBackfill.isOutdated(board("tube", stamped), later))
            assertTrue(RouteTextBackfill.cacheIsCurrent(stamped, "tube", later))
        }
        // Once the clock is within a day, the cutoff applies: renamed once...
        val near = cutoff - 12 * 3_600_000L
        assertTrue(RouteTextBackfill.isOutdated(board("tube", stamped), near))
        // ...and what is resolved then is stamped the cutoff and stays current.
        val restamped = RouteTextBackfill.stamp(near)
        assertEquals(cutoff, restamped)
        assertFalse(RouteTextBackfill.isOutdated(board("tube", restamped), cutoff + 30 * day))
    }
}
