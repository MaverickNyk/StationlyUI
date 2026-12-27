package rail

import com.stationly.core.model.RailStatus
import com.stationly.core.model.RailStop
import com.stationly.core.util.RailEnd
import com.stationly.core.util.RailGrouping
import com.stationly.core.util.RailOperators
import com.stationly.core.util.RailRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Shapes taken from live staging boards on 2026-12-14. */
class RailGroupingTest {
    private var n = 0
    private fun row(dest: String, vararg calls: String, op: String? = "CH") = RailRow(
        key = "k${n++}", scheduledMs = n * 60_000L, scheduled = "18:0$n", destination = dest, platform = "1",
        status = RailStatus.ON_TIME, statusLabel = "On time", statusStale = false, expected = null, uncertain = false,
        reason = null, operator = null, operatorCode = op, coaches = null, isBus = false, isFerry = false,
        lineHint = null, circular = false, departsInMin = 5, callsAt = calls.toList(), matchesFilter = true,
    )

    @Test
    fun `a two way station splits into its two directions`() {
        val rows = listOf(
            row("London Marylebone", "HDM", "HWY", "MYB"), row("Oxford", "OXP", "OXF"),
            row("London Marylebone", "HWY", "MYB"), row("Oxford", "OXF"),
            row("London Marylebone", "MYB"), row("Oxford", "OXP", "OXF"),
        )
        val g = RailGrouping.groups(rows)
        assertEquals(listOf("To London Marylebone", "To Oxford"), g.map { it.title })
        assertEquals(listOf(3, 3), g.map { it.rows.size })
        assertTrue(g[0].rows.zipWithNext().all { (a, b) -> a.scheduledMs!! < b.scheduledMs!! }, "timetable order kept")
    }

    @Test
    fun `one main direction gets a section and the rest are other trains`() {
        val rows = List(6) { row("London Waterloo", "WOK", "CLJ", "WAT") } +
            listOf(row("Alton", "AON"), row("Portsmouth Harbour", "GLD", "PMH"), row("Heathrow", "HXX"))
        val g = RailGrouping.groups(rows)
        assertEquals(listOf("To London Waterloo", RailGrouping.OTHER), g.map { it.title })
        assertEquals(listOf(false, true), g.map { it.rest })
    }

    @Test
    fun `the rest is named for its place when it all goes to one`() {
        // St Pancras, Eurostar, 2026-12-18: three to Paris and one to Brussels read
        // "To Paris Nord" and "Other trains" for a train that plainly says where it goes.
        val eurostar = List(3) { to("Paris Nord") } + to("Lille Europe", "Brussels Midi")
        val g = RailGrouping.groups(eurostar)
        assertEquals(listOf("To Paris Nord", "To Brussels Midi"), g.map { it.title })
        assertEquals(listOf(false, true), g.map { it.rest }, "still the rest: no lead, not the last of a way")
        // Two places in it: Other trains.
        assertEquals(listOf("To Paris Nord", RailGrouping.OTHER), titles(List(4) { to("Paris Nord") } + to("Lille Europe", "Brussels Midi") + to("Marne la Vallee")))
        // A place a section names is never named twice: a train with no stops known,
        // by another route, is not "To London Paddington" beside "To London Paddington".
        val west = List(4) { to("Bond Street", "London Paddington", at = "A") }
        assertEquals(listOf("To London Paddington", RailGrouping.OTHER), titles(west + row("London Paddington via Slough")))
    }

    @Test
    fun `a junction with no clear pattern stays one list`() {
        val rows = listOf(
            row("London Waterloo", "WAT"), row("London Waterloo", "WAT"), row("Reigate", "RGT"),
            row("Guildford", "EPS"), row("Shepperton", "EPS"), row("London Victoria", "VIC"),
            row("London Victoria", "VIC"), row("Shepherds Bush", "SPB"),
        )
        assertEquals(listOf(null), RailGrouping.groups(rows).map { it.title })
    }

    @Test
    fun `a terminus whose big cluster has no honest name stays one list`() {
        val suburban = listOf("Hounslow", "Addlestone", "Dorking", "Strawberry Hill", "Teddington")
            .map { row(it, "CLJ", "VXH") }
        val rows = suburban + listOf(row("Alton", "WOK"), row("Portsmouth", "WOK"), row("Aldershot", "WOK"))
        assertEquals(listOf(null), RailGrouping.groups(rows).map { it.title })
    }

    @Test
    fun `short boards are never split`() {
        assertEquals(1, RailGrouping.groups(listOf(row("Oxford", "OXF"), row("London Marylebone", "MYB"))).size)
    }

    // ── A heading is true of every train under it (2026-12-17) ──────────────

    /** A train that ends at the last of [calls], as every real one does; [at] is its platform. */
    private fun to(vararg calls: String, at: String = "1", ends: List<String> = listOf(calls.last())) =
        row(ends.joinToString(" & "), *calls).copy(
            platform = at, ends = ends.map { RailEnd(it, it) }, stops = calls.map { RailStop(name = it, id = it, st = "18:30") },
        )

    private fun titles(rows: List<RailRow>) = RailGrouping.groups(rows).map { it.title }

