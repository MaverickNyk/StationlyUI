package rail

import com.stationly.core.model.FilterMode
import com.stationly.core.model.RailInfo
import com.stationly.core.model.RailStop
import com.stationly.core.util.RailFilter
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RailFilterTest {
    private val brighton = "9100BRGHTN"

    @Test
    fun `a train placed by its stops alone matches a calling-at board by a stop's id (2026-12-27)`() {
        val rail = RailInfo(stops = listOf(RailStop(name = "Gatwick Airport", id = "9100GTWK"), RailStop(name = "Brighton", id = brighton)))
        assertTrue(RailFilter.matches(null, rail, setOf(brighton), FilterMode.VIA))
    }

    @Test
    fun `a stop by name only still says nothing, and a stop is never taken as the end`() {
        val paris = RailInfo(stops = listOf(RailStop(name = "Paris Nord")))
        assertFalse(RailFilter.matches(null, paris, setOf(brighton), FilterMode.VIA))
        val passing = RailInfo(stops = listOf(RailStop(name = "Brighton", id = brighton)))
        assertFalse(RailFilter.matches(null, passing, setOf(brighton), FilterMode.DESTINATIONS))
    }
}
