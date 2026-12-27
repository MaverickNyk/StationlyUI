package rail

import com.stationly.core.config.BoardPolicy
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.RailInfo
import com.stationly.core.repository.RailStation
import com.stationly.core.util.RailBoard
import com.stationly.core.util.StaleColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * How long a rail train's status may stand, and how a rail board's "ago" ages.
 * Since 2026-12-26 the Syncer checks a rail board every 2 to 10 minutes and
 * sends an unchanged one to phones every 15, so both the home board and the
 * widget keep a status for 25 minutes (they were 5 and 15).
 */
class RailWidgetStatusAgeTest {

    private val now = 1_800_000_000_000L
    private val min = 60_000L

    private fun train(id: String, inMin: Long, status: String, expectedInMin: Long? = null) = PredictionDisplay(
        destination = "Corby", platform = "1", eta = "", isDue = false, targetEpochMs = now + inMin * min,
        rail = RailInfo(
            serviceId = id, operatorCode = "EM", stdMs = now + inMin * min, status = status,
            expectedMs = expectedInMin?.let { now + it * min },
        ),
    )

    private val board = listOf(
        train("a", 12, "ON_TIME"),
        train("b", 20, "EXPECTED", expectedInMin = 24),
        train("c", 30, "CANCELLED"),
    )

    private fun labels(policy: BoardPolicy, ageMin: Long) =
        RailBoard.rows(board, now, syncedAtMs = now - ageMin * min, policy = policy).map { it.statusLabel }

    @Test
    fun `a board keeps its statuses for 25 minutes, through a quiet board's longest gap`() {
        // The Syncer sends an unchanged rail board to phones every 15 minutes and
        // checks it at most every 10 (2026-12-26), so a healthy board can be
        // about 25 minutes old: "On time" must last that, and no longer.
        assertEquals(25 * min, BoardPolicy.DEFAULT.railStatusMaxAgeMs)
        assertEquals(listOf("On time", "Exp ${clock(24)}", "Cancelled"), labels(BoardPolicy.DEFAULT, 24))
        assertEquals(listOf("", "", "Cancelled"), labels(BoardPolicy.DEFAULT, 26))
    }

    @Test
    fun `a widget keeps it as long, and not for ever`() {
        val widget = BoardPolicy.DEFAULT.forWidget()
        assertEquals(25 * min, widget.railStatusMaxAgeMs)
        assertEquals(listOf("On time", "Exp ${clock(24)}", "Cancelled"), labels(widget, 14))
        assertEquals(listOf("", "", "Cancelled"), labels(widget, 26))
    }

    @Test
    fun `the widget's age is served, within 1 to 30 minutes`() {
        val key = BoardPolicy.KEY_RAIL_WIDGET_STATUS_MAX_AGE
        assertEquals("board.rail.widgetStatusMaxAgeMs", key)
        assertEquals(600_000L, BoardPolicyStore.resolve(mapOf(key to "600000")).railWidgetStatusMaxAgeMs)
        assertEquals(60_000L, BoardPolicyStore.resolve(mapOf(key to "5")).railWidgetStatusMaxAgeMs)
        assertEquals(1_800_000L, BoardPolicyStore.resolve(mapOf(key to "99999999")).railWidgetStatusMaxAgeMs)
        assertEquals(1_500_000L, BoardPolicyStore.resolve(mapOf(key to "soon")).railWidgetStatusMaxAgeMs)
        // The home board's own age is untouched by it.
        assertEquals(1_500_000L, BoardPolicyStore.resolve(mapOf(key to "600000")).railStatusMaxAgeMs)
    }

    @Test
    fun `a station read for a widget is stale by the widget's age`() {
        val policy = BoardPolicy.DEFAULT.copy(railStatusMaxAgeMs = 5 * min, railWidgetStatusMaxAgeMs = 15 * min)
        val home = RailStation(board, emptyList(), emptyList(), syncedAtMs = now - 8 * min, policy = policy)
        val widget = home.copy(policy = policy.forWidget())
        assertTrue(home.isStale(now))
        assertFalse(widget.isStale(now))
        assertEquals("On time", widget.rows(now).first().statusLabel)
        assertEquals("", home.rows(now).first().statusLabel)
    }

    @Test
    fun `a rail board's ago turns grey at 15 minutes and red at 40, a TfL board's at 1 and 3`() {
        val p = BoardPolicy.DEFAULT
        assertEquals(StaleColor.AMBER, StaleColor.colorForAge(10 * min, p, rail = true))
        assertEquals(StaleColor.GREY, StaleColor.colorForAge(15 * min, p, rail = true))
        assertEquals(StaleColor.GREY, StaleColor.colorForAge(31 * min, p, rail = true), "a board with no trains, checked every 30")
        assertEquals(StaleColor.RED, StaleColor.colorForAge(40 * min, p, rail = true))
        assertEquals(StaleColor.GREY, StaleColor.colorForAge(2 * min, p))
        assertEquals(StaleColor.RED, StaleColor.colorForAge(3 * min, p))
        assertEquals(now + 15 * min, StaleColor.nextTransitionMs(now, now, p, rail = true))
        val served = BoardPolicyStore.resolve(mapOf(BoardPolicy.KEY_RAIL_FRESH to "600000", BoardPolicy.KEY_RAIL_STALE to "300000"))
        assertEquals(600_000L, served.railFreshMs)
        assertEquals(600_000L, served.railStaleMs, "red never before grey")
    }

    private fun clock(inMin: Long): String =
        RailBoard.rows(listOf(train("x", inMin, "ON_TIME")), now, syncedAtMs = now).first().scheduled
}