    @Test
    fun `where the line forks both ends are named`() {
        // Farringdon, the Elizabeth line. Shenfield trains used to stand under "To Abbey Wood".
        val east = listOf(to("Whitechapel", "Canary Wharf", "Abbey Wood", at = "B"), to("Whitechapel", "Stratford", "Shenfield", at = "B"))
        val west = listOf(
            to("Bond Street", "London Paddington", at = "A"), to("Bond Street", "London Paddington", "Slough", "Reading", at = "A"),
            to("Bond Street", "London Paddington", "Hayes", "Heathrow Airport T4", at = "A"),
            to("Bond Street", "London Paddington", "Hayes", "Heathrow Airport T5", at = "A"),
            to("Bond Street", "London Paddington", "Slough", "Maidenhead", at = "A"),
        )
        val g = RailGrouping.groups(east + west + east)
        assertEquals(listOf("To Abbey Wood and Shenfield", "Towards London Paddington"), g.map { it.title })
        assertEquals(listOf(4, 5), g.map { it.rows.size })
    }

    @Test
    fun `a train that ends short or goes on makes it towards`() {
        val up = List(3) { to("High Wycombe", "London Marylebone") }
        val down = List(3) { to("Oxford Parkway", "Oxford") }
        assertEquals(listOf("To London Marylebone", "To Oxford"), titles(up + down))
        assertEquals(listOf("To Oxford", "Towards London Marylebone"), titles(up + to("High Wycombe") + down).sortedBy { it })
        // Most end at Three Bridges; the others go on to Brighton, which no train goes on from.
        val south = List(3) { to("Gatwick Airport", "Three Bridges") } + List(2) { to("Gatwick Airport", "Three Bridges", "Brighton") }
        val north = List(4) { to("Luton", "Bedford") }
        assertEquals(setOf("Towards Three Bridges", "To Bedford"), titles(south + north).toSet())
    }

    @Test
    fun `too many ends and no platform of its own is one list`() {
        val places = listOf("Hounslow", "Dorking", "Chessington", "Shepperton")
        val west = places.map { to("Clapham Junction", it, at = "2") }
        val east = List(4) { to("London Waterloo", at = "2") }
        assertEquals(listOf(null), titles(west + east), "the platforms do not tell the two ways apart")
        assertEquals(listOf("To London Waterloo", "Towards Clapham Junction").toSet(), titles(places.map { to("Clapham Junction", it, at = "4") } + east).toSet())
    }

    @Test
    fun `an airport is one place to go whichever terminal`() {
        // London Paddington, the Elizabeth line.
        val west = List(3) { to("Ealing Broadway", "Hayes", "Heathrow Airport T4", at = "B") } +
            to("Ealing Broadway", "Hayes", "Heathrow Airport T5", at = "B") + List(2) { to("Ealing Broadway", "Hayes", "Slough", "Reading", at = "12") }
        val east = List(3) { to("Bond Street", "Abbey Wood", at = "A") } + List(3) { to("Bond Street", "Shenfield", at = "A") }
        assertEquals(listOf("To Abbey Wood and Shenfield", "To Heathrow Airport and Reading"), titles(west + east))
        assertEquals(setOf("Heathrow Airport T4", "Heathrow Airport T5", "Reading"), RailGrouping.groups(west + east)[1].rows.map { it.destination }.toSet(), "a row keeps its terminal")
        assertEquals("Towards Heathrow Airport and Reading", titles(west + to("Ealing Broadway", "Hayes", at = "B") + east)[1])
    }

    @Test
    fun `six trains to three places are not cut into three`() {
        val ends = listOf("Corby", "Nottingham", "Sheffield")
        assertEquals(listOf(null), titles(ends.flatMap { e -> List(2) { to("$e Junction", e) } }))
        assertEquals(listOf("To Corby", "To Nottingham", "To Sheffield"), titles(ends.flatMap { e -> List(3) { to("$e Junction", e) } }))
    }

    @Test
    fun `a train that divides ends in both places`() {
        val rows = List(3) { to("Woking", "Basingstoke", "Salisbury", "Yeovil", ends = listOf("Salisbury", "Yeovil")) } + List(3) { to("London Waterloo") }
        assertEquals(listOf("To London Waterloo", "To Salisbury"), titles(rows))
    }

    @Test
    fun `sections stand in the order of their places however the trains fall`() {
        val a = List(3) { to("Oxford Parkway", "Oxford") }; val b = List(3) { to("High Wycombe", "London Marylebone") }
        assertEquals(titles(a + b), titles(b + a))
    }

    @Test
    fun `operator badges know the companies and never drop an unknown one`() {
        assertEquals("Thameslink", RailOperators.badge("tl", null)!!.name)
        assertEquals("XX", RailOperators.badge("XX", "New Railway")!!.code)
        assertNull(RailOperators.badge(" ", "x"))
        assertTrue(RailOperators.badge("ME", null)!!.darkText, "Merseyrail yellow takes dark text")
        assertEquals("CH", RailOperators.soleOperator(listOf(row("A", "X"), row("B", "Y")))!!.code)
        assertNull(RailOperators.soleOperator(listOf(row("A", "X"), row("B", "Y", op = "GW"))))
    }

    @Test
    fun `trains to show keeps only the picked companies, and nothing picked keeps all`() {
        val rows = listOf(row("Abbey Wood", op = "XR"), row("Luton", op = "TL"), row("Shenfield", op = "XR"), row("Brighton", op = null))
        assertEquals(listOf("Abbey Wood", "Shenfield"), RailOperators.picked(rows, listOf("xr")).map { it.destination })
        assertEquals(4, RailOperators.picked(rows, emptyList()).size)
        assertEquals(3, RailOperators.picked(rows, listOf("XR", "TL")).size)
    }
}
