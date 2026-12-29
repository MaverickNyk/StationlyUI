package rail

import com.stationly.core.model.RailStatus
import com.stationly.core.util.MultiLineBoardProcessor.Row
import com.stationly.core.util.PlatformPages
import com.stationly.core.util.RailEnd
import com.stationly.core.util.RailPages
import com.stationly.core.util.RailQuiet
import com.stationly.core.util.RailRow
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

/** Shapes taken from live staging boards in the small hours of 2026-12-17. */
class RailQuietTest {
    private val zone = TimeZone.of("Europe/London")

    /** "16 23:10": the 16th of December 2026, ten past eleven at night. */
    private fun at(s: String): Long = LocalDateTime.parse("2026-12-${s.substringBefore(' ')}T${s.substringAfter(' ')}").toInstant(zone).toEpochMilliseconds()

    private fun train(time: String, dest: String = "Oxford", status: RailStatus = RailStatus.ON_TIME, op: String = "CH") = RailRow(
        key = "$time $dest", scheduledMs = at(time), scheduled = time.substringAfter(' '), destination = dest, platform = "1",
        status = status, statusLabel = "", statusStale = false, expected = null, uncertain = false, reason = null,
        operator = null, operatorCode = op, coaches = null, isBus = false, isFerry = false, lineHint = null, circular = false,
        departsInMin = null, callsAt = listOf(dest), matchesFilter = true, ends = listOf(RailEnd(dest, dest)),
    )

    private fun quiet(now: String, covers: String? = null) = RailQuiet(at(now), covers?.let(::at))

    // ── The wait ────────────────────────────────────────────────────────────

    @Test
    fun `a board with only the morning's trains says there is nothing until then`() {
        val rows = listOf(train("17 04:56", "Brighton"), train("17 05:11", "Bedford"), train("17 05:17", "Sutton"))
        assertEquals(mapOf("17 04:56 Brighton" to "No trains until 04:56"), quiet("17 01:26").waits(rows))
    }

    @Test
    fun `an hourly train is not a long wait`() {
        assertEquals(emptyMap(), quiet("16 14:00").waits(listOf(train("16 15:00"), train("16 16:00"))))
        assertEquals(1, quiet("16 14:00").waits(listOf(train("16 15:01"))).size)
    }

    @Test
    fun `the last train of the night and the first of the morning have the gap between them said`() {
        val rows = listOf(train("17 01:05"), train("17 04:50"), train("17 05:20"))
        assertEquals(mapOf("17 04:50 Oxford" to "No trains until 04:50"), quiet("17 01:00").waits(rows))
    }

    @Test
    fun `the night the clocks go forward still ends at three by the clock`() {
        // 28 March 2027: 01:00 GMT becomes 02:00 BST. The 03:30 is the
        // morning's first train; three hours of real time before it is still
        // the night before, which hid the wait (code review, 2026-12-25).
        fun on(local: String) = LocalDateTime.parse("2027-03-28T$local").toInstant(zone).toEpochMilliseconds()
        val last = train("17 00:40").copy(key = "last", scheduledMs = on("00:40"), scheduled = "00:40")
        val first = train("17 03:30").copy(key = "first", scheduledMs = on("03:30"), scheduled = "03:30")
        assertEquals(mapOf("first" to "No trains until 03:30"), RailQuiet(on("00:30"), null).waits(listOf(last, first)))
    }

    @Test
    fun `gaps in the day are only gaps`() {
        val rows = listOf(train("16 14:10"), train("16 16:40"), train("16 19:15"))
        assertEquals(emptyMap(), quiet("16 14:00").waits(rows))
    }

    @Test
    fun `a cancelled train does not end a wait`() {
        val rows = listOf(train("17 02:00", status = RailStatus.CANCELLED), train("17 05:12"))
        assertEquals(setOf("17 05:12 Oxford"), quiet("17 00:50").waits(rows).keys)
        assertEquals(emptyMap(), quiet("17 00:50").waits(rows.take(1)))
    }

