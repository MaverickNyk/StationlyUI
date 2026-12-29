package rail

import com.stationly.core.util.RailPageOrder
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A widget's pages keep their places while the busiest company changes
 * (code review, 2026-12-22): only a page coming or going moves anything.
 */
class RailPageOrderTest {
    @Test
    fun firstSightKeepsTheBusiestFirstOrder() {
        assertEquals(listOf("co:TL", "co:EM", "co:SE"), RailPageOrder.next(emptyList(), listOf("co:TL", "co:EM", "co:SE")))
    }

    @Test
    fun aNewBusiestOrderMovesNothing() {
        val seen = listOf("co:TL", "co:EM", "co:SE", "co:ES")
        assertEquals(seen, RailPageOrder.next(seen, listOf("co:TL", "co:SE", "co:EM", "co:ES")))
    }

    @Test
    fun aNewPageGoesLastAndAGonePageIsForgotten() {
        val seen = listOf("co:TL", "co:ES", "co:EM")
        // Eurostar's last train left; Southeastern started running.
        assertEquals(listOf("co:TL", "co:EM", "co:SE"), RailPageOrder.next(seen, listOf("co:SE", "co:TL", "co:EM")))
        // Eurostar back in the morning: at the end, so no page already turning moves.
        assertEquals(listOf("co:TL", "co:EM", "co:SE", "co:ES"), RailPageOrder.next(listOf("co:TL", "co:EM", "co:SE"), listOf("co:ES", "co:TL", "co:EM", "co:SE")))
    }
}
