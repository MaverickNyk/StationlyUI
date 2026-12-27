package com.stationly.core.rail

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.stationly.core.config.BoardPolicy
import com.stationly.core.model.DirectionPredictions
import com.stationly.core.model.FilterMode
import com.stationly.core.model.LineData
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.PredictionItem
import com.stationly.core.model.PredictionsPayload
import com.stationly.core.model.RailDestination
import com.stationly.core.model.RailInfo
import com.stationly.core.model.RailStop
import com.stationly.core.model.RailMode
import com.stationly.core.model.RailStatus
import com.stationly.core.model.StationMessage
import com.stationly.core.model.UserSelection
import com.stationly.core.repository.SqlStorage
import com.stationly.core.service.NetworkModule
import com.stationly.core.usecase.SyncPredictionsUseCase
import com.stationly.core.util.RailBoard
import com.stationly.core.util.RailFilter
import com.stationly.core.util.RailPages
import com.stationly.core.util.RailPush
import com.stationly.db.StationlyDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Phase 4 of the National Rail build: the app core's side of the backend
 * contract (stationly-backend docs/national-rail/CONTRACT.md §4, §5).
 * JVM only, no device.
 */
class RailCoreTest {

    // ── Wire → model ─────────────────────────────────────────────────────────

    @Test
    fun `a rail payload decodes with the app's own json, and a TfL one is unchanged`() {
        val raw = """
            {"id":"9100WATRLMN","name":"London Waterloo","lut":"2026-12-12T23:31:05Z","lines":{"national-rail":{"id":"national-rail",
             "name":"National Rail","dirs":{"all":{"preds":[{"destId":"9100PHBR","displayName":"Portsmouth Harbour & Southampton Central",
             "platform":"9","eta":"2026-12-13T00:14:00Z","std":"2026-12-13T00:10:00Z","status":"EXPECTED","expected":"2026-12-13T00:14:00Z",
             "uncertain":true,"operator":"South Western Railway","operatorCode":"SW","coaches":12,"callsAt":["9100WOKING","9100SOTON"],
             "destinations":[{"id":"9100PHBR","name":"Portsmouth Harbour"},{"id":"9100SOTON","name":"Southampton Central"}],
             "serviceId":"SVC-WAT-6","somethingFromTheFuture":1}]}}}},"messages":[{"text":"Disruption between Woking and Guildford."}]}
        """.trimIndent()
        val payload = NetworkModule.json.decodeFromString(PredictionsPayload.serializer(), raw)
        val item = payload.lines.getValue("national-rail").dirs.getValue("all").preds.single()
        val rail = RailInfo.from(item)!!
        assertEquals(Instant.parse("2026-12-13T00:10:00Z").toEpochMilliseconds(), rail.stdMs)
        assertEquals(RailStatus.EXPECTED, rail.railStatus)
        assertTrue(rail.uncertain)
        assertEquals(listOf("9100WOKING", "9100SOTON"), rail.callsAt)
        assertEquals("Disruption between Woking and Guildford.", payload.messages.single().text)

        val tfl = PredictionItem(destId = "940GZZLUBXN", displayName = "Brixton", platform = "Platform 1", eta = "2026-12-12T09:14:00Z")
        assertNull(RailInfo.from(tfl), "a TfL prediction carries no rail detail")
    }

    @Test
    fun `unknown status reads as no report, and an unreadable stored value is a plain row`() {
        assertEquals(RailStatus.NO_REPORT, RailStatus.fromWire("SOMETHING_NEW"))
        assertNull(RailInfo.decode("{not json"))
        assertNull(RailInfo.decode(null))
    }

    // ── Filter (CONTRACT §5) ─────────────────────────────────────────────────

    private val toPortsmouth = RailInfo(callsAt = listOf(WOKING, GUILDFORD, PORTSMOUTH))

