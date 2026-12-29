package rail

import com.stationly.core.util.RailNearbyPlaces
import com.stationly.core.util.RailNearbyPlaces.Found
import com.stationly.core.util.RailNearbyPlaces.Near
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The home banner's nearby stations, found on the phone (UX and product review, 2026-12-26). */
class RailNearbyPlacesTest {
    private val index = """
        {"v":1,"count":5,"stations":[
          ["9100WATRLMN","London Waterloo","WAT",51.50322,-0.11328],
          ["9100CHRX","London Charing Cross","CHX",51.50799,-0.12470],
          ["9100KNGX","London Kings Cross","KGX",51.53088,-0.12293],
          ["9100BRGHTN","Brighton","BTN",50.82883,-0.14113],
          ["9100BAD","Bad Row",123],
          ["9100EDINBUR","Edinburgh","EDB",55.95234,-3.18826]
        ]}
    """.trimIndent()

    @Test fun `parses the index and skips a broken row`() {
        val places = RailNearbyPlaces.parse(index)
        assertEquals(5, places.size)
        assertEquals("London Waterloo", places.first().name)
        assertTrue(RailNearbyPlaces.parse("not json").isEmpty())
        assertTrue(RailNearbyPlaces.parse("{\"v\":1}").isEmpty())
    }

    @Test fun `nearest first, within 30 miles only`() {
        // Westminster Bridge: Waterloo and Charing Cross a few hundred metres off,
        // King's Cross further, Brighton and Edinburgh past 30 miles.
        val near = RailNearbyPlaces.nearest(RailNearbyPlaces.parse(index), 51.5008, -0.1218)
        assertEquals(listOf("9100WATRLMN", "9100CHRX", "9100KNGX"), near.map { it.id })
        assertTrue(near.zipWithNext().all { (a, b) -> a.metres <= b.metres })
        assertEquals(2, RailNearbyPlaces.nearest(RailNearbyPlaces.parse(index), 51.5008, -0.1218, keep = 2).size)
    }

    @Test fun `only fresh, and never a station already saved`() {
        val day = 24 * 60 * 60 * 1000L
        val found = Found(atMs = 1_000L, stations = listOf(Near("A", "A", "AAA", 100.0), Near("B", "B", "BBB", 900.0)))
        assertEquals(listOf("B"), RailNearbyPlaces.usable(found, saved = setOf("A"), nowMs = 1_000L + day).map { it.id })
        assertTrue(RailNearbyPlaces.usable(found, emptySet(), nowMs = 2_000L + day).isEmpty(), "older than a day")
        assertTrue(RailNearbyPlaces.usable(found, emptySet(), nowMs = 0L).isEmpty(), "a clock moved back")
        assertTrue(RailNearbyPlaces.usable(null, emptySet(), nowMs = 0L).isEmpty())
    }

    @Test fun `distances read as the setup's`() {
        assertEquals("80m", RailNearbyPlaces.distanceText(80.0))
        assertEquals("0.4 mi", RailNearbyPlaces.distanceText(644.0))
        assertEquals("1.0 mi", RailNearbyPlaces.distanceText(1609.34))
        assertEquals("12 mi", RailNearbyPlaces.distanceText(19_312.0))
        assertEquals("80 metres", RailNearbyPlaces.distanceSpoken(80.0))
        assertEquals("1 mile", RailNearbyPlaces.distanceSpoken(1609.34))
        assertEquals("0.4 miles", RailNearbyPlaces.distanceSpoken(644.0))
    }

    @Test fun `kept between visits`() {
        val found = Found(atMs = 1_797_000_000_000L, stations = listOf(Near("9100WATRLMN", "London Waterloo", "WAT", 412.6)))
        val back = RailNearbyPlaces.decode(RailNearbyPlaces.encode(found))!!
        assertEquals(found.atMs, back.atMs)
        assertEquals("London Waterloo", back.stations.single().name)
        assertEquals(413.0, back.stations.single().metres)
        assertNull(RailNearbyPlaces.decode("[]"))
        assertNull(RailNearbyPlaces.decode("garbage"))
        assertNull(RailNearbyPlaces.decode(null))
    }

