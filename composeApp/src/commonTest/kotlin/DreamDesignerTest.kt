package com.stationly.app.ui.dream.designer

import com.stationly.app.ui.dream.DreamLayout
import com.stationly.app.ui.dream.resolveBoardStations
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The screensaver designer's rules (docs/SCREENSAVER_DESIGNER_PLAN.md §18).
 * Screens are in dp after the dream's 12 dp edge on each side:
 * phone on its side 860 x 388, phone upright 388 x 891, open Fold 817 x 677,
 * tablet on its side 1256 x 776.
 */
class DreamLayoutsTest {

    @Test
    fun `ids are unique and the classic two come first`() {
        val ids = DreamLayouts.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(listOf(DreamLayouts.ONE_BOARD, DreamLayouts.CLOCK_AND_BOARD), ids.take(2))
    }

    @Test
    fun `every form of every layout covers its grid exactly once`() {
        for (def in DreamLayouts.all) for (shape in ScreenShape.entries) {
            val form = def.formFor(shape)
            val where = "${def.id} ${shape.name}"
            assertEquals(def.spaceCount, form.cells.size, "$where: one cell per space")
            assertEquals(form.cols, form.colWeights.size, "$where: column weights")
            assertEquals(form.rows, form.rowWeights.size, "$where: row weights")
            val seen = mutableSetOf<Pair<Int, Int>>()
            for (c in form.cells) for (x in c.col until c.col + c.colSpan) for (y in c.row until c.row + c.rowSpan) {
                assertTrue(x in 0 until form.cols && y in 0 until form.rows, "$where: cell out of the grid")
                assertTrue(seen.add(x to y), "$where: two spaces share a cell")
            }
            assertEquals(form.cols * form.rows, seen.size, "$where: a gap in the grid")
        }
    }

    @Test
    fun `an unknown id reads as clock and board`() {
        assertEquals(DreamLayouts.CLOCK_AND_BOARD, DreamLayouts.byId("from_a_newer_app").id)
        assertEquals(DreamLayouts.CLOCK_AND_BOARD, DreamLayouts.byId(null).id)
    }
}

class DreamFitTest {

    private fun fits(id: String, w: Float, h: Float, d: Distance = Distance.ARM, font: Float = 1f) =
        DreamFit.fits(DreamLayouts.byId(id), w, h, d, font)

    @Test
    fun `screen shapes`() {
        assertEquals(ScreenShape.WIDE, ScreenShape.of(860f, 388f))
        assertEquals(ScreenShape.SQUARE, ScreenShape.of(817f, 677f))
        assertEquals(ScreenShape.TALL, ScreenShape.of(388f, 891f))
        assertEquals(ScreenShape.SQUARE, ScreenShape.of(500f, 500f))
    }

    @Test
    fun `rects fill the area with the gap between`() {
        val r = DreamFit.rects(DreamLayouts.byId("two_side").wide, 860f, 388f, 8f)
        assertEquals(2, r.size)
        assertEquals(426f, r[0].w, 0.01f)
        assertEquals(434f, r[1].x, 0.01f)
        assertEquals(860f, r[1].x + r[1].w, 0.01f)
        // A space spanning two cells takes the gap between them too.
        val big = DreamFit.rects(DreamLayouts.byId("big_two_small").wide, 860f, 388f, 8f)[0]
        assertEquals(388f, big.h, 0.01f)
    }

    @Test
    fun `phone on its side`() {
        assertTrue(fits("two_side", 860f, 388f))
        assertTrue(fits("two_stacked", 860f, 388f))
        assertTrue(fits("four_grid", 860f, 388f))
        assertTrue(fits("clock_and_four", 860f, 388f))
        // Its two small boards are 132 dp tall: not three departures.
        assertFalse(fits("clock_big_two", 860f, 388f))
    }

    @Test
    fun `two stacked goes side by side on its side and stacks upright`() {
        val def = DreamLayouts.byId("two_stacked")
        assertEquals(1, def.formFor(ScreenShape.WIDE).rows)
        assertEquals(2, def.formFor(ScreenShape.TALL).rows)
    }

    @Test
    fun `phone upright fits stacks, not a grid`() {
        assertTrue(fits("two_side", 388f, 891f)) // stacked when upright
        assertFalse(fits("four_grid", 388f, 891f)) // 190 dp wide boards
    }

    @Test
    fun `open foldable and tablet`() {
        assertTrue(fits("clock_and_four", 817f, 677f))
        assertTrue(fits("four_grid", 1256f, 776f, Distance.ROOM))
    }

