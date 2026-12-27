import com.stationly.app.ui.selection.BoardFilter
import com.stationly.app.ui.selection.RailSelection
import com.stationly.app.ui.util.RailCopy
import com.stationly.app.ui.util.RouteFold
import com.stationly.core.config.FeatureFlags
import com.stationly.core.model.FilterMode
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.RailInfo
import com.stationly.core.repository.RailStation
import com.stationly.core.model.RailStatus
import com.stationly.core.model.UserSelection
import com.stationly.core.model.sdui.SduiDropdownOption
import com.stationly.core.model.sdui.SduiRouteStop
import com.stationly.core.util.RailGroup
import com.stationly.core.util.RailOperatorBadge
import com.stationly.core.util.RailOperators
import com.stationly.core.util.RailQuiet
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
    fun `a rail station goes on the widget and the screensaver like any other`() {
        val tube = sel(FilterMode.ALL, emptyList()).copy(mode = "tube", line = "piccadilly", station = "940GZZLUASL")
        val rail = sel(FilterMode.ALL, emptyList())
        val options = com.stationly.app.ui.dream.dreamStationOptions(listOf(rail, tube))
        assertEquals(listOf(rail.groupingId, tube.groupingId), options.map { it.stationId })
        assertTrue(com.stationly.app.navigation.widgetCanShow("tube"))
        assertTrue(com.stationly.app.navigation.widgetCanShow("national-rail"))
    }

    @Test
    fun `the strip reads a train like a station announcement`() {
        val r = com.stationly.core.util.RailRow(
            key = "a", scheduledMs = 0, scheduled = "18:08", destination = "London Marylebone", platform = "2",
            status = RailStatus.EXPECTED, statusLabel = "Exp 18:14", statusStale = false, expected = "18:14", uncertain = false,
            reason = "Signalling problem", operator = "Chiltern Railways", operatorCode = "CH", coaches = 8, isBus = false,
            isFerry = false, lineHint = null, circular = false, departsInMin = 6, callsAt = emptyList(), matchesFilter = true,
        )
        // No coaches on a board, though the train has 8: its sheet says so (owner, 2026-12-22).
        assertEquals("The 18:08 Chiltern Railways service to London Marylebone. Expected at 18:14. Signalling problem. " +
            "Platform 2.", RailCopy.announcement(r))
        assertEquals("The 18:08 Chiltern Railways service to London Marylebone. This train has been cancelled.",
            RailCopy.announcement(r.copy(status = RailStatus.CANCELLED, reason = null)))
        assertFalse(RailCopy.announcement(r).contains('\u2014') || RailCopy.announcement(r).contains('\u2013'))
    }

    // ── Board words ─────────────────────────────────────────────────────────

    @Test
    fun `a paused station shows no trains and says so, in served words when served`() {
        val now = 1_766_140_000_000L
        val train = PredictionDisplay(
            destination = "Brighton", platform = "A", eta = "5 min", isDue = false, targetEpochMs = now + 300_000,
            rail = RailInfo(stdMs = now + 300_000, status = "ON_TIME", operatorCode = "TL", serviceId = "TL-1"),
        )
        val live = RailStation(listOf(train), emptyList(), listOf("Lifts out"), syncedAtMs = now)
        assertEquals(1, live.allRows(now).size)
        assertNull(RailCopy.empty(live, now, emptyMap()))

        val paused = live.copy(paused = true)
        assertTrue(paused.allRows(now).isEmpty(), "no train however recently stored")
        val words = RailCopy.empty(paused, now, emptyMap())?.message
        assertEquals(RailCopy.PAUSED, words?.title)
        assertEquals(listOf(RailCopy.PAUSED_DETAIL), words?.detailLines)
        assertTrue(listOf(RailCopy.PAUSED, RailCopy.PAUSED_DETAIL, RailCopy.PAUSED_FOOTER).all { it.length <= 30 }, "widget budget")
        assertTrue(listOf(RailCopy.PAUSED, RailCopy.PAUSED_DETAIL).none { '\u2013' in it || '\u2014' in it }, "no dashes")
        val served = RailCopy.empty(paused, now, mapOf("board.rail.paused" to "Trains are resting", "board.rail.paused_detail" to " "))?.message
        assertEquals("Trains are resting", served?.title)
        assertEquals(listOf(RailCopy.PAUSED_DETAIL), served?.detailLines, "a blank served word falls back")
        // Never mistaken for "connecting" or "no trains", even never synced.
        assertEquals(RailCopy.PAUSED, RailCopy.empty(paused.copy(syncedAtMs = null), now, emptyMap())?.message?.title)
    }

    @Test
    fun `the paused flag follows the backend's switch, and fails closed`() {
        FeatureFlags.resetForTest()
        try {
            assertTrue(RailStation.isPaused(), "never heard: paused")
            FeatureFlags.refresh(mapOf("flag.nationalRail.enabled" to "true"))
            assertFalse(RailStation.isPaused())
            FeatureFlags.refresh(mapOf("flag.nationalRail.enabled" to "false"))
            assertTrue(RailStation.isPaused())
            assertEquals("nationalRail.enabled", FeatureFlags.NATIONAL_RAIL)
        } finally { FeatureFlags.resetForTest() }
    }

    @Test
    fun `the NRE credit rides the strip with the data, alone when nothing else is said`() {
        assertEquals(RailCopy.CREDIT, RailCopy.strip(emptyList(), emptyList(), stale = false, credit = true).text)
        val said = RailCopy.strip(emptyList(), listOf("Lifts out"), stale = false, credit = true)
        assertEquals("Lifts out  ·  ${RailCopy.CREDIT}", said.text)
        assertTrue(said.warns, "a message still warns")
        assertEquals("", RailCopy.strip(emptyList(), emptyList(), stale = false).text, "no data, no credit")
        assertTrue(RailCopy.withCredit("x").endsWith(RailCopy.CREDIT))
    }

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
        assertTrue(RailCopy.failOpenNotes(sel(FilterMode.VIA, listOf("Woking"))).all { "calling at Woking" in it }, "never cut, however narrow the phone")
    }

    @Test
    fun `the settings going-to row names the places alone`() {
        assertEquals("Anywhere", RailCopy.goingTo(sel(FilterMode.ALL, emptyList())))
        assertEquals("Anywhere", RailCopy.goingTo(sel(FilterMode.VIA, emptyList())), "nothing chosen")
        assertEquals("Luton", RailCopy.goingTo(sel(FilterMode.VIA, listOf("Luton"))))
        assertEquals("Marylebone or Oxford", RailCopy.goingTo(sel(FilterMode.VIA, listOf("London Marylebone", "Oxford"))), "each its shortest name")
        assertEquals("Woking or 2 more", RailCopy.goingTo(sel(FilterMode.VIA, listOf("Woking", "Guildford", "Surbiton"))))
        assertEquals("Ends at Brighton", RailCopy.goingTo(sel(FilterMode.DESTINATIONS, listOf("Brighton"))))
        assertEquals("Fin Brighton", RailCopy.goingTo(sel(FilterMode.DESTINATIONS, listOf("Brighton")), endsAt = "Fin {places}"), "served words")
        assertEquals("Everywhere", RailCopy.goingTo(sel(FilterMode.ALL, emptyList()), anywhere = "Everywhere"), "served words")
    }

    @Test
    fun `a header too long for its line says it shorter before it is cut off`() {
        val three = sel(FilterMode.VIA, listOf("London Marylebone", "Oxford", "High Wycombe"))
        assertEquals(
            listOf(
                "Calling at London Marylebone, Oxford or 1 more",
                "Calling at Marylebone, Oxford or 1 more",
                "Calling at Marylebone or 2 more",
            ),
            RailCopy.headerWordVariants(three, emptyList(), null, drawn = false),
        )
        // One place: only its shorter name to fall back to, then nothing new.
        assertEquals(
            listOf("Calling at Clapham Junction", "Calling at Clapham Jn"),
            RailCopy.headerWordVariants(sel(FilterMode.VIA, listOf("Clapham Junction")), emptyList(), null, drawn = false),
        )
        // Every train: one way to say it.
        assertEquals(listOf("All departures"), RailCopy.headerWordVariants(sel(FilterMode.ALL, emptyList()), emptyList(), null, drawn = false))
        // Shut, the card keeps its stamp: the places go first.
        assertEquals(
            listOf(
                "Calling at London Marylebone, Oxford or 1 more \u00b7 as of 12:00",
                "Calling at Marylebone, Oxford or 1 more \u00b7 as of 12:00",
                "Calling at Marylebone or 2 more \u00b7 as of 12:00",
                "as of 12:00",
            ),
            RailCopy.headerWordVariants(three, emptyList(), null, drawn = false, stamp = "as of 12:00"),
        )
        // The fullest is always what the header said before.
        assertEquals(RailCopy.headerWords(three, emptyList(), null, false), RailCopy.headerWordVariants(three, emptyList(), null, false).first())
    }

    @Test
    fun `the header names one company once`() {
        val all = sel(FilterMode.ALL, emptyList()); val reading = sel(FilterMode.VIA, listOf("Reading"))
        val xr = RailOperators.badge("XR", null)!!
        fun words(s: UserSelection, picked: List<String>, sole: RailOperatorBadge?, drawn: Boolean) =
            RailCopy.headerWords(s, picked, RailCopy.headerCompany(picked, sole), drawn)
        // Every company, and several run here; then one runs every train.
        assertEquals("All departures", words(all, emptyList(), null, false))
        assertEquals("Elizabeth line", words(all, emptyList(), xr, false))
        assertEquals("", words(all, emptyList(), xr, true), "its logo says it")
        assertEquals("Calling at Reading", words(reading, emptyList(), xr, true))
        // Set to one company: named once, with or without a train of it on the board.
        assertEquals("Elizabeth line only", words(all, listOf("XR"), xr, false))
        assertEquals("only", words(all, listOf("XR"), xr, true))
        assertEquals("Elizabeth line only \u00b7 Calling at Reading", words(reading, listOf("XR"), null, false))
        assertEquals("XR", RailCopy.headerCompany(listOf("XR"), null)!!.code)
        // Set to two, one of them running: the words list both, and no logo stands for them.
        assertNull(RailCopy.headerCompany(listOf("XR", "TL"), xr))
        assertEquals("Elizabeth line and Thameslink only", words(all, listOf("XR", "TL"), xr, true))
        assertEquals("Only Elizabeth line, Thameslink and 1 more", words(all, listOf("XR", "TL", "SE"), null, false))
        // Less room: shorter, never cut mid-name (iPhone, 2026-12-25).
        assertEquals("Only Elizabeth line and 2 more", RailCopy.pickedLabel(listOf("XR", "TL", "SE"), shorter = 1))
        assertEquals("Only 3 operators", RailCopy.pickedLabel(listOf("XR", "TL", "SE"), shorter = 2))
        assertEquals("Elizabeth line only", RailCopy.pickedLabel(listOf("XR"), shorter = 2), "one name is already short")
        val variants = RailCopy.headerWordVariants(all, listOf("XR", "TL", "SE"), null, false)
        assertEquals(listOf("Only Elizabeth line, Thameslink and 1 more", "Only Elizabeth line and 2 more", "Only 3 operators"), variants)
    }

    @Test
    fun `a collapsed card gives the next train each way, or when the wait ends`() {
        fun train(inMin: Int, to: String) = row(RailStatus.ON_TIME).copy(
            key = to, destination = to, scheduledMs = inMin * 60_000L, scheduled = if (inMin < 60) "00:$inMin" else "05:0$inMin".take(5), statusLabel = "On time",
        )
        val quiet = RailQuiet(nowMs = 0L)
        val soon = listOf(RailGroup("To Oxford", listOf(train(12, "Oxford"))), RailGroup("To London Marylebone", listOf(train(24, "London Marylebone"))))
        assertEquals("00:12 Oxford \u00b7 00:24 London Marylebone", RailCopy.collapsedLine(soon, quiet))
        assertEquals("00:12  Oxford  On time", RailCopy.collapsedLine(soon.take(1), quiet))
        val night = listOf(RailGroup(null, listOf(train(200, "Oxford"))))
        assertEquals("No trains until 05:02", RailCopy.collapsedLine(night, quiet))
        assertNull(RailCopy.collapsedLine(emptyList(), quiet))
    }

    private fun row(status: RailStatus, stale: Boolean = false, platform: String = "", expected: String? = null, bus: Boolean = false) = RailRow(
        key = "k", scheduledMs = 1_000_000L, scheduled = "07:50", destination = "Guildford", platform = platform,
        status = status, statusLabel = "", statusStale = stale, expected = expected, uncertain = false, reason = null,
        operator = "South Western Railway", operatorCode = "SW", coaches = 8, isBus = bus, isFerry = false,
        lineHint = null, circular = false, departsInMin = null, callsAt = emptyList(), matchesFilter = true,
    )

    @Test
    fun `a closed card shows the next train each way, else the next three`() {
        fun at(key: String, min: Int, status: RailStatus = RailStatus.ON_TIME) =
            row(status).copy(key = key, scheduledMs = min * 60_000L)
        val one = listOf(com.stationly.core.util.RailGroup(null, listOf(at("a", 1), at("b", 2), at("c", 3), at("d", 4))))
        assertEquals(listOf("a", "b", "c"), RailCopy.collapsedRows(one).map { it.key })
        val ways = listOf(
            com.stationly.core.util.RailGroup("To London Marylebone", listOf(at("m1", 21, RailStatus.CANCELLED), at("m2", 30))),
            com.stationly.core.util.RailGroup("To Oxford", listOf(at("o1", 19), at("o2", 40))),
            com.stationly.core.util.RailGroup("Other trains", listOf(at("x", 5)), rest = true),
        )
        assertEquals(listOf("o1", "m2"), RailCopy.collapsedRows(ways).map { it.key }, "soonest first, a cancelled train is not the next")
        assertEquals(emptyList(), RailCopy.collapsedRows(emptyList()))
    }

    @Test
    fun `a row as a screen reader says it`() {
        assertEquals("07:50 to Guildford, South Western Railway, platform 9, on time",
            RailCopy.spoken(row(RailStatus.ON_TIME, platform = "9").copy(statusLabel = "On time"), "South Western Railway"))
        assertEquals("07:50 to Guildford, South Western Railway, expected 07:58",
            RailCopy.spoken(row(RailStatus.EXPECTED, expected = "07:58").copy(statusLabel = "Exp 07:58"), "South Western Railway"))
        assertEquals("07:50 to Guildford, replacement bus, cancelled",
            RailCopy.spoken(row(RailStatus.CANCELLED, bus = true).copy(statusLabel = "Cancelled"), null))
        assertEquals("07:50 to Guildford", RailCopy.spoken(row(RailStatus.ON_TIME, stale = true), null), "stale data claims no status")
        assertEquals("07:50 to Sutton (London) via Wimbledon, platform 3, due",
            RailCopy.spoken(row(RailStatus.ON_TIME, platform = "3").copy(destination = "Sutton (London) via Wimbledon", statusLabel = "Due"), null))
    }

    @Test
    fun `train sheet words`() {
        assertEquals("Expected 07:58, 8 min late", RailCopy.statusLine(row(RailStatus.EXPECTED, expected = "07:58"), 1_000_000L + 8 * 60_000L))
        assertEquals("Delayed, no new time yet", RailCopy.statusLine(row(RailStatus.DELAYED), null))
        assertEquals("Cancelled", RailCopy.statusLine(row(RailStatus.CANCELLED, stale = true), null), "cancelled survives stale data")
        assertEquals("", RailCopy.statusLine(row(RailStatus.ON_TIME, stale = true), null), "stale claims nothing")
        assertEquals("Platform not announced yet", RailCopy.platformLine(row(RailStatus.ON_TIME)))
        assertEquals("Platform 9", RailCopy.platformLine(row(RailStatus.ON_TIME, platform = "9")))
        assertEquals("Replacement bus", RailCopy.platformLine(row(RailStatus.ON_TIME, bus = true)))
        assertEquals("", RailCopy.platformColumn(row(RailStatus.ON_TIME)), "blank until announced, as on the station's own board")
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

    // ── Train sheet ─────────────────────────────────────────────────────────

    @Test
    fun `a short route shows every stop`() {
        val plan = RouteFold.plan(7) { false }
        assertEquals((0 until 7).map { RouteFold.Part.Shown(it) }, plan)
        assertEquals(emptyList(), RouteFold.plan(0) { false })
    }

    @Test
    fun `a long route folds its middle but never the ends, the next stop or a kept one`() {
        // 12 stops: here, the next, a kept one at 6, the last.
        val plan = RouteFold.plan(12) { it == 6 }
        assertEquals(
            listOf(
                RouteFold.Part.Shown(0), RouteFold.Part.Shown(1),
                RouteFold.Part.Folded(2, 4),
                RouteFold.Part.Shown(6),
                RouteFold.Part.Folded(7, 4),
                RouteFold.Part.Shown(11),
            ),
            plan,
        )
        // Every stop is accounted for exactly once.
        val covered = plan.sumOf { if (it is RouteFold.Part.Folded) it.count else 1 }
        assertEquals(12, covered)
    }

    @Test
    fun `one hidden stop is shown, not folded into 1 more stop`() {
        // 8 stops, kept at 3 and 5: 2 and 4 and 6 are lone gaps.
        val plan = RouteFold.plan(8) { it == 3 || it == 5 }
        assertTrue(plan.none { it is RouteFold.Part.Folded }, "lone gaps show: $plan")
        assertEquals(8, plan.size)
    }

    @Test
    fun `the credit names National Rail Enquiries in the words its guidelines use`() {
        assertEquals("Powered by National Rail Enquiries", RailCopy.CREDIT)
    }
}
