import com.stationly.app.ui.selection.RailInsight
import com.stationly.app.ui.selection.RailStationInsight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The "Where are you going?" step's counts say only what the board can know. */
class RailInsightTest {

    @Test
    fun `a full board says or more, never a total`() {
        val leeds = RailStationInsight(emptyList(), trains = RailInsight.BOARD_MOST, operators = 4)
        assertTrue(leeds.full)
        assertEquals(
            "Busy station: 40 or more trains in the next 2 hours from 4 operators. Pick where you're going for a clearer board.",
            leeds.busyNote,
        )
        val quieter = RailStationInsight(emptyList(), trains = 25, operators = 2)
        assertFalse(quieter.full)
        assertEquals("Busy station: 25 trains in the next 2 hours. Pick where you're going for a clearer board.", quieter.busyNote)
    }

    @Test
    fun `several companies and few trains is not called busy`() {
        val euston = RailStationInsight(emptyList(), trains = 10, operators = 3)
        assertTrue(euston.busy)
        assertEquals("Trains from 3 operators leave here. Pick where you're going for a clearer board.", euston.busyNote)
    }

    @Test
    fun `a destination counted from a full board is out of the trains it holds`() {
        assertEquals("8 of the next 40 trains", RailInsight.trainsLabel(8, of = 40))
        assertEquals("8 trains in the next 2 hours", RailInsight.trainsLabel(8, of = 30))
        assertEquals("1 train in the next 2 hours", RailInsight.trainsLabel(1))
    }

    @Test
    fun `no line uses a dash`() {
        val words = listOf(
            RailStationInsight(emptyList(), trains = 40, operators = 4).busyNote,
            RailStationInsight(emptyList(), trains = 10, operators = 3).busyNote,
            RailInsight.trainsLabel(3, of = 40),
        )
        assertTrue(words.none { '–' in it || '—' in it })
    }
}