    @Test
    fun `calling at matches any later stop, terminating at only an end`() {
        assertTrue(RailFilter.matches(PORTSMOUTH, toPortsmouth, setOf(WOKING), FilterMode.VIA))
        assertFalse(RailFilter.matches(PORTSMOUTH, toPortsmouth, setOf(WOKING), FilterMode.DESTINATIONS))
        assertTrue(RailFilter.matches(PORTSMOUTH, toPortsmouth, setOf(PORTSMOUTH), FilterMode.DESTINATIONS))
        assertFalse(RailFilter.matches(PORTSMOUTH, toPortsmouth, setOf(READING), FilterMode.VIA))
    }

    @Test
    fun `each end of a splitting train counts as its destination`() {
        val split = RailInfo(destinations = listOf(RailDestination(PORTSMOUTH, "P"), RailDestination(SOUTHAMPTON, "S")))
        assertTrue(RailFilter.matches(PORTSMOUTH, split, setOf(SOUTHAMPTON), FilterMode.DESTINATIONS))
    }

    @Test
    fun `a train whose stops are all abroad calls at none of ours`() {
        // St Pancras, "Calling at Brighton", 2026-12-18: the Eurostars to Paris and
        // Amsterdam carry no id at all, only "Paris Nord", and failed open.
        val eurostar = RailInfo(operatorCode = "ES", stops = listOf(RailStop(name = "Paris Nord", st = "10:17")))
        assertFalse(RailFilter.matches("", eurostar, setOf(WOKING), FilterMode.VIA))
        assertFalse(RailFilter.matches("", eurostar, setOf(WOKING), FilterMode.DESTINATIONS))
        assertTrue(RailFilter.matches("", eurostar, setOf(WOKING), FilterMode.ALL))
    }

    @Test
    fun `fails open on a row with nothing to judge by, and on no filter`() {
        assertTrue(RailFilter.matches("", RailInfo(), setOf(WOKING), FilterMode.VIA))
        assertTrue(RailFilter.matches(PORTSMOUTH, toPortsmouth, emptySet(), FilterMode.VIA))
        assertTrue(RailFilter.matches(PORTSMOUTH, toPortsmouth, setOf(READING), FilterMode.ALL))
    }

    // ── Sync + storage ──────────────────────────────────────────────────────

    @Test
    fun `a rail sync stores every detail, in scheduled order, and reads it back`() = withStorage { storage ->
        val now = Clock.System.now()
        val delayed = rail("Guildford", std = now + 2.minutes, eta = now + 10.minutes, status = "EXPECTED", id = "B",
            callsAt = listOf(WOKING, GUILDFORD))
        val onTime = rail("Portsmouth Harbour", std = now + 5.minutes, eta = now + 5.minutes, status = "ON_TIME", id = "C",
            callsAt = listOf(WOKING, PORTSMOUTH), platform = "3", coaches = 10)
        val first = rail("Reading", std = now + 1.minutes, eta = now + 1.minutes, status = "ON_TIME", id = "A",
            callsAt = listOf(READING))
        runBlocking {
            SyncPredictionsUseCase(storage).execute(
                payload(listOf(onTime, delayed, first), listOf(StationMessage("Engineering works at Woking."))),
                railSelection(),
            )
        }

        // Storage returns rows by expected time (its index serves every board);
        // RailBoard owns rail order, so every surface asks it, never the table.
        val stored = storage.getPredictions(WATERLOO, RailMode.ID, RailMode.DIRECTION)
        val rows = RailBoard.rows(stored, now.toEpochMilliseconds(), now.toEpochMilliseconds(), BoardPolicy())
        assertEquals(listOf("A", "B", "C"), rows.map { it.key }, "scheduled order: a delayed train keeps its place")
        assertEquals(10, rows.last().coaches)
        assertEquals("3", rows.last().platform, "rail platforms are stored bare")
        assertEquals(listOf(WOKING, GUILDFORD), rows[1].callsAt)
        assertEquals(listOf("Engineering works at Woking."), storage.getStationMessages(WATERLOO, RailMode.ID, RailMode.DIRECTION).map { it.text })
    }

