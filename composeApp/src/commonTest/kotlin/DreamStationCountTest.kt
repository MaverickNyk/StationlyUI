import com.stationly.app.ui.dream.designer.DreamLayouts
import com.stationly.app.ui.dream.designer.DreamMark
import com.stationly.app.ui.dream.designer.DreamSetup
import com.stationly.app.ui.dream.designer.DreamSetupEdits
import com.stationly.app.ui.dream.designer.DreamSpace
import com.stationly.app.ui.dream.designer.SpaceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * What a user with 0 to 4 stations sees: never a board space filled with a
 * spare clock, the layout steps down to one with as many boards as they have
 * (owner, 2026-12-05).
 */
class DreamStationCountTest {

    private fun setup(id: String): DreamSetup {
        val def = DreamLayouts.byId(id)
        return DreamSetup(layoutId = id, spaces = def.defaults.mapIndexed { i, k ->
            DreamSpace(k.storedAs, if (k == SpaceKind.BOARD) "S$i" else null)
        })
    }

    private fun DreamSetup.boards() = spaces.count { it.spaceKind == SpaceKind.BOARD }
    private fun DreamSetup.clocks() = spaces.count { it.spaceKind == SpaceKind.CLOCK }

    @Test
    fun everyLayout_forEveryCount_hasNoMoreBoardsThanStations_andAtMostOneClock() {
        val custom = listOf(listOf(1, 2, 2), listOf(2, 2), listOf(3, 3), listOf(1, 1), listOf(2, 3, 1))
        val all = DreamLayouts.all.map { setup(it.id) } + custom.map { rows ->
            DreamSetupEdits.withCustomRows(DreamSetup(layoutId = DreamLayouts.CUSTOM, spaces = emptyList()), rows, List(6) { "S$it" })
        }
        for (s in all) for (n in 0..6) {
            val f = DreamSetupEdits.fitToStations(s, n)
            val wanted = minOf(n, s.boards())
            assertEquals(wanted, f.boards(), "${s.layoutId} ${s.customRows} with $n")
            assertTrue(f.clocks() <= maxOf(1, s.clocks()), "${s.layoutId} ${s.customRows} with $n: ${f.clocks()} clocks")
            assertTrue(f.spaces.isNotEmpty())
            if (f.layoutId == DreamLayouts.CUSTOM) assertEquals(f.spaces.size, f.customRows!!.sum(), "$f")
            else assertEquals(f.layout.defaults.size, f.spaces.size, "$f")
        }
    }

    @Test
    fun enoughStations_leavesTheSetupAlone() {
        val s = setup("four_grid")
        assertSame(s, DreamSetupEdits.fitToStations(s, 4))
        assertSame(s, DreamSetupEdits.fitToStations(s, 9))
    }

    @Test
    fun steppingDown_keepsTheClockAndTheStations() {
        assertEquals(DreamLayouts.CUSTOM, DreamSetupEdits.fitToStations(setup("four_grid"), 0).layoutId)
        assertEquals(listOf(SpaceKind.CLOCK), DreamSetupEdits.fitToStations(setup("four_grid"), 0).spaces.map { it.spaceKind })
        assertEquals(DreamLayouts.ONE_BOARD, DreamSetupEdits.fitToStations(setup("four_grid"), 1).layoutId)
        assertEquals(DreamLayouts.CLOCK_AND_BOARD, DreamSetupEdits.fitToStations(setup("clock_and_four"), 1).layoutId)
        val two = DreamSetupEdits.fitToStations(setup("clock_and_four"), 2)
        assertEquals(listOf(1, 2), two.customRows)
        assertEquals(listOf(null, "S1", "S2"), two.spaces.map { it.stationId })
        assertEquals("two_side", DreamSetupEdits.fitToStations(setup("four_grid"), 2).layoutId)
        assertEquals("three_row", DreamSetupEdits.fitToStations(setup("four_grid"), 3).layoutId)
        assertEquals("clock_three", DreamSetupEdits.fitToStations(setup("clock_and_four"), 3).layoutId)
        // The stations already chosen stay, in order.
        assertEquals(listOf("S0", "S1", "S2"), DreamSetupEdits.boardStations(DreamSetupEdits.fitToStations(setup("four_grid"), 3)))
    }

    @Test
    fun designYours_dropsItsLastBoardsAndEmptyRows() {
        val mine = DreamSetup(
            layoutId = DreamLayouts.CUSTOM, customRows = listOf(1, 2, 2),
            spaces = listOf(DreamSpace(SpaceKind.CLOCK.storedAs)) + List(4) { DreamSpace(SpaceKind.BOARD.storedAs, "S$it") },
        )
        val f = DreamSetupEdits.fitToStations(mine, 2)
        assertEquals(listOf(1, 2), f.customRows)
        assertEquals(listOf(SpaceKind.CLOCK, SpaceKind.BOARD, SpaceKind.BOARD), f.spaces.map { it.spaceKind })
    }

    @Test
    fun theMark_isSmallAndQuiet_andScalesWithTheScreen() {
        val phone = DreamMark.sizeDp(411f, 915f)
        val tablet = DreamMark.sizeDp(800f, 1280f)
        assertTrue(phone in 14f..20f, "phone $phone")
        assertTrue(tablet > phone && tablet <= 26f, "tablet $tablet")
        // It takes little from the layout: under 4% of a phone on its side.
        assertTrue(411f - DreamMark.contentHeightDp(915f, 411f) < 411f * 0.06f)
        assertTrue(DreamMark.ALPHA < 0.7f)
    }
}
