import com.stationly.app.ui.dream.BoardLinePlan
import com.stationly.app.ui.dream.BoardLinePlan.Platform
import com.stationly.app.ui.dream.BoardLinePlan.Slot
import com.stationly.app.ui.util.RailCopy
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.RailInfo
import com.stationly.core.model.RailStatus
import com.stationly.core.model.RailStop
import com.stationly.core.repository.RailStation
import com.stationly.core.util.BoardFallbackKind
import com.stationly.core.util.PlatformPages
import com.stationly.core.util.RailPages
import com.stationly.core.util.RailRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A National Rail station on the screensaver: its pages, its strip and its empty board. No device. */
class DreamRailTest {

    // ── Pages ───────────────────────────────────────────────────────────────

    @Test
    fun `each company has a page to itself and never shares one`() {
        // St Pancras on a phone: all 12 trains, then Thameslink, EMR and Southeastern.
        val pages = listOf(Platform(true, 12), Platform(true, 6), Platform(true, 4), Platform(true, 2))
        assertEquals(
            listOf(listOf(Slot(0, 7)), listOf(Slot(1, 6, 1)), listOf(Slot(2, 4, 3)), listOf(Slot(3, 2, 5))),
            BoardLinePlan.listPages(pages, 8),
        )
    }

    @Test
    fun `every page is the same height`() {
        val pages = listOf(Platform(true, 12), Platform(true, 3), Platform(true, 1), Platform(true, 0), Platform(false, 5))
        for (lines in 1..20) BoardLinePlan.listPages(pages, lines).forEach { page ->
            val slot = page.single()
            val name = if (pages[slot.platform].named && lines > 1) 1 else 0
            assertEquals(lines, name + slot.trains + slot.blanks, "$lines lines, page ${slot.platform}")
            assertTrue(slot.trains >= 1)
        }
        assertEquals(4, BoardLinePlan.listPages(pages, 8).size, "a company with no trains has no page")
    }

    @Test
    fun `a rail board alone takes the room its trains fill, and a quiet one stays a sign`() {
        val busy = listOf(Platform(true, 12), Platform(true, 6))
        val quiet = listOf(Platform(true, 3))
        // Alone (One board): a heading and its twelve trains, where they fit.
        assertEquals(13, BoardLinePlan.listLines(busy, BoardLinePlan.PHONE_LINES, room = 20))
        assertEquals(13, BoardLinePlan.listLines(busy, BoardLinePlan.LARGE_LINES, room = 20))
        assertEquals(BoardLinePlan.MOST_LINES, BoardLinePlan.listLines(listOf(Platform(true, 22)), BoardLinePlan.PHONE_LINES, room = 30), "never past the most a phone takes")
        assertEquals(10, BoardLinePlan.listLines(busy, BoardLinePlan.PHONE_LINES, room = 10), "never taller than its space")
        assertEquals(6, BoardLinePlan.listLines(quiet, BoardLinePlan.PHONE_LINES, room = 14), "a quiet station is not padded out with unlit lines")
        assertEquals(4, BoardLinePlan.listLines(busy, BoardLinePlan.PHONE_LINES, room = 4), "never taller than its space")
        assertEquals(6, BoardLinePlan.listLines(busy, BoardLinePlan.PHONE_LINES, room = 0))
        // Beside other boards it asks for a little more, and the layout shares the lines out.
        assertEquals(8, BoardLinePlan.listNeed(busy, BoardLinePlan.PHONE_LINES))
        assertEquals(4, BoardLinePlan.listNeed(quiet, BoardLinePlan.PHONE_LINES))
        assertEquals(3, BoardLinePlan.listNeed(emptyList(), BoardLinePlan.PHONE_LINES), "a heading and two trains, as any board")
    }

    // ── The strip and the header ────────────────────────────────────────────

    private fun row(time: String, dest: String, op: String, status: RailStatus = RailStatus.ON_TIME, reason: String? = null, stale: Boolean = false) = RailRow(
        key = time + dest, scheduledMs = 0, scheduled = time, destination = dest, platform = "1", status = status,
        statusLabel = when { status == RailStatus.CANCELLED -> "Cancelled"; stale -> ""; status == RailStatus.EXPECTED -> "Exp 18:20"; status == RailStatus.DELAYED -> "Delayed"; else -> "On time" },
        statusStale = stale, expected = null, uncertain = false, reason = reason, operator = null, operatorCode = op,
        coaches = 8, isBus = false, isFerry = false, lineHint = null, circular = false, departsInMin = 4,
        callsAt = emptyList(), matchesFilter = true, stops = listOf(RailStop(name = "Luton", st = "18:43"), RailStop(name = dest, st = "19:05")),
    )

