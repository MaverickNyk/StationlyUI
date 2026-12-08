import com.stationly.app.ui.dream.designer.Cell
import com.stationly.app.ui.dream.designer.DreamFit
import com.stationly.app.ui.dream.designer.GridForm
import com.stationly.app.ui.dream.designer.SpaceRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DreamPackTest {
    private val gap = 8f

    @Test
    fun fourBoards_closeUpAndSitInTheMiddle() {
        val form = GridForm(2, 2, listOf(Cell(0, 0), Cell(1, 0), Cell(0, 1), Cell(1, 1)))
        val rects = DreamFit.rects(form, 400f, 800f, gap)
        val packed = DreamFit.pack(form, rects, listOf(200f, 200f, 200f, 200f), 800f, gap)
        // Two rows of 200 and one gap, centred in 800.
        assertEquals(196f, packed[0].y)
        assertEquals(196f + 200f + gap, packed[2].y)
        assertEquals(200f, packed[0].h)
        assertEquals(rects[1].x, packed[1].x)
    }

    @Test
    fun aClockRowIsThreeQuartersOfABoardRow() {
        val form = GridForm(2, 2, listOf(Cell(0, 0, colSpan = 2), Cell(0, 1), Cell(1, 1)))
        val rects = DreamFit.rects(form, 800f, 400f, gap)
        val packed = DreamFit.pack(form, rects, listOf(null, 160f, 160f), 400f, gap)
        assertEquals(120f, packed[0].h)
        assertEquals(160f, packed[1].h)
        assertEquals(packed[0].y + 120f + gap, packed[1].y)
    }

    @Test
    fun aBoardOverTwoRowsMakesThemTallEnough() {
        val form = GridForm(2, 2, listOf(Cell(0, 0, rowSpan = 2), Cell(1, 0), Cell(1, 1)))
        val rects = DreamFit.rects(form, 800f, 600f, gap)
        val packed = DreamFit.pack(form, rects, listOf(300f, 100f, 100f), 600f, gap)
        assertTrue(packed[0].h >= 300f - 0.01f)
        assertEquals(packed[0].y, packed[1].y)
    }

    @Test
    fun neverMoreThanTheRoom() {
        val form = GridForm(1, 2, listOf(Cell(0, 0), Cell(0, 1)))
        val rects = DreamFit.rects(form, 400f, 300f, gap)
        val packed = DreamFit.pack(form, rects, listOf(146f, 146f), 300f, gap)
        assertTrue(packed.last().y + packed.last().h <= 300f + 0.01f)
    }

    @Test
    fun noBoards_keepsTheRoom() {
        val form = GridForm(1, 1, listOf(Cell(0, 0)))
        val rects = listOf(SpaceRect(0f, 0f, 400f, 300f))
        assertEquals(rects, DreamFit.pack(form, rects, listOf(null), 300f, gap))
    }
}
