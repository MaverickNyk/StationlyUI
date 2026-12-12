import com.stationly.app.ui.selection.BoardFilter
import com.stationly.app.ui.selection.RailSelection
import com.stationly.app.ui.util.RailCopy
import com.stationly.core.model.FilterMode
import com.stationly.core.model.RailStatus
import com.stationly.core.model.UserSelection
import com.stationly.core.model.sdui.SduiDropdownOption
import com.stationly.core.model.sdui.SduiRouteStop
import com.stationly.core.util.RailRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** National Rail Phase 5: the picker's rules and the board's words. No device. */
class RailUiTest {

    // ── Picker ──────────────────────────────────────────────────────────────

    @Test
    fun `chosen stations are stored as the allow-list, nothing chosen is all departures`() {
        val stored = RailSelection.store(BoardFilter(FilterMode.VIA, viaStops = listOf(
            SduiRouteStop("9100WOKING", "Woking"), SduiRouteStop("9100GUILDFD", "Guildford"), SduiRouteStop("9100WOKING", "Woking"))))
        assertEquals(FilterMode.VIA, stored.filterMode)
        assertEquals(listOf("9100WOKING", "9100GUILDFD"), stored.ids)
        assertEquals(listOf("Woking", "Guildford"), stored.names)
        assertEquals(FilterMode.ALL, RailSelection.store(BoardFilter()).filterMode)
        assertEquals(FilterMode.ALL, RailSelection.store(BoardFilter(FilterMode.VIA)).filterMode, "VIA with no stops narrows nothing")
    }

    @Test
    fun `also here names only the TfL modes people pick between`() {
        assertEquals("Also here: Elizabeth line, Tube", RailSelection.alsoHere(listOf("elizabeth-line", "tube", "bus")))
        assertNull(RailSelection.alsoHere(emptyList()))
        assertNull(RailSelection.alsoHere(null))
    }

    @Test
    fun `tfl only card offers that board`() {
        assertEquals("Only Elizabeth line trains call here. You will get better times from the Elizabeth line board.",
            RailSelection.tflOnlyNote("elizabeth-line"))
        assertEquals("Add as an Overground board", RailSelection.tflOnlyAction("overground"))
    }

    @Test
    fun `destination search drops the board's own station and repeats`() {
        val results = listOf(
            SduiDropdownOption(id = "9100WATRLMN", label = "London Waterloo", crs = "WAT"),
            SduiDropdownOption(id = "9100WATRLOO", label = "Waterloo East member", crs = "WAT"),
            SduiDropdownOption(id = "9100WOKING", label = "Woking", crs = "WOK"),
            SduiDropdownOption(id = "9100WOKING", label = "Woking", crs = "WOK"),
        )
        assertEquals(listOf("9100WOKING"), RailSelection.destinationResults(results, "9100WATRLMN", "WAT").map { it.id })
    }

    @Test
    fun `search text is encoded for the query string`() {
        assertEquals("King%27s%20Cross", RailSelection.urlEncode("King's Cross"))
        assertEquals("St%20Albans%20%26%20Co", RailSelection.urlEncode("St Albans & Co"))
        assertEquals("Wat~-._", RailSelection.urlEncode("Wat~-._"))
    }