    @Test
    fun `calling at Woking keeps the trains that stop there, and re-applies on device`() = withStorage { storage ->
        val now = Clock.System.now()
        val viaWoking = rail("Portsmouth Harbour", now + 3.minutes, now + 3.minutes, "ON_TIME", "P", callsAt = listOf(WOKING, PORTSMOUTH))
        val notWoking = rail("Reading", now + 4.minutes, now + 4.minutes, "ON_TIME", "R", callsAt = listOf(READING))
        val selection = railSelection(via = listOf(WOKING))
        runBlocking { SyncPredictionsUseCase(storage).execute(payload(listOf(viaWoking, notWoking)), selection) }
        assertEquals(listOf("P"), storage.getPredictions(WATERLOO, RailMode.ID, RailMode.DIRECTION).map { it.rail?.serviceId })

        // The user changes "calling at" to Reading on another device: no refetch.
        storage.reapplyFilter(WATERLOO, RailMode.ID, RailMode.DIRECTION, setOf(READING), filterMode = FilterMode.VIA)
        assertEquals(listOf("R"), storage.getPredictions(WATERLOO, RailMode.ID, RailMode.DIRECTION).map { it.rail?.serviceId })

        // A filter that matches nothing shows everything (fail open), as on TfL boards.
        storage.reapplyFilter(WATERLOO, RailMode.ID, RailMode.DIRECTION, setOf("9100NOWHERE"), filterMode = FilterMode.VIA)
        assertEquals(2, storage.getPredictions(WATERLOO, RailMode.ID, RailMode.DIRECTION).size)
    }

    @Test
    fun `two trains to Reading in the same minute are both kept`() = withStorage { storage ->
        val t = Clock.System.now() + 6.minutes
        runBlocking {
            SyncPredictionsUseCase(storage).execute(
                payload(listOf(rail("Reading", t, t, "ON_TIME", "XR-1"), rail("Reading", t, t, "ON_TIME", "GW-1"))),
                railSelection(),
            )
        }
        assertEquals(2, storage.getPredictions(WATERLOO, RailMode.ID, RailMode.DIRECTION).size)
    }

    @Test
    fun `a payload with no rail line is nothing known, not an empty board`() = withStorage { storage ->
        val t = Clock.System.now() + 6.minutes
        runBlocking { SyncPredictionsUseCase(storage).execute(payload(listOf(rail("Reading", t, t, "ON_TIME", "GW-1"))), railSelection()) }
        val stamped = storage.getLastUpdatedTimestamp(WATERLOO, RailMode.ID, RailMode.DIRECTION)
        // What a 503 body decoded into before getPredictions threw on it: every field defaulted.
        val kept = runBlocking { SyncPredictionsUseCase(storage).execute(PredictionsPayload(), railSelection()) }
        assertEquals(listOf("GW-1"), kept.map { it.rail?.serviceId }, "cached rows stand")
        assertEquals(stamped, storage.getLastUpdatedTimestamp(WATERLOO, RailMode.ID, RailMode.DIRECTION), "no fresh stamp")
    }

    @Test
    fun `a short push refreshes the head and keeps the rest of the board`() = withStorage { storage ->
        val now = Clock.System.now()
        val stop = listOf(RailStop(name = "Luton", st = "11:30"))
        val full = (1..12).map { rail("T$it", now + (it * 5).minutes, now + (it * 5).minutes, "ON_TIME", "S$it") }
            .map { it.copy(stops = stop) }
        runBlocking { SyncPredictionsUseCase(storage).execute(payload(full), railSelection()) }
        // The FCM copy: the next 3 trains, no stops, one now late.
        val push = full.take(3).map { it.copy(stops = null) }.let { p -> p.take(2) + p[2].copy(status = "EXPECTED", expected = (now + 18.minutes).toString()) }
        val kept = runBlocking { SyncPredictionsUseCase(storage).execute(payload(push), railSelection()) }
        assertEquals((1..12).map { "S$it" }, kept.map { it.rail?.serviceId }, "nothing dropped")
        assertEquals("EXPECTED", kept[2].rail?.status, "the head is the push's")
        // A real (backend) board that is shorter replaces it outright.
        val short = full.take(4)
        val after = runBlocking { SyncPredictionsUseCase(storage).execute(payload(short), railSelection()) }
        assertEquals(4, after.size)
    }