    @Test
    fun `a late train still to leave is what runs next`() {
        assertEquals(emptyMap(), quiet("17 00:50").waits(listOf(train("17 00:10", status = RailStatus.EXPECTED))))
    }

    // ── The end of service ──────────────────────────────────────────────────

    @Test
    fun `the last train of the night is said to be the last`() {
        val rows = listOf(train("16 23:41"), train("17 00:15"))
        assertEquals("No more trains tonight", quiet("16 23:10", covers = "17 03:09").closing(rows))
        assertNull(quiet("16 23:10", covers = "17 01:10").closing(rows), "only two hours known: one may follow")
        assertNull(quiet("16 23:10").closing(rows), "a list cut short claims nothing")
    }

    @Test
    fun `a train after midnight is one of tonight's and the afternoon has no last train`() {
        assertEquals("No more trains tonight", quiet("17 00:20", covers = "17 04:19").closing(listOf(train("17 00:31"))))
        assertNull(quiet("16 14:00", covers = "16 17:59").closing(listOf(train("16 14:10"))), "a quiet branch line")
        assertNull(quiet("17 03:30", covers = "17 07:29").closing(listOf(train("17 03:50"))), "the new day has begun")
    }

    @Test
    fun `a cancelled last train is not the last to leave`() {
        val rows = listOf(train("16 23:41"), train("17 00:15", status = RailStatus.CANCELLED))
        assertEquals("No more trains tonight", quiet("16 23:10", covers = "17 03:09").closing(rows))
        assertEquals("No more trains tonight", quiet("16 23:10", covers = "17 03:09").closing(rows.drop(1)), "nothing left running")
        assertNull(quiet("16 23:10", covers = "17 03:09").closing(emptyList()), "an empty board has its own words")
    }

    // ── Nothing at all ──────────────────────────────────────────────────────

    @Test
    fun `an empty board says for how long`() {
        assertEquals("No more trains tonight", quiet("17 01:26", covers = "17 05:25").empty()!!.title)
        assertEquals(listOf("The next one will show here"), quiet("17 01:26", covers = "17 05:25").empty()!!.detailLines)
        assertEquals("No trains in the next 4 hours", quiet("16 11:00", covers = "16 14:53").empty()!!.title)
        assertEquals("No trains in the next 2 hours", quiet("16 11:00", covers = "16 13:00").empty()!!.title)
    }

    @Test
    fun `what was known runs out`() {
        assertEquals("No trains in the next hour", quiet("16 13:50", covers = "16 14:53").empty()!!.title)
        assertNull(quiet("16 14:20", covers = "16 14:53").empty())
        assertNull(quiet("16 15:00", covers = "16 14:53").empty())
        assertNull(quiet("17 01:26").empty(), "never told")
    }

    @Test
    fun `the words are the served ones`() {
        val q = RailQuiet(at("17 01:26"), at("17 05:25"), mapOf("board.rail.night" to "Service is over", "board.rail.wait" to "First train {time}", "board.rail.next" to " "))
        assertEquals("Service is over", q.empty()!!.title)
        assertEquals(listOf(RailQuiet.NEXT), q.empty()!!.detailLines, "a blank one is no words at all")
        assertEquals("First train 04:56", q.waits(listOf(train("17 04:56"))).values.single())
    }

    @Test
    fun `a wait is said in hours once it is hours`() {
        assertEquals(listOf("12 min", "59 min", "1h", "1h 15m", "3h 40m"), listOf(12, 59, 60, 75, 220).map(RailQuiet::span))
    }

    // ── On the pages ────────────────────────────────────────────────────────

    private fun words(page: List<Row>) = page.drop(1).map { (it as Row.Departure).let { d -> d.rail?.scheduled ?: d.destination } }