    @Test
    fun `the first page carries the station's message and the next says where its train calls`() {
        val rows = listOf(row("18:16", "Bedford", "TL"), row("18:20", "Nottingham", "EM", RailStatus.DELAYED, "A signalling problem."))
        val pages = PlatformPages.split(RailPages.paged(rows))
        val messages = listOf("Lifts are out of order.")
        assertEquals(RailCopy.Strip("Lifts are out of order.", warns = true), RailCopy.strip(pages[0], messages, stale = false))
        assertEquals("The 18:20: a signalling problem. Calling at Luton 18:43 and Nottingham 19:05.",
            RailCopy.strip(pages.first { PlatformPages.key(it) == "co:EM" }, emptyList(), stale = false).text)
        assertEquals(RailCopy.STALE_NOTE, RailCopy.strip(pages[0], messages, stale = true).text)
    }

    @Test
    fun `the header counts the trains that are not on time`() {
        val good = row("18:16", "Bedford", "TL")
        assertEquals("On time", RailCopy.health(listOf(good)))
        assertEquals("2 late, 1 cancelled", RailCopy.health(listOf(
            good, row("18:17", "Rainham", "TL", RailStatus.EXPECTED), row("18:18", "Luton", "TL", RailStatus.DELAYED),
            row("18:19", "Orpington", "TL", RailStatus.CANCELLED))))
        assertEquals("1 cancelled", RailCopy.health(listOf(good, row("18:19", "Orpington", "TL", RailStatus.CANCELLED))))
        assertEquals("", RailCopy.health(listOf(row("18:16", "Bedford", "TL", stale = true))), "old data claims nothing")
        assertEquals("", RailCopy.health(emptyList()))
    }

    // ── Empty boards ────────────────────────────────────────────────────────

    private val now = 1_000_000_000_000L
    private fun station(picked: List<String>, syncedAt: Long?, vararg ops: String) = RailStation(
        predictions = ops.mapIndexed { i, op ->
            PredictionDisplay(
                destination = "Bedford", platform = "1", eta = "", isDue = false, targetEpochMs = now + 600_000L * (i + 1),
                rail = RailInfo(serviceId = "s$i", operatorCode = op, stdMs = now + 600_000L * (i + 1), status = "on_time"),
            )
        },
        picked = picked, messages = emptyList(), syncedAtMs = syncedAt,
    )

    private fun why(s: RailStation, at: Long = now) = RailCopy.empty(s, at, emptyMap())

    @Test
    fun `an empty rail board says why only when the reason is its own`() {
        assertNull(why(station(emptyList(), now, "TL")))
        assertNull(why(station(listOf("TL"), now, "TL", "EM")))
        val none = assertNotNull(why(station(listOf("XR"), now, "TL")))
        assertEquals("No Elizabeth line trains", none.message?.title)
        assertFalse(none.warns, "nothing is closed")
        assertEquals(BoardFallbackKind.CONNECTING, why(station(emptyList(), null))?.kind)
        assertNull(why(station(emptyList(), now)), "the hour or the signal says it better")
        assertNull(why(station(listOf("XR"), now)))
    }

    @Test
    fun `a board known to be empty for hours says so in the served words`() {
        val hour = 60 * 60_000L
        // 13:00 UK time on 9 September 2001: the middle of the day.
        val noon = now - now % hour + 11 * hour
        val quiet = station(emptyList(), now).copy(coversUntilMs = noon + 4 * hour)
        assertEquals("No trains in the next 4 hours", why(quiet, noon)?.message?.title)
        assertEquals("Nothing for 4h", RailCopy.empty(quiet, noon, mapOf("board.rail.none" to "Nothing for {hours}h"))?.message?.title)
        assertFalse(why(quiet, noon)!!.warns)
        assertNull(why(quiet, noon + 4 * hour), "what was known has run out")
        // Set to one company, with no train of anyone's: still the station's own silence.
        assertEquals("No trains in the next 4 hours", why(quiet.copy(picked = listOf("XR")), noon)?.message?.title)
        // In the small hours the same silence is the end of service.
        assertEquals("No more trains tonight", why(station(emptyList(), now).copy(coversUntilMs = now + 3 * hour))?.message?.title)
    }

    @Test
    fun `old data is stale and no data is not`() {
        assertFalse(station(emptyList(), now, "TL").isStale(now))
        assertTrue(station(emptyList(), now - 60 * 60_000L, "TL").isStale(now))
        assertFalse(station(emptyList(), null).isStale(now))
    }
}