    @Test
    fun `a push that keeps a Eurostar's stops is still a push, and keeps the later trains`() = withStorage { storage ->
        // St Pancras, "calling at Brighton" (Pixel Fold, 2026-12-19): the push kept
        // the Eurostar's stops (all it can be placed by), so the board took it for
        // the whole board and lost every train after its last one.
        val now = Clock.System.now()
        val brighton = listOf(RailStop(name = "Brighton", id = BRIGHTON, st = "11:30"))
        val trains = (1..12).map { rail("Brighton", now + (it * 5).minutes, now + (it * 5).minutes, "ON_TIME", "TL-$it", callsAt = listOf(BRIGHTON)).copy(stops = brighton) }
        val paris = rail("Paris Nord", now + 7.minutes, now + 7.minutes, "ON_TIME", "ES-1").copy(stops = listOf(RailStop(name = "Paris Nord", st = "10:49")))
        val selection = railSelection(via = listOf(BRIGHTON))
        runBlocking { SyncPredictionsUseCase(storage).execute(payload(trains + paris), selection) }
        assertEquals(12, storage.getPredictions(WATERLOO, RailMode.ID, RailMode.DIRECTION).count { it.matchesFilter })

        // The push: the next 3 trains without stops, the Eurostar with its stops.
        val push = trains.take(3).map { it.copy(stops = null) } + paris
        assertTrue(RailFilter.placedByStopsAlone(paris) && !RailFilter.placedByStopsAlone(trains[0]))
        val kept = runBlocking { SyncPredictionsUseCase(storage).execute(payload(push), selection) }
        assertEquals((1..12).map { "TL-$it" }, kept.filter { it.matchesFilter }.map { it.rail?.serviceId }, "no Brighton train lost")

        // The same push marked trimmed by a Syncer that says so.
        val marked = runBlocking { SyncPredictionsUseCase(storage).execute(payload(push).copy(trimmed = true), selection) }
        assertEquals(12, marked.count { it.matchesFilter })
        // A full board that is shorter still replaces it outright.
        val after = runBlocking { SyncPredictionsUseCase(storage).execute(payload(trains.take(2) + paris), selection) }
        assertEquals(2, after.count { it.matchesFilter })
    }

    @Test
    fun `the full board is fetched once the trains held past a push run out`() {
        val m = 60_000L
        val now = 1_000_000_000_000L
        // Held trains reach 45 minutes past the push: nothing to do.
        assertFalse(RailPush.topUpDue(pushEndMs = now + 15 * m, boardEndMs = now + 60 * m, lastTopUpMs = null, nowMs = now))
        // Within the margin, or nothing held past the push: fetch.
        assertTrue(RailPush.topUpDue(now + 50 * m, now + 60 * m, null, now))
        assertTrue(RailPush.topUpDue(now + 50 * m, now + 50 * m, null, now))
        assertTrue(RailPush.topUpDue(now + 50 * m, null, null, now), "a board holding nothing")
        // At most once a station per cooldown, however busy its pushes.
        assertFalse(RailPush.topUpDue(now + 50 * m, now + 50 * m, lastTopUpMs = now - 5 * m, nowMs = now))
        assertTrue(RailPush.topUpDue(now + 50 * m, now + 50 * m, lastTopUpMs = now - 11 * m, nowMs = now))
        // A clock set back is not a cooldown that never ends.
        assertTrue(RailPush.topUpDue(now + 50 * m, now + 50 * m, lastTopUpMs = now + 60 * m, nowMs = now))
        // No train in the push, nothing to judge by.
        assertFalse(RailPush.topUpDue(null, now + 50 * m, null, now))
    }

