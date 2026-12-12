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
import com.stationly.core.model.RailMode
import com.stationly.core.model.RailStatus
import com.stationly.core.model.StationMessage
import com.stationly.core.model.UserSelection
import com.stationly.core.repository.SqlStorage
import com.stationly.core.service.NetworkModule
import com.stationly.core.usecase.SyncPredictionsUseCase
import com.stationly.core.util.RailBoard
import com.stationly.core.util.RailFilter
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
        val rows = RailBoard.rows(board, nowMs, syncedAtMs = nowMs - 6 * 60_000, policy = BoardPolicy())
        assertEquals(listOf("", "", "Cancelled", "", ""), rows.map { it.statusLabel })
        assertTrue(rows.filter { it.status != RailStatus.CANCELLED }.all { it.statusStale && it.departsInMin == null })
        assertEquals("07:58", rows[1].expected, "the time itself is kept for the detail sheet, which dates it")
    }

    @Test
    fun `a late train stays while the feed is fresh, and goes by the clock once it is stale`() {
        val late = listOf(display("Guildford", RailInfo(stdMs = at("07:20"), status = "DELAYED", serviceId = "L")))
        assertEquals(1, RailBoard.rows(late, nowMs, syncedAtMs = nowMs - 10_000, policy = BoardPolicy()).size)
        assertTrue(RailBoard.rows(late, nowMs, syncedAtMs = nowMs - 10 * 60_000, policy = BoardPolicy()).isEmpty())
        assertTrue(RailBoard.rows(late, nowMs, syncedAtMs = null, policy = BoardPolicy()).isEmpty(), "never synced counts as stale")
    }

    @Test
    fun `summer time and the row cap`() {
        val summer = Instant.parse("2026-07-01T07:15:00Z").toEpochMilliseconds()
        assertEquals("08:15", RailBoard.clock(summer))
        val many = (0 until 30).map { display("X$it", RailInfo(stdMs = nowMs + it * 60_000L, status = "ON_TIME", serviceId = "$it")) }
        assertEquals(20, RailBoard.rows(many, nowMs, nowMs, BoardPolicy()).size)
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
        const val WATERLOO = "9100WATRLMN"
        const val WOKING = "9100WOKING"
        const val GUILDFORD = "9100GUILDFD"
        const val PORTSMOUTH = "9100PHBR"
        const val SOUTHAMPTON = "9100SOTON"
        const val READING = "9100RDNG4AB"
    }
}
