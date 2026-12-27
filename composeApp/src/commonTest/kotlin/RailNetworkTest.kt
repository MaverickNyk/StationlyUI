import com.stationly.app.ui.util.RailNetwork
import com.stationly.core.model.RailStatus
import com.stationly.core.util.LineStatusRanker.Tone
import com.stationly.core.util.RailRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The home screen's status card for National Rail stations: when it speaks up, and what it says. */
class RailNetworkTest {
    private var n = 0
    private fun row(status: RailStatus = RailStatus.ON_TIME, sched: String = "12:00", exp: String? = null, stale: Boolean = false) = RailRow(
        key = "k${++n}", scheduledMs = null, scheduled = sched, destination = "Woking", platform = "1", status = status,
        statusLabel = "", statusStale = stale, expected = exp, uncertain = false, reason = null, operator = null, operatorCode = "SW",
        coaches = null, isBus = false, isFerry = false, lineHint = null, circular = false, departsInMin = null,
        callsAt = emptyList(), matchesFilter = true,
    )
    private fun rows(onTime: Int, late: Int = 0, cancelled: Int = 0) = List(onTime) { row() } +
        List(late) { row(RailStatus.EXPECTED, exp = "12:09") } + List(cancelled) { row(RailStatus.CANCELLED) }
    private fun station(name: String, onTime: Int, late: Int = 0, cancelled: Int = 0, messages: List<String> = emptyList()) =
        RailNetwork.station(name, rows(onTime, late, cancelled), messages, stale = false)
    private val words = emptyMap<String, String>()

    @Test
    fun `late is five minutes or more and knows about midnight`() {
        assertEquals(4, RailNetwork.minutesLate("12:00", "12:04"))
        assertEquals(6, RailNetwork.minutesLate("23:58", "00:04"))
        assertEquals(0, RailNetwork.minutesLate("12:00", "11:58"), "early is not late")
        assertEquals(0, RailNetwork.minutesLate("00:01", "23:59"), "early, over midnight")
        assertNull(RailNetwork.minutesLate("12:00", null))
        assertNull(RailNetwork.minutesLate("12:00", "Delayed"))
        assertEquals(0, RailNetwork.station("A", listOf(row(RailStatus.EXPECTED, exp = "12:04")), emptyList(), false).late)
        assertEquals(1, RailNetwork.station("A", listOf(row(RailStatus.EXPECTED, exp = "12:05")), emptyList(), false).late)
        assertEquals(1, RailNetwork.station("A", listOf(row(RailStatus.DELAYED)), emptyList(), false).late)
        assertEquals(0, RailNetwork.station("A", listOf(row(RailStatus.DELAYED, stale = true)), emptyList(), false).late, "old data claims nothing")
    }

    @Test
    fun `a train or two at a big station is not a disruption`() {
        assertFalse(station("London Waterloo", 37, late = 2, cancelled = 1).disrupted)
        assertTrue(station("Farringdon", 30, late = 4).disrupted)
        assertTrue(station("Bicester Village", 4, cancelled = 1).disrupted, "one in five at a small one is")
        assertFalse(RailNetwork.station("A", rows(1, late = 9), emptyList(), stale = true).disrupted, "nor is a board we cannot vouch for")
        assertEquals(Tone.AMBER, station("A", 8, late = 2).tone)
        assertEquals(Tone.RED, station("A", 4, cancelled = 2).tone)
        assertEquals(Tone.GREEN, station("A", 8).tone)
    }

    @Test
    fun `the card says how it is and where`() {
        fun card(vararg s: RailNetwork.Station) = RailNetwork(s.toList()).let { it.cardTitle(words) to it.cardSubtitle(words) }
        val well = station("London Waterloo", 20)
        val late = station("Farringdon", 10, late = 5)
        val off = station("Bicester Village", 3, cancelled = 1)
        val unknown = RailNetwork.station("Leeds", emptyList(), emptyList(), stale = true)
        assertEquals("Checking trains" to "From National Rail", card(unknown))
        assertEquals("Trains running well" to "At Waterloo", card(well))
        assertEquals("Trains running well" to "At both stations", card(well, well))
        assertEquals("Trains running well" to "At all 3 stations", card(well, well, well))
        assertEquals("Trains delayed" to "At Farringdon", card(well, late))
        assertEquals("Trains delayed" to "At 2 of 3 stations", card(well, late, off))
        assertEquals("Trains delayed" to "At both stations", card(late, off))
        assertEquals("Cancellations" to "At Bicester Village", card(well, off))
        assertEquals("Cancellations" to "At 2 of 3 stations", card(well, off, station("Farringdon", 35, late = 2, cancelled = 3)), "more are off than late")
        assertEquals("At St Pancras International", card(station("London St Pancras International", 5)).second)
        for ((title, _) in listOf(card(unknown), card(well), card(late), card(off))) assertTrue(title.length <= 24, title)
    }

    @Test
    fun `the sheet puts the worst first and counts each station`() {
        val well = station("London Waterloo", 20, late = 1)
        val late = station("Farringdon", 10, late = 5, cancelled = 1)
        val off = station("Bicester Village", 1, cancelled = 2)
        val net = RailNetwork(listOf(well, late, off))
        assertEquals(listOf("Bicester Village", "Farringdon", "London Waterloo"), net.worstFirst.map { it.name })
        assertEquals("Trains delayed at 2 of 3 stations", net.headline(words))
        assertEquals("Trains are running well.", RailNetwork(listOf(well)).headline(words))
        assertEquals("5 of 16 trains late, 1 cancelled", RailNetwork.counts(late, words))
        assertEquals("2 of 3 trains cancelled", RailNetwork.counts(off, words))
        assertEquals("1 of 21 trains late", RailNetwork.counts(well, words))
        assertEquals("All 4 trains on time or close to it", RailNetwork.counts(station("A", 4), words))
        assertEquals("No live trains to go by yet", RailNetwork.counts(RailNetwork.station("A", emptyList(), emptyList(), false), words))
    }

    @Test
    fun `served words replace ours`() {
        val strings = mapOf("explore.rail.card.late" to "Delays", "explore.rail.card.at_one" to "{station}")
        val net = RailNetwork(listOf(station("Farringdon", 10, late = 5), station("Leeds", 9)))
        assertEquals("Delays", net.cardTitle(strings))
        assertEquals("Farringdon", net.cardSubtitle(strings))
    }

    @Test
    fun `switched off, the card and sheet say paused and judge nothing`() {
        val net = RailNetwork(listOf(RailNetwork.station("London Waterloo", emptyList(), emptyList(), stale = true)), paused = true)
        assertEquals("Train times paused", net.cardTitle(emptyMap()))
        assertEquals("Your stations are saved", net.cardSubtitle(emptyMap()))
        assertEquals("Live train times are paused for now. Your stations are saved.", net.headline(emptyMap()))
        assertEquals("Live times paused", RailNetwork.pausedLine(emptyMap()))
        assertEquals("Trains resting", net.cardTitle(mapOf("explore.rail.card.paused" to "Trains resting")), "served")
        assertTrue(listOf(net.cardTitle(emptyMap()), net.cardSubtitle(emptyMap()), net.headline(emptyMap())).none { '\u2013' in it || '\u2014' in it })
    }
}