    @Test
    fun `each company's page speaks for its own trains`() {
        val rows = listOf(
            train("17 01:32", "Three Bridges", op = "TL"), train("17 01:44", "Bedford", op = "TL"),
            train("17 05:12", "Sheffield", op = "EM"), train("17 05:20", "Nottingham", op = "EM"),
        )
        val pages = PlatformPages.split(RailPages.paged(rows, quiet = quiet("17 01:26")))
        assertEquals(listOf("East Midlands Railway", "Thameslink"), pages.map { PlatformPages.title(it) })
        assertEquals(listOf("No trains until 05:12", "05:12", "05:20"), words(pages[0]))
        assertEquals(listOf("01:32", "01:44"), words(pages[1]))
        assertEquals("05:12", RailPages.nextOn(pages[0])!!.scheduled, "a note is not a train")
    }

    @Test
    fun `the end of service is the last line, in the dim of a train that has gone`() {
        val rows = listOf(train("16 23:41"), train("17 00:15"))
        val page = RailPages.paged(rows, quiet = quiet("16 23:10", covers = "17 03:09"))
        assertEquals(listOf("23:41", "00:15", "No more trains tonight"), words(page))
        assertEquals(true, (page.last() as Row.Departure).departed)
        assertEquals(listOf("23:41"), words(RailPages.paged(rows, perPage = 1, quiet = quiet("16 23:10", covers = "17 03:09"))), "cut short: not the last")
        assertEquals(listOf("23:41", "00:15"), words(RailPages.paged(rows)), "no notes where nobody asked")
        assertEquals("No more trains tonight", (RailPages.listed(rows, quiet("16 23:10", covers = "17 03:09")).last() as Row.Departure).destination)
    }

    @Test
    fun `a wrong clock or a board from another day is not a wait of years`() {
        // A Fold set to 2 January 2020 read "No trains until 13:20, 61031h 52m away" (2026-12-21).
        val q = RailQuiet(at("17 13:28") - 7L * 365 * 24 * 3_600_000L)
        val rows = listOf(train("21 13:20"), train("21 13:50"))
        assertEquals(emptyMap(), q.waits(rows))
        assertNull(q.away(rows[0]))
    }

    /** UX review, 2026-12-25: an empty board on a no-service day says so, not "the next one will show here". */
    @Test
    fun anEmptyBoardSaysTheStationsNoticeAboutItsTrainsWhereItFits() {
        val noService = "There is no service across the National Rail network today, Friday 25 December."
        val escalator = "The escalator from platform A is currently unavailable."
        assertTrue(com.stationly.core.util.RailNotice.isService(noService))
        assertFalse(com.stationly.core.util.RailNotice.isService(escalator))
        assertEquals(noService, com.stationly.core.util.RailNotice.service(listOf(escalator, noService)))
        assertNull(com.stationly.core.util.RailNotice.service(listOf(escalator)), "a lift or an escalator never stands in")

        val copy = quiet("16 11:00", covers = "16 14:53").empty(noService)!!
        assertEquals("No trains in the next 4 hours", copy.title)
        assertEquals(listOf("The next one will show here"), copy.detailLines, "the widgets, which have no rows for it, are unchanged")
        // A wide board: the notice, wrapped into the three rows under the title.
        val wide = copy.rows { it.length <= 40 }
        assertTrue(wide.size in 2..3, "wrapped: $wide")
        assertEquals(noService.trimEnd('.'), wide.joinToString(" "))
        // Too narrow for all of it: the plain line (wrapped, as every narrow
        // board wraps it), never half a notice.
        assertEquals("The next one will show here", copy.rows { it.length <= 12 }.joinToString(" "))
        // Only its first sentence: the news, not where to read more.
        val twoSentences = quiet("16 11:00", covers = "16 14:53").empty("$noService For more information please check the National Rail website.")!!
        assertEquals(noService.trimEnd('.'), twoSentences.rows { it.length <= 40 }.joinToString(" "))
        // No notice: as before.
        assertNull(quiet("16 11:00", covers = "16 14:53").empty()!!.notice)
        assertEquals(listOf("Strike action today", "Check before you travel"),
            com.stationly.core.util.RailNotice.sentences("Strike action today. Check before you travel."))
    }
}