    @Test
    fun `across the room needs bigger spaces and no more than four`() {
        assertTrue(fits("two_side", 860f, 388f, Distance.ROOM))
        // On its side, "Two stacked" goes side by side, so it fits as two_side does.
        assertTrue(fits("two_stacked", 860f, 388f, Distance.ROOM))
        assertFalse(fits("clock_and_four", 1256f, 776f, Distance.ROOM))
    }

    @Test
    fun `a large font gets fewer layouts, not cut text`() {
        assertTrue(fits("three_row", 860f, 388f, font = 1f))
        assertFalse(fits("three_row", 860f, 388f, font = 1.3f))
        assertFalse(fits("four_grid", 860f, 388f, font = 2f))
    }

    @Test
    fun `the classic two are offered everywhere`() {
        assertTrue(fits(DreamLayouts.ONE_BOARD, 200f, 120f, Distance.ROOM, 2f))
        assertTrue(fits(DreamLayouts.CLOCK_AND_BOARD, 200f, 120f, Distance.ROOM, 2f))
    }

    @Test
    fun `board text never outgrows three departures`() {
        val rects = listOf(SpaceRect(0f, 0f, 426f, 190f), SpaceRect(0f, 0f, 1200f, 760f), SpaceRect(0f, 0f, 300f, 170f))
        for (r in rects) for (d in Distance.entries) for (font in listOf(1f, 1.3f, 2f)) {
            val t = DreamFit.boardTextScale(r, d, font)
            assertTrue(t <= maxOf(DreamFit.boardRoom(r, font), 0.6f) + 1e-4f, "$r $d $font: $t")
        }
        // A big space grows the text, up to 1.6 times.
        assertEquals(1.6f, DreamFit.boardTextScale(SpaceRect(0f, 0f, 1200f, 760f), Distance.ARM, 1f), 0.001f)
    }

    @Test
    fun `served fit numbers are clamped`() {
        val c = FitConfig.from(mapOf("dream.fit.board_min_height_dp" to "5", "dream.distance.room_factor" to "NaN"))
        assertEquals(120f, c.boardMinHeightDp)
        assertEquals(1.6f, c.roomFactor)
    }
}

class DreamSetupMigrationTest {

    @Test
    fun `clock and board migrates to a clock and a board at the chosen station`() {
        val s = DreamSetup.fromLegacy(DreamLayout.CLOCK_AND_BOARD, "940GZZLUKSX")
        assertEquals(DreamLayouts.CLOCK_AND_BOARD, s.layoutId)
        assertEquals(listOf(SpaceKind.CLOCK, SpaceKind.BOARD), s.spaces.map { it.spaceKind })
        assertEquals("940GZZLUKSX", s.spaces[1].stationId)
    }

    @Test
    fun `fullscreen board migrates to one board`() {
        val s = DreamSetup.fromLegacy(DreamLayout.FULLSCREEN_BOARD, "940GZZLUKSX")
        assertEquals(DreamLayouts.ONE_BOARD, s.layoutId)
        assertEquals(listOf(DreamSpace("board", "940GZZLUKSX")), s.spaces)
    }

    @Test
    fun `no station chosen stays automatic`() {
        assertNull(DreamSetup.fromLegacy(DreamLayout.FULLSCREEN_BOARD, null).spaces[0].stationId)
        assertNull(DreamSetup.fromLegacy(DreamLayout.FULLSCREEN_BOARD, "").spaces[0].stationId)
    }

    @Test
    fun `the old keys written alongside describe the nearest old layout`() {
        val four = DreamSetupEdits.withLayout(DreamSetup(), DreamLayouts.byId("clock_and_four"))
            .let { DreamSetupEdits.withSpace(it, 2, DreamSpace("board", "B")) }
        assertEquals(DreamLayout.CLOCK_AND_BOARD, four.legacyLayout())
        assertNull(four.legacyStationId()) // the first board is automatic
        assertEquals(DreamLayout.FULLSCREEN_BOARD, DreamSetup.fromLegacy(DreamLayout.FULLSCREEN_BOARD, "A").legacyLayout())
        assertEquals("A", DreamSetup.fromLegacy(DreamLayout.FULLSCREEN_BOARD, "A").legacyStationId())
    }

    @Test
    fun `json round trip`() {
        val s = DreamSetup(
            layoutId = "four_grid",
            spaces = listOf(DreamSpace("board", "A"), DreamSpace("clock"), DreamSpace("board", "B"), DreamSpace("board")),
            distance = "room",
        )
        assertEquals(s, DreamSetup.fromJson(s.toJson()))
    }

