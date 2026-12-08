import com.stationly.app.ui.dream.designer.Distance
import com.stationly.app.ui.dream.designer.DreamFit
import com.stationly.app.ui.dream.designer.DreamLayouts
import com.stationly.app.ui.dream.designer.DreamMark
import com.stationly.app.ui.dream.designer.SpaceKind
import com.stationly.app.ui.dream.designer.layoutSummary
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Design yours is drawn where the screensaver puts things, and the shape step stays readable (owner, 2026-12-05). */
class DreamLayoutDrawingTest {

    @Test
    fun theDrawingIsTheScreensaversLayout_onScreenAndCentred() {
        val def = DreamLayouts.custom(listOf(2, 2))
        val kinds = List(4) { SpaceKind.BOARD }
        val placed = DreamFit.layoutFor(def, kinds, 412f, 915f, Distance.ARM, 1f)
        assertEquals(4, placed.size)
        placed.forEach { assertTrue(it.x >= 0f && it.y >= 0f && it.x + it.w <= 412f + 0.5f && it.y + it.h <= 915f + 0.5f, "$it") }
        // Boards are as tall as their lines, not the whole screen: the group sits in the middle.
        val top = placed.minOf { it.y }; val bottom = placed.maxOf { it.y + it.h }
        assertTrue(bottom - top < 915f * 0.9f, "group fills the screen: $top..$bottom")
        // Centred in what the layout is given: the screen above the Stationly mark's strip.
        val room = DreamMark.contentHeightDp(412f, 915f)
        assertTrue(abs(top - (room - bottom)) < 2f, "not centred: $top vs ${room - bottom}")
    }

    @Test
    fun sideBySide_twoOnAPhoneThreeUnfolded() {
        assertEquals(2, DreamFit.mostSideBySide(412f, Distance.ARM, 1f))
        assertEquals(3, DreamFit.mostSideBySide(840f, Distance.ARM, 1f))
        // Bigger text, fewer across.
        assertTrue(DreamFit.mostSideBySide(412f, Distance.ARM, 2f) < 2)
        // Never none.
        assertEquals(1, DreamFit.mostSideBySide(200f, Distance.ROOM, 2f))
    }

    @Test
    fun summarySaysWhatTheLayoutHolds_notWhatItStartedWith() {
        val def = DreamLayouts.custom(listOf(3, 2))
        val kinds = listOf(SpaceKind.BOARD, SpaceKind.BOARD, SpaceKind.BOARD, SpaceKind.BOARD, SpaceKind.CLOCK)
        assertEquals("4 stations, clock", layoutSummary(def, kinds, true, emptyMap()))
        assertEquals("1 station", layoutSummary(def, listOf(SpaceKind.BOARD), true, emptyMap()))
    }
}

class DreamCustomTurnTest {
    @Test
    fun clockOverTwoRowsOfTwo_isClockLeftAndASquareRightWhenWide() {
        val def = DreamLayouts.custom(listOf(1, 2, 2))
        val wide = def.formFor(com.stationly.app.ui.dream.designer.ScreenShape.WIDE)
        assertEquals(3, wide.cols)
        // The clock (space 0) is the whole left column, and narrower.
        assertEquals(com.stationly.app.ui.dream.designer.Cell(0, 0, 1, 2), wide.cells[0])
        assertTrue(wide.colWeights[0] < wide.colWeights[1])
        // The four boards make two columns of two, in the same order.
        assertEquals(listOf(1 to 0, 1 to 1, 2 to 0, 2 to 1), wide.cells.drop(1).map { it.col to it.row })
        // Upright, it is still rows.
        val tall = def.formFor(com.stationly.app.ui.dream.designer.ScreenShape.TALL)
        assertEquals(3, tall.rows)
    }

    @Test
    fun aColumnOnAPhoneOnItsSide_holdsThreeAtArmsLength() {
        assertEquals(3, DreamFit.mostStacked(411f, Distance.ARM, 1f))
        assertEquals(3, DreamFit.mostStacked(840f, Distance.ARM, 1f))
        // Big text or across the room: fewer.
        assertTrue(DreamFit.mostStacked(411f, Distance.ROOM, 1.3f) < 3)
    }
}