    @Test fun `one odd cell skips its row only, and JSON null is never the word null`() {
        // PR #126 review: an object or array cell threw and lost the whole list.
        val odd = """
            {"stations":[
              ["9100WATRLMN","London Waterloo","WAT",51.50322,-0.11328],
              [{"x":1},"Object id","OBJ",51.5,-0.1],
              ["9100NULL",null,"NUL",51.5,-0.1],
              ["9100CHRX","London Charing Cross",null,51.50799,-0.12470]
            ]}
        """.trimIndent()
        val places = RailNearbyPlaces.parse(odd)
        assertEquals(listOf("London Waterloo", "London Charing Cross"), places.map { it.name })
        assertEquals("", places.last().crs)
        val kept = RailNearbyPlaces.decode("""[1797000000000,["9100WATRLMN","London Waterloo","WAT",412],[[1],"x","y",5],["9100CHRX",null,"CHX",900]]""")!!
        assertEquals(listOf("London Waterloo"), kept.stations.map { it.name })
    }

    // ── "National Rail at Paddington" (owner, 2026-12-26) ──────────────────

    private val paired = """
        {"v":1,"count":3,"stations":[
          ["9100PADTON","London Paddington","PAD",51.516,-0.1762,["910GPADTLL","910GPADTON","940GZZLUPAC","940GZZLUPAH"]],
          ["9100FRNDNLT","Farringdon","ZFD",51.52031,-0.10524,["910GFRNDXR","940GZZLUFCN"]],
          ["9100BCSTRVG","Bicester Village","BIT",51.8930,-1.1490],
          ["9100ODD","Odd Row","ODD",51.5,-0.1,"not a list"]
        ]}
    """.trimIndent()

    private fun board(name: String, vararg ids: String) = RailNearbyPlaces.Saved(ids.toList(), name)

    @Test fun `the index's sixth cell gives each station's TfL stops and older rows have none`() {
        val places = RailNearbyPlaces.parse(paired)
        assertEquals(4, places.size)
        assertEquals(listOf("910GPADTLL", "910GPADTON", "940GZZLUPAC", "940GZZLUPAH"), places.first { it.id == "9100PADTON" }.tflIds)
        assertTrue(places.first { it.id == "9100BCSTRVG" }.tflIds.isEmpty())
        assertTrue(places.first { it.id == "9100ODD" }.tflIds.isEmpty(), "a bad sixth cell is no TfL stops, never a lost station")
        assertTrue(RailNearbyPlaces.parse(index).all { it.tflIds.isEmpty() }, "an index from before still reads")
    }

    @Test fun `a saved Tube board finds its National Rail station, first board first`() {
        val places = RailNearbyPlaces.parse(paired)
        val twin = RailNearbyPlaces.twinOf(
            places,
            listOf(board("Bank", "940GZZDLBNK"), RailNearbyPlaces.Saved(listOf("940GZZLUPAC"), "Paddington Underground Station", key = "940GZZLUPAC"), board("Farringdon", "940GZZLUFCN")),
            railSaved = emptySet(),
        )
        assertEquals("Paddington", twin?.savedName, "as people say it")
        assertEquals("9100PADTON", twin?.railId)
        assertEquals("London Paddington", twin?.railName)
        assertEquals("PAD", twin?.crs)
        assertEquals("940GZZLUPAC", twin?.savedKey, "the board it sits beside")
        // Saved under its hub or (older boards) its stop: either id finds it.
        assertEquals("9100FRNDNLT", RailNearbyPlaces.twinOf(places, listOf(board("Farringdon", "HUBZFD", "910GFRNDXR")), emptySet())?.railId)
    }