    @Test
    fun `a push that leaves a calling at board short asks for the full board`() = withStorage { storage ->
        // St Pancras, "calling at Brighton" (Pixel Fold, 2026-12-19): pushes reach
        // about 50 minutes, so with no full board since, the widget showed one
        // Brighton train of three.
        val now = Clock.System.now()
        val nowMs = now.toEpochMilliseconds()
        val sync = SyncPredictionsUseCase(storage)
        val selection = railSelection(via = listOf(BRIGHTON))
        val stop = listOf(RailStop(name = "Brighton", id = BRIGHTON, st = "11:30"))
        val trains = (1..12).map { rail("Brighton", now + (it * 5).minutes, now + (it * 5).minutes, "ON_TIME", "TL-$it", callsAt = listOf(BRIGHTON)).copy(stops = stop) }
        fun pushOf(n: Int) = payload(trains.take(n).map { it.copy(stops = null) }).copy(trimmed = true)

        // The first push to a board holding nothing: fetch it whole.
        val first = pushOf(3)
        runBlocking { sync.execute(first, selection) }
        assertTrue(sync.railTopUpDue(first, selection, lastTopUpMs = null, nowMs = nowMs))

        // The full board (an hour), then a push of the next 15 minutes: plenty held.
        val full = payload(trains)
        runBlocking { sync.execute(full, selection) }
        assertFalse(sync.railTopUpDue(full, selection, null, nowMs), "a full board is never a reason")
        val near = pushOf(3)
        runBlocking { sync.execute(near, selection) }
        assertFalse(sync.railTopUpDue(near, selection, null, nowMs))

        // A push reaching 50 of the 60 minutes held: the board is about to run short.
        val far = pushOf(10)
        runBlocking { sync.execute(far, selection) }
        assertTrue(sync.railTopUpDue(far, selection, null, nowMs))
        assertFalse(sync.railTopUpDue(far, selection, lastTopUpMs = nowMs - 60_000L, nowMs = nowMs), "cooling down")

        // TfL boards never.
        val tfl = selection.copy(mode = "tube", line = "victoria", direction = "outbound")
        assertFalse(sync.railTopUpDue(far, tfl, null, nowMs))
    }

    @Test
    fun `a train keeps where it calls when a lighter copy of the board arrives`() = withStorage { storage ->
        val now = Clock.System.now()
        val stop = listOf(RailStop(name = "Woking", id = WOKING, st = "11:30"))
        val full = (1..12).map { rail("Guildford", now + (it * 5).minutes, now + (it * 5).minutes, "ON_TIME", "S$it", callsAt = listOf(WOKING, GUILDFORD)).copy(stops = stop) }
        val selection = railSelection(via = listOf(WOKING))
        runBlocking { SyncPredictionsUseCase(storage).execute(payload(full), selection) }
        // The live stream's: times for the next ten only. And one that has lost even the list of stations.
        val stream = full.mapIndexed { i, p -> if (i < 10) p else p.copy(stops = null, callsAt = if (i == 10) p.callsAt else null) }
        val kept = runBlocking { SyncPredictionsUseCase(storage).execute(payload(stream), selection) }
        assertEquals(12, kept.count { it.matchesFilter }, "a calling at board loses nobody")
        assertTrue(kept.all { it.rail?.stops?.size == 1 }, "and every train sheet keeps its route")
    }

