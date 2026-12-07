import com.stationly.app.ui.dream.DreamLayout
import com.stationly.app.ui.dream.canonicalStationIds
import com.stationly.app.ui.dream.dreamBoardsFor
import com.stationly.app.ui.dream.dreamStationOptions
import com.stationly.app.ui.dream.resolveBoardStations
import com.stationly.app.ui.dream.designer.DreamLayouts
import com.stationly.app.ui.dream.designer.DreamSetup
import com.stationly.app.ui.dream.designer.DreamSetupEdits
import com.stationly.app.ui.dream.designer.DreamSpace
import com.stationly.app.ui.dream.designer.canonicalSetup
import com.stationly.app.ui.dream.designer.SpaceKind
import com.stationly.core.model.UserSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Existing screensaver users, as the designer arrives (owner, 2026-12-07).
 *
 * The old screensaver stored a layout (Fullscreen board, or Clock and board)
 * and one stop's code: for a bus stop, ONE side of the road, one direction.
 * With the designer on, that choice opens on the whole station: every line
 * and direction the user follows there. With it off, nothing changes at all.
 */
class DreamMigrationTest {

    private fun board(station: String, line: String, direction: String, hub: String = "", name: String = "Smithwood Close", mode: String = "bus") =
        UserSelection(
            mode = mode, line = line, station = station, parentStationId = hub, stationName = name,
            direction = direction, destinations = emptyList(), destinationIds = emptyList(),
        )

    // Smithwood Close: two poles of one hub, the 39 each way and the 639 on one side.
    private val poleA39 = board("490A", "39", "inbound", hub = "HUB1")
    private val poleB39 = board("490B", "39", "outbound", hub = "HUB1")
    private val poleB639 = board("490B", "639", "outbound", hub = "HUB1")
    // A tube station with no hub: its code is its own grouping.
    private val kx = board("940GZZLUKSX", "victoria", "inbound", name = "King's Cross", mode = "tube")
    private val all = listOf(kx, poleA39, poleB39, poleB639)

    @Test
    fun `old layouts carry over as they were`() {
        val full = DreamSetup.fromLegacy(DreamLayout.FULLSCREEN_BOARD, "490A")
        assertEquals(DreamLayouts.ONE_BOARD, full.layoutId)
        assertEquals(listOf("490A"), DreamSetupEdits.boardStations(full))
        val clock = DreamSetup.fromLegacy(DreamLayout.CLOCK_AND_BOARD, "490A")
        assertEquals(DreamLayouts.CLOCK_AND_BOARD, clock.layoutId)
        assertEquals(listOf(SpaceKind.CLOCK, SpaceKind.BOARD), clock.spaces.map { it.spaceKind })
        // Auto (no station chosen) stays Auto.
        assertEquals(listOf<String?>(null), DreamSetupEdits.boardStations(DreamSetup.fromLegacy(DreamLayout.CLOCK_AND_BOARD, null)))
        assertEquals(listOf<String?>(null), DreamSetupEdits.boardStations(DreamSetup.fromLegacy(DreamLayout.CLOCK_AND_BOARD, "")))
    }

    @Test
    fun `designer on - one side of the road opens on the whole station`() {
        // Every board at the hub: both sides, both lines, both directions.
        assertEquals(setOf(poleA39, poleB39, poleB639), dreamBoardsFor(all, "490A", byHub = true).toSet())
        assertEquals(setOf(poleA39, poleB39, poleB639), dreamBoardsFor(all, "490B", byHub = true).toSet())
        // The picker shows it as the one station, chosen.
        val options = dreamStationOptions(all, byHub = true)
        assertEquals(listOf("940GZZLUKSX", "HUB1"), options.map { it.stationId })
        assertEquals(listOf<String?>("HUB1"), canonicalStationIds(listOf("490A"), options))
        assertEquals(listOf<String?>("HUB1"), resolveBoardStations(canonicalStationIds(listOf("490B"), options), options.map { it.stationId }))
    }

    @Test
    fun `designer on - a station with no hub is unchanged`() {
        assertEquals(listOf(kx), dreamBoardsFor(all, "940GZZLUKSX", byHub = true))
        assertEquals(listOf<String?>("940GZZLUKSX"), canonicalStationIds(listOf("940GZZLUKSX"), dreamStationOptions(all)))
    }

    @Test
    fun `designer off - exactly the old rule, the stop and only it`() {
        assertEquals(listOf(poleA39), dreamBoardsFor(all, "490A", byHub = false))
        assertEquals(listOf(poleB39, poleB639), dreamBoardsFor(all, "490B", byHub = false))
        assertEquals(listOf("940GZZLUKSX", "490A", "490B"), dreamStationOptions(all, byHub = false).map { it.stationId })
        // Auto, and a station since deleted: the top board's stop.
        assertEquals(listOf(kx), dreamBoardsFor(all, null, byHub = false))
        assertEquals(listOf(kx), dreamBoardsFor(all, "gone", byHub = false))
    }

    @Test
    fun `designer off after a designer save - a hub finds its stop, not the top station`() {
        assertEquals(listOf(poleA39), dreamBoardsFor(all, "HUB1", byHub = false))
    }

    @Test
    fun `nobody's one-station screensaver is stepped down`() {
        for (legacy in DreamLayout.entries) {
            val s = DreamSetup.fromLegacy(legacy, "490A")
            for (n in 1..5) assertEquals(s, DreamSetupEdits.fitToStations(s, n))
        }
    }

    @Test
    fun `a broken saved setup reads as the old keys`() {
        assertNull(DreamSetup.fromJson("{not json"))
        assertNull(DreamSetup.fromJson(null))
    }

    @Test
    fun `picking a carried-over station for another space moves it, not shows it twice`() {
        val options = dreamStationOptions(all, byHub = true)
        // Upgraded: space 0 holds the old stop code.
        val old = DreamSetup(
            layoutId = "two_side",
            spaces = listOf(DreamSpace(SpaceKind.BOARD.storedAs, "490A"), DreamSpace(SpaceKind.BOARD.storedAs, "940GZZLUKSX")),
        )
        val draft = canonicalSetup(old, options)
        assertEquals(listOf("HUB1", "940GZZLUKSX"), DreamSetupEdits.boardStations(draft))
        val moved = DreamSetupEdits.withSpace(draft, 1, DreamSpace(SpaceKind.BOARD.storedAs, "HUB1"))
        assertEquals(listOf(null, "HUB1"), DreamSetupEdits.boardStations(moved))
        // Nothing to map: the same object back.
        kotlin.test.assertSame(draft, canonicalSetup(draft, options))
    }
}
