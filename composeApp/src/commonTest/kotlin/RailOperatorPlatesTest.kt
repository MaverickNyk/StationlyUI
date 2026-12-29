import com.stationly.app.ui.selection.PlateKind
import com.stationly.app.ui.selection.RailRowMarks
import com.stationly.core.util.RailOperatorBadge
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The logo plates under a National Rail station in "Find a National Rail
 * station" (owner, 2026-12-25: "list out train company icons instead"): which
 * companies, in what order, and how many fit on the line before "+N".
 */
class RailOperatorPlatesTest {

    private val names = mapOf(
        "TL" to "Thameslink", "SE" to "Southeastern", "EM" to "East Midlands Railway",
        "LD" to "Lumo", "LF" to "Lumo", "XR" to "Elizabeth line", "LO" to "London Overground",
        "GW" to "GWR", "XC" to "CrossCountry", "SW" to "South Western Railway",
    )
    private fun badge(code: String) = names[code]?.let { RailOperatorBadge(code, it, 0xFF000000) }
    private fun badges(codes: List<String>?, shownAsIcon: List<String> = emptyList()) =
        RailRowMarks.operatorBadges(codes, shownAsIcon, known = { it in names }, badgeOf = ::badge)

    @Test
    fun `companies are listed once each, A to Z by name`() {
        val st = badges(listOf("TL", "SE", "EM", "TL", " se "))
        assertEquals(listOf("East Midlands Railway", "Southeastern", "Thameslink"), st.map { it.name })
        // Lumo runs under two codes: one plate.
        assertEquals(listOf("Lumo"), badges(listOf("LD", "LF")).map { it.name })
    }

    @Test
    fun `a company whose roundel stands beside the name is not shown twice`() {
        val paddington = badges(listOf("GW", "XR"), shownAsIcon = listOf("tube", "elizabeth-line"))
        assertEquals(listOf("GW"), paddington.map { it.code })
        val noRoundel = badges(listOf("GW", "XR"), shownAsIcon = listOf("tube"))
        assertEquals(listOf("XR", "GW"), noRoundel.map { it.code }, "Elizabeth line, then GWR")
    }

    @Test
    fun `a code the app cannot name is left out, not shown as bare letters`() {
        assertEquals(listOf("GW"), badges(listOf("GW", "ZZ")).map { it.code })
        assertEquals(emptyList(), badges(null))
        assertEquals(emptyList(), badges(listOf("", "  ")))
    }

    @Test
    fun `logos come first, then a roundel with its name, then names, each in the order given`() {
        val reading = badges(listOf("XC", "GW", "SW", "XR"))
        val kind = mapOf("GW" to PlateKind.LOGO, "XR" to PlateKind.ROUNDEL, "XC" to PlateKind.NAME, "SW" to PlateKind.NAME)
        val ordered = RailRowMarks.logosFirst(reading) { kind.getValue(it.code) }
        assertEquals(listOf("GW", "XR", "XC", "SW"), ordered.map { it.code })
    }

    @Test
    fun `plates fit on one line, with room kept for the plus that follows`() {
        val more = { n: Int -> if (n < 10) 20 else 28 }
        // All fit: no "+N".
        assertEquals(3, RailRowMarks.platesThatFit(listOf(70, 90, 90), max = 300, gap = 6, moreWidth = more))
        // 70 + 6 + 90 + 6 + 90 = 262 > 250: two fit with "+1" (70 + 6 + 90 + 6 + 20 = 192).
        assertEquals(2, RailRowMarks.platesThatFit(listOf(70, 90, 90), max = 250, gap = 6, moreWidth = more))
        // Two would fit alone (166) but not with their "+1" after them (192 > 180): one and "+2".
        assertEquals(1, RailRowMarks.platesThatFit(listOf(70, 90, 90), max = 180, gap = 6, moreWidth = more))
        // Never only "+N", however narrow.
        assertEquals(1, RailRowMarks.platesThatFit(listOf(120, 90), max = 60, gap = 6, moreWidth = more))
        assertEquals(0, RailRowMarks.platesThatFit(emptyList(), max = 60, gap = 6, moreWidth = more))
    }
}
