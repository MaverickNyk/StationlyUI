import com.stationly.app.ui.dream.BoardLinePlan
import com.stationly.app.ui.dream.FlapPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The screensaver board's moving parts, as rules (code review, 2026-12-07):
 * a line's split-flap, the page rotation, and when a board takes its size.
 */
class FlapPlanTest {
    private val blank = Any()

    @Test
    fun `a new value rolls through the blank face, a time change shows at once`() {
        assertEquals(listOf(blank, "B"), FlapPlan.faces("A", "B", roll = true, instant = false, blank = blank))
        assertEquals(listOf<Any?>("B"), FlapPlan.faces("A", "B", roll = false, instant = false, blank = blank))
        assertEquals(emptyList(), FlapPlan.faces("A", "B", roll = true, instant = true, blank = blank))
        assertNull(FlapPlan.faces("A", "A", roll = true, instant = false, blank = blank))
    }

    @Test
    fun `a roll cut short on its blank face goes back to what it settled on`() {
        // Rolling A -> B, cut short on the blank face; the value goes back to A.
        var shown: Any? = blank; var next: Any? = null; val settled = "A"
        assertTrue(FlapPlan.cutShort(shown, next, settled))
        shown = settled; next = null
        // Nothing left to do: A is what it settled on, and A shows.
        assertNull(FlapPlan.faces(settled, "A", roll = true, instant = false, blank = blank))
        assertEquals("A", shown)
        // Cut short half turned (a face incoming) is caught too.
        assertTrue(FlapPlan.cutShort("A", "B", "A"))
        assertFalse(FlapPlan.cutShort("A", null, "A"))
    }

    @Test
    fun `the page carries on when the count changes, clamped`() {
        assertEquals(1, BoardLinePlan.nextPage(0, 3))
        assertEquals(0, BoardLinePlan.nextPage(2, 3))
        // On page 3 of 3, a platform goes quiet and there are 2: carry on
        // from the last one, round to the first, not back to the start mid-way.
        assertEquals(0, BoardLinePlan.nextPage(2, 2))
        // On page 2 of 3, now 4: on to page 3, not reset.
        assertEquals(2, BoardLinePlan.nextPage(1, 4))
        assertEquals(0, BoardLinePlan.nextPage(5, 1))
        assertEquals(0, BoardLinePlan.nextPage(0, 0))
    }

    @Test
    fun `a board with no trains yet is not a shape to keep`() {
        assertFalse(BoardLinePlan.hasTrains(emptyList()))
        assertFalse(BoardLinePlan.hasTrains(listOf(BoardLinePlan.Platform(true, 0), BoardLinePlan.Platform(true, 0))))
        assertTrue(BoardLinePlan.hasTrains(listOf(BoardLinePlan.Platform(true, 0), BoardLinePlan.Platform(true, 2))))
    }
}