    @Test
    fun `a push does not bring back a train the filter hides`() = withStorage { storage ->
        // St Pancras, "Calling at Brighton", 2026-12-18: the Eurostar's one stop has
        // no id of ours. Hidden by the full board, it came back with every push,
        // because the stops were looked up among the SHOWN rows only.
        val now = Clock.System.now()
        val paris = rail("Paris Nord", now + 3.minutes, now + 3.minutes, "DELAYED", "ES-1").copy(stops = listOf(RailStop(name = "Paris Nord", st = "10:49")))
        val woking = rail("Guildford", now + 5.minutes, now + 5.minutes, "ON_TIME", "SW-1", callsAt = listOf(WOKING, GUILDFORD))
            .copy(stops = listOf(RailStop(name = "Woking", id = WOKING, st = "11:30")))
        val selection = railSelection(via = listOf(WOKING))
        fun shown() = storage.getPredictions(WATERLOO, RailMode.ID, RailMode.DIRECTION).map { it.rail?.serviceId }
        runBlocking { SyncPredictionsUseCase(storage).execute(payload(listOf(paris, woking)), selection) }
        assertEquals(listOf("SW-1"), shown())
        // The FCM copy: no stops at all.
        runBlocking { SyncPredictionsUseCase(storage).execute(payload(listOf(paris, woking).map { it.copy(stops = null) }), selection) }
        assertEquals(listOf("SW-1"), shown(), "still hidden after a push")
        val held = storage.getAllPredictions(WATERLOO, RailMode.ID, RailMode.DIRECTION).first { it.rail?.serviceId == "ES-1" }
        assertEquals(listOf("Paris Nord"), held.rail?.stops?.map { it.name }, "and its route kept for the train sheet")
    }

    @Test
    fun `how far ahead the board goes is kept until a full board says otherwise`() = withStorage { storage ->
        val now = Clock.System.now()
        val covers = (now + 239.minutes)
        val trains = (1..3).map { rail("T$it", now + (it * 5).minutes, now + (it * 5).minutes, "ON_TIME", "S$it").copy(stops = listOf(RailStop(name = "Luton", st = "11:30"))) }
        fun stored() = storage.getRailCoverage(WATERLOO, RailMode.ID, RailMode.DIRECTION)
        fun sync(p: PredictionsPayload) = runBlocking { SyncPredictionsUseCase(storage).execute(p, railSelection()) }
        assertNull(stored())
        sync(payload(trains).copy(coversUntil = covers.toString()))
        assertEquals(covers.toEpochMilliseconds(), stored())
        sync(payload(trains.take(2).map { it.copy(stops = null) }))
        assertEquals(covers.toEpochMilliseconds(), stored(), "a push that dropped a train says nothing about it")
        sync(payload(emptyList()).copy(coversUntil = (covers + 1.minutes).toString()))
        assertEquals((covers + 1.minutes).toEpochMilliseconds(), stored(), "an empty board says it too")
        sync(payload(trains))
        assertNull(stored(), "a full board that was cut short")
    }

    @Test
    fun `a TfL sync is untouched by any of this`() = withStorage { storage ->
        val eta = (Clock.System.now() + 3.minutes + 30.seconds).toString()
        val payload = PredictionsPayload(id = "940GZZLUKSX", lines = mapOf("victoria" to LineData("victoria", dirs = mapOf(
            "southbound" to DirectionPredictions(listOf(PredictionItem("940GZZLUBXN", "Brixton Underground Station", "Platform 1", eta)))))))
        val sel = UserSelection(mode = "tube", line = "victoria", station = "940GZZLUKSX", stationName = "King's Cross",
            direction = "southbound", destinations = emptyList(), destinationIds = emptyList())
        runBlocking { SyncPredictionsUseCase(storage).execute(payload, sel) }
        val row = storage.getPredictions("940GZZLUKSX", "victoria", "southbound").single()
        assertEquals("Brixton", row.destination, "TfL names are still trimmed")
        assertNull(row.rail)
        assertTrue(storage.getStationMessages("940GZZLUKSX", "victoria", "southbound").isEmpty())
    }

    // ── Board rules ─────────────────────────────────────────────────────────

