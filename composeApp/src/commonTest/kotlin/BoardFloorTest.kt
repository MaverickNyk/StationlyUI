package com.stationly.app.ui.summary

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The home board's floor at the user's font size (2026-12-04): only the text
 * parts grow, the hero counts at its measured height, fixed chrome does not.
 */
class BoardFloorTest {

    @Test
    fun `at the default size the floor is exactly the dp floor`() {
        assertEquals(MIN_BOARD_HEIGHT, minBoardHeight(1f))
        assertEquals(MIN_BOARD_HEIGHT, minBoardHeight(0.85f)) // smaller text never shrinks it
    }

    @Test
    fun `larger text grows only the text parts and the measured hero`() {
        val hero = HERO_DEFAULT_HEIGHT + 12.dp
        assertEquals(
            (MIN_BOARD_HEIGHT + FLOOR_TEXT_PARTS * 0.3f + 12.dp).value,
            minBoardHeight(1.3f, hero).value,
            0.01f,
        )
    }

    @Test
    fun `the floor is the sum of its parts`() {
        // Fixed: card chrome 20, nameplate 44, panel padding 16, hero 96 + 10 spacer.
        assertEquals(20.dp + 44.dp + 16.dp + 106.dp + FLOOR_TEXT_PARTS, MIN_BOARD_HEIGHT)
    }
}
