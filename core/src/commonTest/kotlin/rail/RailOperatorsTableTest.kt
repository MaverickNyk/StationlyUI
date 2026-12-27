package rail

import com.stationly.core.util.RailOperators
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The offline company table: what a board shows before the served list
 * (/api/v1/rail/operators) arrives, or with no network at all.
 */
class RailOperatorsTableTest {
    @Test
    fun lumoStirlingHasLumosNameAndColourOffline() {
        // PR #126 review: LF fell back to "Lumo Stirling" in neutral grey.
        val lf = RailOperators.badge("LF", "Lumo Stirling")!!
        val ld = RailOperators.badge("LD", null)!!
        assertEquals("Lumo", lf.name)
        assertEquals(ld.argb, lf.argb)
    }
}