    private val nowMs = Instant.parse("2026-12-12T07:31:00Z").toEpochMilliseconds()
    private fun at(hhmm: String) = Instant.parse("2026-12-12T$hhmm:00Z").toEpochMilliseconds()
    private fun display(dest: String, rail: RailInfo, platform: String = "") =
        PredictionDisplay(destination = dest, platform = platform, eta = "", isDue = false, targetEpochMs = rail.departsMs, rail = rail)

    private val board = listOf(
        display("Bristol Temple Meads", RailInfo(stdMs = at("07:57"), status = "DELAYED", serviceId = "4")),
        display("Portsmouth Harbour", RailInfo(stdMs = at("07:42"), status = "ON_TIME", serviceId = "1"), platform = "3"),
        display("Guildford", RailInfo(stdMs = at("07:50"), status = "EXPECTED", expectedMs = at("07:58"), serviceId = "2")),
        display("Basingstoke", RailInfo(stdMs = at("07:53"), status = "CANCELLED", reason = "Shortage of train crew", serviceId = "3")),
        display("Woking", RailInfo(stdMs = at("08:05"), status = "ON_TIME", serviceType = "bus", serviceId = "5")),
    )

    @Test
    fun `a train already at a later stop has left`() {
        // Farringdon, 2026-12-21: "On time" here, its next stop "Departed".
        val gone = display("Reading", RailInfo(stdMs = at("07:44"), status = "ON_TIME", serviceId = "9",
            stops = listOf(RailStop(name = "Tottenham Court Road", st = "07:47", at = "07:47"), RailStop(name = "Bond Street", st = "07:49", et = "On time"))))
        val waiting = display("Reading", RailInfo(stdMs = at("07:44"), status = "ON_TIME", serviceId = "10",
            stops = listOf(RailStop(name = "Tottenham Court Road", st = "07:47", et = "On time"))))
        val rows = RailBoard.rows(listOf(gone, waiting), nowMs, syncedAtMs = nowMs - 20_000, policy = BoardPolicy())
        assertEquals(listOf("10"), rows.map { it.key })
    }

    @Test
    fun `fresh board reads like the station display`() {
        val rows = RailBoard.rows(board, nowMs, syncedAtMs = nowMs - 20_000, policy = BoardPolicy())
        assertEquals(listOf("07:42", "07:50", "07:53", "07:57", "08:05"), rows.map { it.scheduled }, "UK time, December is GMT")
        assertEquals(listOf("On time", "Exp 07:58", "Cancelled", "Delayed", "On time"), rows.map { it.statusLabel })
        assertEquals(11, rows.first().departsInMin)
        assertNull(rows[3].departsInMin, "no countdown for a delayed train with no time")
        assertTrue(rows.last().isBus)
    }

    @Test
    fun `stale board withdraws every status but cancelled`() {
        val rows = RailBoard.rows(board, nowMs, syncedAtMs = nowMs - 26 * 60_000, policy = BoardPolicy())
        assertEquals(listOf("", "", "Cancelled", "", ""), rows.map { it.statusLabel })
        assertTrue(rows.filter { it.status != RailStatus.CANCELLED }.all { it.statusStale && it.departsInMin == null })
        assertEquals("07:58", rows[1].expected, "the time itself is kept for the detail sheet, which dates it")
    }

    @Test
    fun `a late train stays while the feed is fresh, and goes by the clock once it is stale`() {
        val late = listOf(display("Guildford", RailInfo(stdMs = at("07:20"), status = "DELAYED", serviceId = "L")))
        assertEquals(1, RailBoard.rows(late, nowMs, syncedAtMs = nowMs - 10_000, policy = BoardPolicy()).size)
        assertTrue(RailBoard.rows(late, nowMs, syncedAtMs = nowMs - 26 * 60_000, policy = BoardPolicy()).isEmpty())
        assertTrue(RailBoard.rows(late, nowMs, syncedAtMs = null, policy = BoardPolicy()).isEmpty(), "never synced counts as stale")
    }