    @Test
    fun `a setup from a newer app still reads`() {
        val raw = """{"version":3,"layoutId":"custom","spaces":[{"kind":"leave","stationId":"A","walk":4}],"schedule":[]}"""
        val s = DreamSetup.fromJson(raw)!!
        assertEquals(DreamLayouts.CLOCK_AND_BOARD, s.layoutId)
        assertEquals(2, s.spaces.size)
        assertEquals(SpaceKind.CLOCK, s.spaces[0].spaceKind) // unknown kind reads as a clock
    }

    @Test
    fun `broken or missing json migrates instead`() {
        assertNull(DreamSetup.fromJson(null))
        assertNull(DreamSetup.fromJson(""))
        assertNull(DreamSetup.fromJson("{not json"))
    }

    @Test
    fun `normalised pads and trims to the layout's spaces`() {
        val short = DreamSetup(layoutId = "four_grid", spaces = listOf(DreamSpace("board", "A"))).normalised()
        assertEquals(4, short.spaces.size)
        assertEquals("A", short.spaces[0].stationId)
        val long = DreamSetup(layoutId = DreamLayouts.ONE_BOARD, spaces = List(3) { DreamSpace("board", "$it") }).normalised()
        assertEquals(listOf(DreamSpace("board", "0")), long.spaces)
    }
}

class DreamSetupEditsTest {

    @Test
    fun `changing layout keeps the chosen stations in order`() {
        val start = DreamSetup.fromLegacy(DreamLayout.CLOCK_AND_BOARD, "A")
        val four = DreamSetupEdits.withLayout(start, DreamLayouts.byId("four_grid"))
        assertEquals(listOf("A", null, null, null), four.spaces.map { it.stationId })
        val back = DreamSetupEdits.withLayout(four, DreamLayouts.byId(DreamLayouts.CLOCK_AND_BOARD))
        assertEquals(listOf(SpaceKind.CLOCK, SpaceKind.BOARD), back.spaces.map { it.spaceKind })
        assertEquals("A", back.spaces[1].stationId)
    }

    @Test
    fun `a station shows in one space only`() {
        val four = DreamSetupEdits.withLayout(DreamSetup.fromLegacy(DreamLayout.CLOCK_AND_BOARD, "A"), DreamLayouts.byId("four_grid"))
        val moved = DreamSetupEdits.withSpace(four, 2, DreamSpace("board", "A"))
        assertEquals(listOf(null, null, "A", null), moved.spaces.map { it.stationId })
    }

    @Test
    fun `a space that stops being a board forgets its station`() {
        val four = DreamSetupEdits.withLayout(DreamSetup.fromLegacy(DreamLayout.CLOCK_AND_BOARD, "A"), DreamLayouts.byId("four_grid"))
        val clock = DreamSetupEdits.withSpace(four, 0, DreamSpace("clock", "A"))
        assertEquals(SpaceKind.CLOCK, clock.spaces[0].spaceKind)
        assertNull(clock.spaces[0].stationId)
    }

    @Test
    fun `classic layouts keep their spaces`() {
        assertTrue(DreamSetupEdits.kindsFor(DreamLayouts.ONE_BOARD).isEmpty())
        assertEquals(listOf(SpaceKind.BOARD, SpaceKind.CLOCK), DreamSetupEdits.kindsFor("four_grid"))
    }

    @Test
    fun `a weather space from an early build reads as the clock, which carries the weather`() {
        assertEquals(SpaceKind.CLOCK, DreamSpace("weather").spaceKind)
    }
}

class DreamStationRuleTest {

    @Test
    fun `chosen stations keep their spaces, the rest fill in home order`() {
        assertEquals(listOf("C", "A", "B"), resolveBoardStations(listOf("C", null, null), listOf("A", "B", "C")))
    }

    @Test
    fun `the same station twice shows once`() {
        assertEquals(listOf("A", "B"), resolveBoardStations(listOf("A", "A"), listOf("A", "B")))
    }

    @Test
    fun `a deleted station is replaced, and none left means null`() {
        assertEquals(listOf("A", null), resolveBoardStations(listOf("gone", null), listOf("A")))
        assertEquals(listOf(null), resolveBoardStations(listOf(null), emptyList()))
    }
}

class DreamBurnInTest {

    @Test
    fun `a setup saved with the dropped night plan still reads`() {
        val raw = """{"version":1,"layoutId":"two_side","spaces":[{"kind":"board","stationId":"A"},{"kind":"board"}],"night":{"enabled":true,"fromMinute":1380,"toMinute":360}}"""
        val s = DreamSetup.fromJson(raw)!!
        assertEquals("two_side", s.layoutId)
        assertEquals(listOf("A", null), DreamSetupEdits.boardStations(s))
    }