    @Test
    fun `backend rail shapes decode into the picker's model`() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }
        // Exactly what stationly-backend NationalRailSelection.toOption / route serve.
        val station = json.decodeFromString<SduiDropdownOption>("""{"id":"9100PADTON","label":"London Paddington",
            "secondaryLabel":"PAD · 0.3 mi","iconUrl":null,"tags":["#1D3E89"],"crs":"PAD",
            "alsoHere":["elizabeth-line","tube"],"tflOnly":null}""")
        assertEquals("PAD", station.crs)
        assertEquals("Also here: Elizabeth line, Tube", RailSelection.alsoHere(station.alsoHere))
        assertNull(station.tflOnly)
        val twin = json.decodeFromString<SduiDropdownOption>("""{"id":"9100ABWDXR","label":"Abbey Wood",
            "secondaryLabel":"ABW","iconUrl":null,"tags":[],"crs":"ABW","alsoHere":[],"tflOnly":"elizabeth-line"}""")
        assertEquals("elizabeth-line", twin.tflOnly)
        val direction = json.decodeFromString<SduiDropdownOption>("""{"id":"all","label":"All departures",
            "directionName":"All departures","towards":null,"secondaryLabel":"",
            "destinations":[{"id":"9100RDNGSTN","label":"Reading","name":"Reading","upcomingStations":[],"upcomingStops":[]}],
            "patterns":[],"upcomingStations":[],"upcomingStops":[],"originStationId":"9100PADTON","railCallingPointSearch":true}""")
        assertEquals(listOf("Reading"), direction.destinations?.map { it.label })
        assertEquals(true, direction.railCallingPointSearch)
    }

    @Test
    fun `rail boards stay out of surfaces that cannot draw them`() {
        val tube = sel(FilterMode.ALL, emptyList()).copy(mode = "tube", line = "piccadilly", station = "940GZZLUASL")
        val rail = sel(FilterMode.ALL, emptyList())
        assertEquals(listOf(tube), com.stationly.app.ui.dream.dreamSelections(listOf(rail, tube)), "the screensaver draws countdowns only")
        assertTrue(com.stationly.app.navigation.widgetCanShow("tube"))
        assertEquals(com.stationly.app.platform.railWidgetSupported, com.stationly.app.navigation.widgetCanShow("national-rail"),
            "rail only where the widget can draw it")
    }

    // ── Board words ─────────────────────────────────────────────────────────

    private fun sel(mode: FilterMode, names: List<String>) = UserSelection(
        mode = "national-rail", line = "national-rail", station = "9100WATRLMN", stationName = "London Waterloo",
        direction = "all", destinations = names, destinationIds = names, filterMode = mode,
        viaStationIds = names, viaStationNames = names,
    )

    @Test
    fun `board subtitle says what the board answers`() {
        assertEquals("All departures", RailCopy.boardSubtitle(sel(FilterMode.ALL, emptyList())))
        assertEquals("Calling at Woking", RailCopy.boardSubtitle(sel(FilterMode.VIA, listOf("Woking"))))
        assertEquals("Calling at Woking or Guildford", RailCopy.boardSubtitle(sel(FilterMode.VIA, listOf("Woking", "Guildford"))))
        assertEquals("Calling at Woking, Guildford or 1 more", RailCopy.boardSubtitle(sel(FilterMode.VIA, listOf("Woking", "Guildford", "Surbiton"))))
        assertEquals("No trains calling at Woking soon. Showing every train.", RailCopy.failOpenNote(sel(FilterMode.VIA, listOf("Woking"))))
    }

    private fun row(status: RailStatus, stale: Boolean = false, platform: String = "", expected: String? = null, bus: Boolean = false) = RailRow(
        key = "k", scheduledMs = 1_000_000L, scheduled = "07:50", destination = "Guildford", platform = platform,
        status = status, statusLabel = "", statusStale = stale, expected = expected, uncertain = false, reason = null,
        operator = "South Western Railway", operatorCode = "SW", coaches = 8, isBus = bus, isFerry = false,
        lineHint = null, circular = false, departsInMin = null, callsAt = emptyList(), matchesFilter = true,
    )

    @Test
    fun `train sheet words`() {
        assertEquals("Expected 07:58, 8 min late", RailCopy.statusLine(row(RailStatus.EXPECTED, expected = "07:58"), 1_000_000L + 8 * 60_000L))
        assertEquals("Running late, no time yet", RailCopy.statusLine(row(RailStatus.DELAYED), null))
        assertEquals("Cancelled", RailCopy.statusLine(row(RailStatus.CANCELLED, stale = true), null), "cancelled survives stale data")
        assertEquals("", RailCopy.statusLine(row(RailStatus.ON_TIME, stale = true), null), "stale claims nothing")
        assertEquals("Not announced yet", RailCopy.platformLine(row(RailStatus.ON_TIME)))
        assertEquals("Platform 9", RailCopy.platformLine(row(RailStatus.ON_TIME, platform = "9")))
        assertEquals("Replacement bus", RailCopy.platformLine(row(RailStatus.ON_TIME, bus = true)))
        assertEquals("-", RailCopy.platformColumn(row(RailStatus.ON_TIME)))
        assertEquals("South Western Railway · 8 coaches", RailCopy.operatorLine(row(RailStatus.ON_TIME)))
        assertEquals("Elizabeth line", RailCopy.lineHintLabel("elizabeth-line"))
        assertNull(RailCopy.lineHintLabel(null))
    }

    @Test
    fun `no copy uses a dash as punctuation`() {
        val all = listOf(
            RailCopy.STALE_NOTE, RailSelection.tflOnlyNote("elizabeth-line"),
            RailCopy.failOpenNote(sel(FilterMode.VIA, listOf("Woking"))),
        )
        assertTrue(all.none { it.contains('—') || it.contains('–') || it.contains(" - ") })
        assertFalse(RailCopy.statusLine(row(RailStatus.NO_REPORT), null).isBlank())
    }
}