    @Test
    fun `summer time and the row cap`() {
        val summer = Instant.parse("2026-07-01T07:15:00Z").toEpochMilliseconds()
        assertEquals("08:15", RailBoard.clock(summer))
        val many = (0 until 50).map { display("X$it", RailInfo(stdMs = nowMs + it * 60_000L, status = "ON_TIME", serviceId = "$it")) }
        assertEquals(40, RailBoard.rows(many, nowMs, nowMs, BoardPolicy()).size, "a busy board keeps two hours of trains, then stops")
    }

    @Test
    fun `the iOS widget gets a page a company, each with its stored trains`() {
        fun t(dest: String, hhmm: String, op: String, id: String) =
            display(dest, RailInfo(stdMs = at(hhmm), status = "ON_TIME", operatorCode = op, operator = null, serviceId = id))
        val stored = listOf(
            t("Brighton", "07:40", "TL", "a"), t("Sheffield", "07:41", "EM", "b"), t("Bedford", "07:45", "TL", "c"),
            t("Margate", "07:47", "SE", "d"), t("Gatwick Airport", "07:50", "TL", "e"),
        )
        val shown = RailBoard.rows(stored, nowMs, nowMs, BoardPolicy())
        val pages = RailPages.widgetPages(stored, shown)
        assertEquals(listOf("Thameslink", "East Midlands Railway", "Southeastern"), pages.map { it.title })
        assertEquals(listOf("co:TL", "co:EM", "co:SE"), pages.map { it.key })
        assertEquals(listOf("Brighton", "Bedford", "Gatwick Airport"), pages[0].predictions.map { it.destination })
        assertTrue(pages.all { p -> p.predictions.all { it in stored } }, "the stored rows, for the extension to tick")
        assertEquals(5, pages.sumOf { it.predictions.size }, "every train on one page")

        val picked = com.stationly.core.util.RailOperators.picked(shown, listOf("EM"))
        assertEquals(listOf("East Midlands Railway"), RailPages.widgetPages(stored, picked).map { it.title }, "the station's companies apply")
        assertTrue(RailPages.widgetPages(stored, emptyList()).isEmpty())
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private fun withStorage(block: (SqlStorage) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        StationlyDatabase.Schema.create(driver).value
        try { block(SqlStorage(StationlyDatabase(driver))) } finally { driver.close() }
    }

    private fun rail(
        dest: String, std: Instant, eta: Instant, status: String, id: String,
        callsAt: List<String> = emptyList(), platform: String = "", coaches: Int? = null,
    ) = PredictionItem(
        destId = callsAt.lastOrNull() ?: "", displayName = dest, platform = platform, eta = (eta + 30.seconds).toString(),
        std = std.toString(), status = status, expected = if (status == "EXPECTED") eta.toString() else null,
        callsAt = callsAt, serviceId = id, coaches = coaches,
    )

    private fun payload(preds: List<PredictionItem>, messages: List<StationMessage> = emptyList()) = PredictionsPayload(
        id = WATERLOO, name = "London Waterloo", messages = messages,
        lines = mapOf(RailMode.ID to LineData(RailMode.ID, "National Rail", mapOf(RailMode.DIRECTION to DirectionPredictions(preds)))),
    )

    private fun railSelection(via: List<String> = emptyList()) = UserSelection(
        mode = RailMode.ID, line = RailMode.ID, station = WATERLOO, stationName = "London Waterloo",
        direction = RailMode.DIRECTION, destinations = emptyList(), destinationIds = via,
        filterMode = if (via.isEmpty()) FilterMode.ALL else FilterMode.VIA, viaStationIds = via,
    )

    private companion object {
        const val BRIGHTON = "9100BRGHTN"
        const val WATERLOO = "9100WATRLMN"
        const val WOKING = "9100WOKING"
        const val GUILDFORD = "9100GUILDFD"
        const val PORTSMOUTH = "9100PHBR"
        const val SOUTHAMPTON = "9100SOTON"
        const val READING = "9100RDNG4AB"
    }
}