    @Test
    fun `burn in moves round a small circle, once a period`() {
        val b = BurnIn(shiftDp = 6f, periodMs = 120_000L)
        val seen = (0 until 8).map { b.offsetAt(it * 120_000L) }
        seen.forEach { (x, y) -> assertTrue(abs(sqrt(x * x + y * y) - 6f) < 0.01f) }
        assertEquals(8, seen.map { (x, y) -> (x * 10).toInt() to (y * 10).toInt() }.toSet().size)
        assertEquals(b.offsetAt(0L), b.offsetAt(119_999L))
        assertEquals(0f to 0f, BurnIn(shiftDp = 0f).offsetAt(500_000L))
    }

    @Test
    fun `served burn in numbers are clamped`() {
        val b = BurnIn.from(mapOf("dream.burnin.shift_dp" to "40", "dream.burnin.period_s" to "1"))
        assertEquals(12f, b.shiftDp)
        assertEquals(60_000L, b.periodMs)
    }

    @Test
    fun `dialling to one station and back keeps the other stations`() {
        val four = DreamSetup(layoutId = "four_grid", spaces = listOf("A", "B", "C", "D").map { DreamSpace("board", it) })
        var pool = DreamSetupEdits.mergePool(four, emptyList())
        val one = DreamSetupEdits.withLayoutKeeping(four, DreamLayouts.byId(DreamLayouts.ONE_BOARD), pool)
        assertEquals(listOf("A"), DreamSetupEdits.boardStations(one))
        pool = DreamSetupEdits.mergePool(one, pool)
        val back = DreamSetupEdits.withLayoutKeeping(one, DreamLayouts.byId("four_grid"), pool)
        assertEquals(listOf("A", "B", "C", "D"), DreamSetupEdits.boardStations(back))
    }

    @Test
    fun `phones design upright, tablets and open foldables on their side`() {
        // Pixel 10 Pro Fold folded, upright and turned: a phone either way round.
        assertEquals(PreviewTurn.UPRIGHT, PreviewTurn.smartDefault(443f, 970f))
        assertEquals(PreviewTurn.UPRIGHT, PreviewTurn.smartDefault(970f, 443f))
        // The same phone open, and an 11 inch tablet.
        assertEquals(PreviewTurn.LANDSCAPE, PreviewTurn.smartDefault(673f, 841f))
        assertEquals(PreviewTurn.LANDSCAPE, PreviewTurn.smartDefault(1280f, 800f))
    }

    @Test
    fun `a turn chosen on the phone screen is not used on the big screen`() {
        assertEquals("phone", DeviceSize.of(443f, 970f).key)
        assertEquals("large", DeviceSize.of(673f, 841f).key)
    }

    @Test
    fun `a few layouts, never more stations than the user has`() {
        fun ids(shape: ScreenShape, n: Int, keep: String? = null) = DreamLayouts.picksFor(shape, n, keep).map { it.id }
        assertEquals(listOf("one_board", "clock_and_board", "two_stacked"), ids(ScreenShape.TALL, 2))
        assertEquals(listOf("one_board", "clock_and_board", "two_side"), ids(ScreenShape.WIDE, 2))
        assertEquals(listOf("one_board", "clock_and_board"), ids(ScreenShape.TALL, 0))
        assertEquals(5, ids(ScreenShape.SQUARE, 9).size)
        // What is on screen now always stays, in its twin's place if it has one.
        assertEquals(listOf("one_board", "clock_and_board", "two_side"), ids(ScreenShape.TALL, 2, keep = "two_side"))
        assertTrue("clock_three" in ids(ScreenShape.TALL, 2, keep = "clock_three"))
    }

    @Test
    fun `design yours starts and stops at what the stations can fill`() {
        assertEquals(listOf(1, 1), DreamLayouts.customStart(1))
        assertEquals(listOf(1, 2), DreamLayouts.customStart(4))
        assertEquals(3, DreamLayouts.customMaxSpaces(2))
        assertEquals(2, DreamLayouts.customMaxSpaces(0))
        assertEquals(6, DreamLayouts.customMaxSpaces(12))
    }

