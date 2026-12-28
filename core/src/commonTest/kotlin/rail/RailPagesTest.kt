package rail

import com.stationly.core.model.RailStatus
import com.stationly.core.util.RailBoard
import com.stationly.core.model.RailInfo
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.util.MultiLineBoardProcessor.Row
import com.stationly.core.util.PlatformPages
import com.stationly.core.util.RailColumns
import com.stationly.core.util.RailOneLine
import com.stationly.core.util.RailOperators
import com.stationly.core.util.RailPages
import com.stationly.core.util.RailRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RailPagesTest {
    private var n = 0
    private fun train(
        dest: String, op: String?, vararg calls: String, status: RailStatus = RailStatus.ON_TIME, platform: String = "1",
        expected: String? = null, stale: Boolean = false, bus: Boolean = false,
    ): RailRow {
        n++
        val label = when {
            status == RailStatus.CANCELLED -> "Cancelled"
            stale -> ""
            status == RailStatus.ON_TIME -> "On time"
            status == RailStatus.EXPECTED -> "Exp $expected"
            status == RailStatus.DELAYED -> "Delayed"
            else -> ""
        }
        return RailRow(
            key = "k$n", scheduledMs = n * 60_000L, scheduled = "18:${n.toString().padStart(2, '0')}", destination = dest,
            platform = platform, status = status, statusLabel = label, statusStale = stale, expected = expected,
            uncertain = false, reason = null, operator = null, operatorCode = op, coaches = null, isBus = bus,
            isFerry = false, lineHint = null, circular = false, departsInMin = 5, callsAt = calls.toList(), matchesFilter = true,
        )
    }

    private fun titles(rows: List<Row>) = rows.filterIsInstance<Row.PlatformHeader>().map { it.title }
    private fun trains(page: List<Row>) = page.filterIsInstance<Row.Departure>().map { it.destination }

    private fun stPancras() = listOf(
        train("Brighton", "TL", "GTW"), train("Sheffield", "EM", "LEI"), train("Bedford", "TL", "LUT"),
        train("Margate", "SE", "AFK"), train("Nottingham", "EM", "LEI"), train("Gatwick Airport", "TL", "GTW"),
    )

    @Test
    fun `a busy station pages each company busiest first and has no all trains page`() {
        val pages = PlatformPages.split(RailPages.paged(stPancras()))
        assertEquals(listOf("Thameslink", "East Midlands Railway", "Southeastern"), titles(pages.flatten()))
        assertEquals(listOf("Brighton", "Bedford", "Gatwick Airport"), trains(pages[0]))
        assertEquals(6, pages.sumOf { trains(it).size }, "every train on one page")
        assertEquals(listOf("TL", "EM", "SE"), pages.map { RailPages.companyOf(PlatformPages.key(it)) })
    }

    @Test
    fun `a widget left on a company stays on it when the order changes`() {
        val before = RailPages.paged(stPancras())
        val key = PlatformPages.key(PlatformPages.page(before, 2))
        assertEquals("Southeastern", PlatformPages.title(PlatformPages.page(before, 2)))
        val after = RailPages.paged(stPancras() + List(5) { train("Dover Priory", "SE", "AFK") })
        assertEquals("Southeastern", PlatformPages.title(PlatformPages.page(after, PlatformPages.resolve(after, key, 2))))
        assertEquals(0, PlatformPages.resolve(after, key, 2), "now the busiest")
    }

    @Test
    fun `companies about as busy as each other keep their places as counts change`() {
        // Farringdon, 2026-12-18: Thameslink and the Elizabeth line traded first place every few minutes.
        fun farringdon(tl: Int, xr: Int) = List(tl) { train("Bedford", "TL", "STP") } + List(xr) { train("Shenfield", "XR", "LST") }
        val orders = listOf(17 to 20, 19 to 18, 18 to 21, 21 to 17).map { (tl, xr) -> RailOperators.companies(farringdon(tl, xr)).map { it.code } }
        assertEquals(1, orders.distinct().size, orders.toString())
        // A clearly busier company still leads: St Pancras.
        assertEquals("TL", RailOperators.companies(List(28) { train("Brighton", "TL", "GTW") } + List(4) { train("Sheffield", "EM", "LEI") }).first().code)
        // And a board on screen keeps the order it first showed.
        assertEquals(listOf("TL", "XR"), RailOperators.inOrderSeen(RailOperators.companies(farringdon(2, 30)), listOf("TL", "XR")).map { it.code })
    }

    @Test
    fun `two companies with as many trains keep their order as trains leave`() {
        val rows = listOf(train("Leeds", "GR", "PBO"), train("Cambridge", "GN", "SVG"), train("Ely", "GN", "SVG"), train("York", "GR", "PBO"))
        val order = titles(RailPages.paged(rows))
        assertEquals(order, titles(RailPages.paged(rows.drop(1) + train("Hull", "GR", "PBO"))))
    }

    @Test
    fun `one company pages by direction where the board has clear ones`() {
        val rows = listOf(
            train("London Marylebone", "CH", "HDM", "MYB"), train("Oxford", "CH", "OXP", "OXF"),
            train("London Marylebone", "CH", "MYB"), train("Oxford", "CH", "OXF"),
        )
        val pages = PlatformPages.split(RailPages.paged(rows))
        assertEquals(listOf("To London Marylebone", "To Oxford"), titles(pages.flatten()))
        assertEquals(listOf("Oxford", "Oxford"), trains(pages[1]))
    }

    @Test
    fun `one company and no clear directions is one page under its name`() {
        val rows = listOf("Hounslow", "Addlestone", "Dorking", "Teddington").map { train(it, "SW", "CLJ", "VXH") }
        assertEquals(listOf("South Western Railway"), titles(RailPages.paged(rows)))
    }

    @Test
    fun `no company at all is still a page and no trains is none`() {
        assertEquals(listOf("All trains"), titles(RailPages.paged(listOf(train("Woking", null, "WOK")))))
        assertTrue(RailPages.paged(emptyList()).isEmpty())
    }

    @Test
    fun `a train with no company at a station with several goes on a last page, never on none`() {
        val rows = stPancras() + train("Bedford", null, "LUT")
        val pages = PlatformPages.split(RailPages.paged(rows))
        assertEquals(RailPages.OTHER_TITLE, titles(pages.last()).single())
        assertEquals(listOf("Bedford"), trains(pages.last()))
        assertEquals(titles(RailPages.paged(stPancras())), titles(pages.dropLast(1).flatten()), "the company pages are as they were")
    }

    @Test
    fun `the list shows every train once`() {
        val rows = stPancras()
        assertEquals(rows.map { it.destination }, trains(RailPages.listed(rows)))
        assertTrue(titles(RailPages.listed(rows)).isEmpty(), "no clear directions, so no headings")
    }

    @Test
    fun `the train to announce is the next one still running`() {
        val page = RailPages.paged(listOf(train("Woking", "SW", "WOK", status = RailStatus.CANCELLED), train("Alton", "SW", "AON")))
        assertEquals("Alton", RailPages.nextOn(page)?.destination)
        assertNull(RailPages.nextOn(RailPages.paged(listOf(train("Woking", "SW", status = RailStatus.CANCELLED)))))
    }

    @Test
    fun `a narrow row says what matters most`() {
        assertEquals("Plat 3", RailOneLine.note(train("Woking", "SW", platform = "3")))
        assertEquals("On time", RailOneLine.note(train("Woking", "SW", platform = "")))
        assertEquals("", RailOneLine.note(train("Woking", "SW", platform = ""), short = true), "the room is the destination's")
        val late = train("Woking", "SW", status = RailStatus.EXPECTED, expected = "07:58", platform = "3")
        assertEquals("Exp 07:58", RailOneLine.note(late))
        assertEquals("07:58", RailOneLine.note(late, short = true))
        val off = train("Woking", "SW", status = RailStatus.CANCELLED)
        assertEquals("Cancelled", RailOneLine.note(off))
        assertEquals("Canc.", RailOneLine.note(off, short = true))
        assertEquals("", RailOneLine.platform(off), "nobody should go to a platform for it")
        assertEquals("Delayed", RailOneLine.note(train("Woking", "SW", status = RailStatus.DELAYED), short = true))
        assertEquals("Bus", RailOneLine.note(train("Woking", "SW", bus = true, platform = "")))
    }

    @Test
    fun `old data claims no status but keeps the platform and a cancellation`() {
        assertEquals("Plat 3", RailOneLine.note(train("Woking", "SW", platform = "3", stale = true)))
        assertEquals("", RailOneLine.note(train("Woking", "SW", platform = "", stale = true)))
        val late = train("Woking", "SW", status = RailStatus.EXPECTED, expected = "07:58", platform = "", stale = true)
        assertEquals("", RailOneLine.note(late))
        assertEquals("", RailOneLine.note(late, short = true))
        assertEquals("Cancelled", RailOneLine.note(train("Woking", "SW", status = RailStatus.CANCELLED, stale = true)))
    }

    @Test
    fun `only a london terminal drops the word london`() {
        assertEquals(listOf("London Marylebone", "Marylebone"), RailOneLine.destinationVariants("London Marylebone"))
        assertEquals(listOf("London King's Cross", "King's Cross"), RailOneLine.destinationVariants("London King's Cross"))
        assertEquals(listOf("London Bridge"), RailOneLine.destinationVariants("London Bridge"))
        assertEquals(listOf("London Fields"), RailOneLine.destinationVariants("London Fields"))
        assertEquals(listOf("Oxford"), RailOneLine.destinationVariants("Oxford"))
        assertEquals(listOf("To London Marylebone", "To Marylebone"), RailPages.headingVariants("To London Marylebone"))
        assertEquals(listOf("Thameslink"), RailPages.headingVariants("Thameslink"))
    }

    @Test
    fun `a train is read aloud as a sentence`() {
        assertEquals("18:01 to Woking, platform 3, on time", RailOneLine.spoken(train("Woking", "SW", platform = "3")))
        assertEquals("18:02 to Alton, platform 1, expected 18:09",
            RailOneLine.spoken(train("Alton", "SW", status = RailStatus.EXPECTED, expected = "18:09")))
        assertEquals("18:03 to Alton, cancelled", RailOneLine.spoken(train("Alton", "SW", status = RailStatus.CANCELLED)))
        assertEquals("18:04 to Alton, replacement bus, on time", RailOneLine.spoken(train("Alton", "SW", bus = true)))
    }

    // ── A surface that turns its own pages ──────────────────────────────────

    @Test
    fun `pages keep the place they first had as trains leave`() {
        fun pages(rows: List<RailRow>) = PlatformPages.split(RailPages.paged(rows))
        fun keys(p: List<List<Row>>) = p.map { PlatformPages.key(it) }
        val first = pages(stPancras())
        val seen = keys(first)
        // Southeastern is now the busiest, and Avanti West Coast has turned up.
        val later = pages(stPancras() + List(5) { train("Dover Priory", "SE", "AFK") } + train("Glasgow Central", "VT", "CRE"))
        assertEquals("co:SE", keys(later)[0], "busiest first, before they are put back")
        assertEquals(seen + "co:VT", keys(RailPages.inOrderSeen(later, seen)))
        // One company to begin with, then more: the one on show keeps first place.
        assertEquals("co:TL", keys(RailPages.inOrderSeen(later, listOf("co:TL"))).first())
    }

    @Test
    fun `other trains stay on the last page when pages are put back in order`() {
        // PR #126 review: the unnamed page shares All trains' key and was sorted first.
        fun pages(rows: List<RailRow>) = PlatformPages.split(RailPages.paged(rows))
        val p = pages(stPancras() + train("Bedford", null, "BDM"))
        assertEquals(RailPages.OTHER_TITLE, PlatformPages.title(p.last()), "built last")
        val seen = p.map { PlatformPages.key(it) }
        val ordered = RailPages.inOrderSeen(p, seen)
        assertEquals(RailPages.OTHER_TITLE, PlatformPages.title(ordered.last()))
        assertEquals(p.dropLast(1).map { PlatformPages.key(it) }, ordered.dropLast(1).map { PlatformPages.key(it) })
    }

    // ── Columns ─────────────────────────────────────────────────────────────

    /** The phone's font, near enough: 0.54 of its size a character, bold a little wider. */
    private val measure = { text: String, sp: Float, bold: Boolean -> text.length * sp * if (bold) 0.58f else 0.54f }

    private fun columns(widthDp: Float, sp: Float = 15f, vararg rows: RailRow) = RailColumns.of(widthDp, sp, rows.toList(), measure)

    @Test
    fun `a column each where a long destination still fits beside them`() {
        val wide = columns(358f)
        assertTrue(wide.split)
        assertEquals("On time", wide.note(train("Woking", "SW", platform = "3")))
        assertEquals(358f, wide.widthDp, 0.01f)
        val narrow = columns(224f)
        assertTrue(!narrow.split && !narrow.short)
        assertEquals("Plat 3", narrow.note(train("Woking", "SW", platform = "3")))
        assertEquals("Exp 07:58", narrow.note(train("Woking", "SW", status = RailStatus.EXPECTED, expected = "07:58")))
        val smallest = columns(134f, 13f)
        assertEquals("07:58", smallest.note(train("Woking", "SW", status = RailStatus.EXPECTED, expected = "07:58")))
    }

    @Test
    fun `one long platform widens the column for every train and never takes it away`() {
        val few = listOf(train("Woking", "SW", platform = "9"), train("Alton", "SW", platform = "22"))
        val plain = columns(358f, rows = few.toTypedArray())
        assertEquals(columns(358f).platformDp, plain.platformDp, "one digit or two, the same column")
        val wide = columns(358f, rows = (few + train("Leeds", "GR", platform = "12D")).toTypedArray())
        assertTrue(wide.platformDp > plain.platformDp)
        // The narrowest width that has columns has them whatever the platforms are called.
        for (width in 200..400) assertEquals(
            columns(width.toFloat()).split,
            columns(width.toFloat(), rows = arrayOf(train("Leeds", "GR", platform = "Unknown until later"))).split, "$width dp",
        )
    }

    @Test
    fun `a train with no platform yet gives its destination the space`() {
        val c = columns(358f)
        val waiting = train("Margate via Canterbury West", "SE", platform = "")
        val announced = train("Margate via Canterbury West", "SE", platform = "12")
        assertTrue(c.split && !c.inColumns(waiting) && c.inColumns(announced))
        assertEquals("Margate via Canterbury West", c.destination(waiting, 15f, measure))
        // Never claims what is not known: its status still shows, on its own.
        assertEquals("On time", c.note(waiting))
        assertTrue(!c.inColumns(train("Woking", "SW", status = RailStatus.CANCELLED)), "a cancelled train has no platform")
    }

    // ── Names ───────────────────────────────────────────────────────────────

    /** Ten to a letter: a room of 120 is twelve letters. */
    private fun fitted(name: String, letters: Int) = RailOneLine.fitted(name, letters * 10f) { it.length * 10f }

    @Test
    fun `a long name is said the fullest way that fits`() {
        assertEquals("Sutton (London) via Wimbledon", fitted("Sutton (London) via Wimbledon", 29))
        assertEquals("Sutton via Wimbledon", fitted("Sutton (London) via Wimbledon", 28))
        // The route cut short still tells two Suttons apart; with under three letters of it left, the place is said whole.
        assertEquals("Sutton via Wimbledon", fitted("Sutton (London) via Wimbledon", 15))
        assertEquals("Sutton", fitted("Sutton (London) via Wimbledon", 14))
        assertEquals("Heathrow T5", fitted("Heathrow Airport T5", 12), "never three rows of Heathrow Airport...")
        assertEquals("Clapham Jn", fitted("Clapham Junction", 12))
        assertEquals("Windsor & Eton R'side", fitted("Windsor & Eton Riverside", 22))
        assertEquals("Liverpool Lime St", fitted("Liverpool Lime Street", 18))
    }

    @Test
    fun `a name that fits is never touched and one that cannot is still a name`() {
        for (name in listOf("Woking", "London Bridge", "London Marylebone", "Clapham Junction", "Heathrow Airport T5"))
            assertEquals(name, fitted(name, name.length))
        assertEquals("London Bridge", fitted("London Bridge", 3), "cut off, never called Bridge")
        assertEquals("London Fields", fitted("London Fields", 5))
    }

    @Test
    fun `a way round two places keeps the first`() {
        assertEquals(
            listOf("Liverpool Lime Street via Crewe & Runcorn", "Liverpool Lime St via Crewe & Runcorn",
                "Liverpool Lime Street via Crewe", "Liverpool Lime St via Crewe", "Liverpool Lime Street", "Liverpool Lime St"),
            RailOneLine.destinationVariants("Liverpool Lime Street via Crewe & Runcorn"),
        )
        assertEquals("Guildford" to "Cobham & Stoke d'Abernon", RailOneLine.placeAndRoute("Guildford via Cobham & Stoke d'Abernon"))
        assertEquals("Guildford" to null, RailOneLine.placeAndRoute("Guildford"))
    }

    @Test
    fun `a London terminal loses London only where it has to`() {
        val train = train("London Marylebone", "CH", platform = "2")
        assertEquals("London Marylebone", columns(520f).destination(train, 15f, measure))
        assertEquals("Marylebone", columns(224f).destination(train, 15f, measure))
        val bridge = train("London Bridge", "SN", platform = "2")
        assertEquals("London Bridge", columns(134f, 13f).destination(bridge, 13f, measure), "cut off, never called Bridge")
        assertEquals("St Pancras International", RailOneLine.placeVariants("London St Pancras International")[1])
    }

    @Test
    fun `a heading of two places keeps both however short it gets`() {
        assertEquals(
            listOf("To London Marylebone", "To Marylebone"), RailPages.headingVariants("To London Marylebone"),
        )
        assertEquals(listOf("Towards London Paddington", "Towards Paddington"), RailPages.headingVariants("Towards London Paddington"))
        assertEquals(
            listOf("To Abbey Wood and Sutton (London)", "To Abbey Wood and Sutton", "To Abbey Wood & Sutton", "Abbey Wood & Sutton"),
            RailPages.headingVariants("To Abbey Wood and Sutton (London)"),
        )
        assertEquals(listOf("Thameslink"), RailPages.headingVariants("Thameslink"))
    }

    @Test
    fun `one train ending short does not take a widget off its page`() {
        fun board(short: Boolean) = List(3) { train("London Marylebone", "CH", "HWY", "London Marylebone") } +
            List(3) { train("Oxford", "CH", "OXP", "Oxford") } + (if (short) listOf(train("High Wycombe", "CH", "HWY")) else emptyList())
        fun keys(rows: List<Row>) = rows.filterIsInstance<Row.PlatformHeader>().map { it.key }
        fun withEnds(rows: List<RailRow>) = rows.map { it.copy(ends = listOf(com.stationly.core.util.RailEnd(if (it.destination == "High Wycombe") "HWY" else it.destination, it.destination))) }
        val before = RailPages.paged(withEnds(board(false))); val after = RailPages.paged(withEnds(board(true)))
        assertEquals(listOf("To London Marylebone", "To Oxford"), titles(before))
        assertEquals(listOf("Towards London Marylebone", "To Oxford"), titles(after))
        assertEquals(keys(before), keys(after))
    }

    // ── The iOS widget's pages ──────────────────────────────────────────────

    private val t0 = 1_800_000_000_000L
    private fun stored(i: Int, op: String) = PredictionDisplay(
        destination = "Bedford", platform = "1", eta = "", isDue = false, targetEpochMs = t0 + 600_000L * (i + 1),
        rail = RailInfo(serviceId = "w$op$i", operatorCode = op, stdMs = t0 + 600_000L * (i + 1), status = "ON_TIME"),
    )

    @Test
    fun `a widget page says whether it holds every train it has`() {
        val all = (0 until 3).map { stored(it, "TL") } + (0 until 14).map { stored(it, "EM") }
        val shown = RailBoard.rows(all, t0, t0)
        val pages = RailPages.widgetPages(all, shown)
        assertEquals(listOf("co:EM" to false, "co:TL" to true), pages.map { it.key to it.complete }.sortedBy { it.first })
        assertEquals(12, pages.first { it.key == "co:EM" }.predictions.size, "cut at the most a page holds: not the last train")
        assertEquals(3, pages.first { it.key == "co:TL" }.predictions.size)
    }
}
