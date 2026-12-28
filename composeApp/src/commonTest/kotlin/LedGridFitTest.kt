package com.stationly.app.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A board too narrow for its lamps at the phone's text size gets smaller lamps
 * instead of a squeezed destination (owner's Fold at 160%, 2026-12-26).
 */
class LedGridFitTest {

    @Test
    fun `a board wide enough keeps its lamps exactly`() {
        // Fold board at 110%: about 920 px across, 4 px lamps = 230 across.
        assertEquals(4 to 1f, LedGrid.fitted(natural = 4, boardPx = 920, across = 180))
    }

    @Test
    fun `a narrow board at large text gets smaller lamps`() {
        // The same board at 160%: 6 px lamps would leave 153 across.
        val (dot, shrink) = LedGrid.fitted(natural = 6, boardPx = 920, across = 180)
        assertEquals(5, dot)
        assertEquals(5f / 6f, shrink)
    }

    @Test
    fun `never larger, never below two pixels, and no width means no change`() {
        assertEquals(3 to 1f, LedGrid.fitted(natural = 3, boardPx = 5000, across = 180))
        assertEquals(2, LedGrid.fitted(natural = 6, boardPx = 100, across = 180).first)
        assertEquals(6 to 1f, LedGrid.fitted(natural = 6, boardPx = 0, across = 180))
        assertEquals(6 to 1f, LedGrid.fitted(natural = 6, boardPx = 920, across = 0))
    }
}