    @Test
    fun `design yours lays rows out evenly and keeps within bounds`() {
        val def = DreamLayouts.custom(listOf(1, 2))
        assertEquals(listOf(SpaceKind.CLOCK, SpaceKind.BOARD, SpaceKind.BOARD), def.defaults)
        val form = def.formFor(ScreenShape.TALL)
        assertEquals(2, form.cols)
        assertEquals(listOf(Cell(0, 0, 2, 1), Cell(0, 1), Cell(1, 1)), form.cells)
        assertEquals(listOf(3, 3), DreamLayouts.cleanRows(listOf(5, 3, 2, 1)))
        assertEquals(DreamLayouts.CUSTOM_START, DreamLayouts.cleanRows(null))
        // Wide, rows are columns: two columns, one of two and one of three.
        val wide = DreamLayouts.custom(listOf(2, 3)).formFor(ScreenShape.WIDE)
        assertEquals(2, wide.cols)
        assertEquals(6, wide.rows)
        assertEquals(6, DreamLayouts.custom(listOf(2, 3)).formFor(ScreenShape.TALL).cols)
    }

    @Test
    fun `reshaping your own layout keeps what each space showed`() {
        val start = DreamSetupEdits.withLayout(DreamSetup(spaces = listOf(DreamSpace("board", "A"))), DreamLayouts.custom(null))
        assertEquals(DreamLayouts.CUSTOM, start.layoutId)
        val more = DreamSetupEdits.withCustomRows(start, listOf(1, 3), pool = listOf("A", "B", "C"))
        assertEquals(4, more.spaces.size)
        assertEquals(start.spaces, more.spaces.take(3))
        assertEquals("B", more.spaces[3].stationId)
        // Saved and read back, and still there after picking another layout.
        assertEquals(more, DreamSetup.fromJson(more.toJson()))
        val away = DreamSetupEdits.withLayout(more, DreamLayouts.byId("four_grid"))
        assertEquals(listOf(1, 3), away.customRows)
        // "custom" stays reserved for the free grid, and reads as Clock and board here.
        assertEquals(DreamLayouts.CLOCK_AND_BOARD, DreamLayouts.byId("custom").id)
    }

    private fun custom(rows: List<Int>, vararg spaces: DreamSpace) =
        DreamSetup(layoutId = DreamLayouts.CUSTOM, customRows = rows, spaces = spaces.toList())
    private val clock = DreamSpace("clock")
    private fun b(id: String) = DreamSpace("board", id)

    @Test
    fun `reshaping changes only the row that changed`() {
        // Removing the clock row on top: the clock goes, every station stays.
        val noClock = DreamSetupEdits.withCustomRows(
            custom(listOf(1, 2, 2), clock, b("A"), b("B"), b("C"), b("D")), listOf(2, 2), pool = emptyList(),
        )
        assertEquals(listOf(b("A"), b("B"), b("C"), b("D")), noClock.spaces)
        // The first row down to one: that row loses its own last space (B).
        val fewer = DreamSetupEdits.withCustomRows(
            custom(listOf(2, 2), b("A"), b("B"), b("C"), b("D")), listOf(1, 2), pool = emptyList(),
        )
        assertEquals(listOf(b("A"), b("C"), b("D")), fewer.spaces)
        // A middle row removed: its own spaces go.
        val middle = DreamSetupEdits.withCustomRows(
            custom(listOf(1, 2, 1), clock, b("A"), b("B"), b("C")), listOf(1, 1), pool = emptyList(),
        )
        assertEquals(listOf(clock, b("C")), middle.spaces)
        // A row added at the end takes the next spare station.
        val added = DreamSetupEdits.withCustomRows(
            custom(listOf(2), b("A"), b("B")), listOf(2, 1), pool = listOf("A", "B", "C"),
        )
        assertEquals(listOf(b("A"), b("B"), b("C")), added.spaces)
        // A row grown in the middle: the new space lands in that row.
        val grown = DreamSetupEdits.withCustomRows(
            custom(listOf(1, 1), b("A"), b("B")), listOf(2, 1), pool = listOf("A", "B", "C"),
        )
        assertEquals(listOf(b("A"), b("C"), b("B")), grown.spaces)
        // Equal rows: the row the editor names is the one removed.
        val equal = custom(listOf(2, 2, 2), b("A"), b("B"), b("C"), b("D"), b("E"), b("F"))
        assertEquals(
            listOf(b("A"), b("B"), b("C"), b("D")),
            DreamSetupEdits.withCustomRows(equal, listOf(2, 2), pool = emptyList(), removedRow = 2).spaces,
        )
        assertEquals(
            listOf(b("C"), b("D"), b("E"), b("F")),
            DreamSetupEdits.withCustomRows(equal, listOf(2, 2), pool = emptyList(), removedRow = 0).spaces,
        )
    }
}