    @Test fun `no twin for a station already saved as a train station, or none at all`() {
        val places = RailNearbyPlaces.parse(paired)
        val boards = listOf(board("Paddington", "940GZZLUPAC"), board("Farringdon", "940GZZLUFCN"))
        assertEquals("9100FRNDNLT", RailNearbyPlaces.twinOf(places, boards, railSaved = setOf("9100PADTON"))?.railId, "the next board instead")
        assertNull(RailNearbyPlaces.twinOf(places, boards, railSaved = setOf("9100PADTON", "9100FRNDNLT")))
        assertNull(RailNearbyPlaces.twinOf(places, listOf(board("Bank", "940GZZDLBNK")), emptySet()), "Bank has no National Rail")
        assertNull(RailNearbyPlaces.twinOf(RailNearbyPlaces.parse(index), boards, emptySet()), "an index without pairs")
        assertNull(RailNearbyPlaces.twinOf(places, emptyList(), emptySet()))
    }

    @Test fun `the name people say`() {
        assertEquals("Paddington", RailNearbyPlaces.spokenName("Paddington (H&C Line)-Underground"))
        assertEquals("King's Cross St. Pancras", RailNearbyPlaces.spokenName("King's Cross St. Pancras Underground Station"))
        assertEquals("Woolwich Arsenal", RailNearbyPlaces.spokenName("Woolwich Arsenal DLR Station"))
        assertEquals("Wimbledon", RailNearbyPlaces.spokenName("Wimbledon Tram Stop"))
        assertEquals("Edgware Road", RailNearbyPlaces.spokenName("Edgware Road (Circle Line) Underground Station"))
        assertEquals("Kensington (Olympia)", RailNearbyPlaces.spokenName("Kensington (Olympia) Rail Station"), "a bracket that is part of the name stays")
        assertEquals("Farringdon", RailNearbyPlaces.spokenName("Farringdon"))
    }

    @Test fun `every saved board gets its own station, each offered once, near ones by their own name`() {
        val places = RailNearbyPlaces.parse("""
            {"v":1,"count":3,"stations":[
              ["9100PADTON","London Paddington","PAD",51.516,-0.1762,["940GZZLUPAC"]],
              ["9100CANONST","London Cannon Street","CST",51.5113,-0.0904,["940GZZDLBNK"]],
              ["9100FRNDNLT","Farringdon","ZFD",51.52031,-0.10524,["940GZZLUFCN","940GZZLUBBN"]]
            ]}
        """.trimIndent())
        val boards = listOf(
            RailNearbyPlaces.Saved(listOf("940GZZDLBNK"), "Bank DLR Station", key = "bank"),
            RailNearbyPlaces.Saved(listOf("940GZZLUPAC"), "Paddington Underground Station", key = "pad"),
            RailNearbyPlaces.Saved(listOf("940GZZLUFCN"), "Farringdon Underground Station", key = "zfd"),
            RailNearbyPlaces.Saved(listOf("940GZZLUBBN"), "Barbican Underground Station", key = "bbn"),
        )
        val twins = RailNearbyPlaces.twinsOf(places, boards, railSaved = setOf("9100PADTON"))
        assertEquals(listOf("bank", "zfd"), twins.map { it.savedKey }, "home's order; Paddington saved already; Farringdon once, by its first board")
        assertEquals("London Cannon Street", twins[0].savedName, "a different place nearby goes by its own name")
        assertEquals("Farringdon", twins[1].savedName)
        assertEquals(twins.first(), RailNearbyPlaces.twinOf(places, boards, setOf("9100PADTON")))
        val banking = RailNearbyPlaces.parse("""{"v":1,"stations":[["9100BNK","Banking Junction","BNJ",51.5,-0.1,["940GZZDLBNK"]]]}""")
        assertEquals("Banking Junction", RailNearbyPlaces.twinsOf(banking, boards.take(1), emptySet()).single().savedName, "whole words: Bank is not Banking")
    }
}
