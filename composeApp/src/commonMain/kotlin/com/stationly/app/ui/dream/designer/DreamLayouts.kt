package com.stationly.app.ui.dream.designer

/**
 * The ready-made screensaver layouts. Plan: docs/SCREENSAVER_DESIGNER_PLAN.md §4.
 *
 * A layout is a grid with numbered spaces. Space N is the same space in every
 * form, so what the user put in it survives a foldable opening or a tablet
 * turning: only where it sits changes.
 *
 * Layouts are code. Their names and descriptions are served
 * (`dream.layout.<id>.name`, `.desc`) with the text here as the fallback.
 * Ids are stored in setups: never rename or reuse one, only add.
 */
data class DreamLayoutDef(
    val id: String,
    val name: String,
    val description: String,
    /** What each space shows until the user changes it. Its size is the number of spaces. */
    val defaults: List<SpaceKind>,
    val wide: GridForm,
    val square: GridForm,
    val tall: GridForm,
    /** Spaces per row, top to bottom, for the user's own layout; null for a ready-made one. */
    val customRows: List<Int>? = null,
) {
    fun formFor(shape: ScreenShape): GridForm = when (shape) {
        ScreenShape.WIDE -> wide
        ScreenShape.SQUARE -> square
        ScreenShape.TALL -> tall
    }

    val spaceCount: Int get() = defaults.size
    val boardSpaces: Int get() = defaults.count { it == SpaceKind.BOARD }
}

/** One space's cells: top-left cell and how many cells it covers. */
data class Cell(val col: Int, val row: Int, val colSpan: Int = 1, val rowSpan: Int = 1)

/**
 * A grid of [cols] x [rows] cells, one [Cell] per space. Column and row
 * weights let a layout keep a ratio (the clock's 30 percent) without a grid of
 * ten columns.
 */
data class GridForm(
    val cols: Int,
    val rows: Int,
    val cells: List<Cell>,
    val colWeights: List<Float> = List(cols) { 1f },
    val rowWeights: List<Float> = List(rows) { 1f },
)

/** Screen shape by width over height (§5.1). */
enum class ScreenShape {
    WIDE, SQUARE, TALL;

    companion object {
        /** Wide from 1.3, tall under 0.77, square between: an open foldable is square. */
        fun of(widthDp: Float, heightDp: Float): ScreenShape {
            if (heightDp <= 0f) return WIDE
            val r = widthDp / heightDp
            return when {
                r >= 1.3f -> WIDE
                r < 0.77f -> TALL
                else -> SQUARE
            }
        }
    }
}

object DreamLayouts {
    const val ONE_BOARD = "one_board"
    const val CLOCK_AND_BOARD = "clock_and_board"
    const val CUSTOM = "custom_rows"  // "custom" is kept for the free grid of plan §12

    /** Where "Design yours" starts: the clock across the top, two stations under it. */
    val CUSTOM_START = listOf(1, 2)
    const val CUSTOM_MAX_ROWS = 3
    const val CUSTOM_MAX_PER_ROW = 3
    const val CUSTOM_MAX_SPACES = 6

    /** [rows] made safe: 1 to 3 rows of 1 to 3 spaces, 6 at most in all. */
    fun cleanRows(rows: List<Int>?): List<Int> {
        val out = mutableListOf<Int>()
        for (n in (rows?.takeIf { it.isNotEmpty() } ?: CUSTOM_START).take(CUSTOM_MAX_ROWS)) {
            val room = CUSTOM_MAX_SPACES - out.sum()
            if (room <= 0) break
            out += n.coerceIn(1, CUSTOM_MAX_PER_ROW).coerceAtMost(room)
        }
        return out
    }

    /**
     * The user's own layout: rows stacked top to bottom, each split evenly.
     * The same on every shape, because it is drawn for the screen it is on.
     * A lone space on top of other rows starts as the clock, the rest boards.
     */
    fun custom(rows: List<Int>?): DreamLayoutDef {
        val r = cleanRows(rows)
        val cols = r.fold(1) { acc, n -> lcm(acc, n) }
        val cells = r.flatMapIndexed { y, n -> List(n) { x -> Cell(x * (cols / n), y, cols / n, 1) } }
        val form = GridForm(cols, r.size, cells)
        val clockFirst = r.size > 1 && r[0] == 1
        val defaults = List(r.sum()) { i -> if (i == 0 && clockFirst) C else B }
        // On a wide screen each row is a column, left to right, its spaces
        // one above the other (owner, 2026-12-05): clock over two rows of
        // two turns into the clock on the left and the four in a square on
        // the right, as "Clock and four" does. Each space keeps its place in
        // the order, so it shows the same thing either way round. A lone
        // clock column is narrower, as a clock row is shorter.
        val tallest = r.fold(1) { acc, n -> lcm(acc, n) }
        val wide = GridForm(
            r.size, tallest,
            r.flatMapIndexed { x, n -> List(n) { y -> Cell(x, y * (tallest / n), 1, tallest / n) } },
            colWeights = r.mapIndexed { i, _ -> if (i == 0 && clockFirst) 0.6f else 1f },
        )
        return DreamLayoutDef(
            id = CUSTOM, name = "Design yours", description = "Split the screen your way",
            defaults = defaults, wide = wide, square = form, tall = form, customRows = r,
        )
    }

    private fun lcm(a: Int, b: Int): Int { var x = a; var y = b; while (y != 0) { val t = y; y = x % y; x = t }; return a / x * b }

    private val B = SpaceKind.BOARD
    private val C = SpaceKind.CLOCK

    private fun row(n: Int, weights: List<Float> = List(n) { 1f }) =
        GridForm(n, 1, List(n) { Cell(it, 0) }, colWeights = weights)

    private fun column(n: Int, weights: List<Float> = List(n) { 1f }) =
        GridForm(1, n, List(n) { Cell(0, it) }, rowWeights = weights)

    /** Two by two, spaces left to right, top to bottom. */
    private val twoByTwo = GridForm(2, 2, listOf(Cell(0, 0), Cell(1, 0), Cell(0, 1), Cell(1, 1)))

    val all: List<DreamLayoutDef> = listOf(
        // 1 and 2 are the two layouts the screensaver has always had. They are
        // first, keep their old look (DreamHost draws them with their own
        // renderers) and are offered on every screen.
        DreamLayoutDef(
            id = ONE_BOARD,
            name = "One board",
            description = "Just the departure board, filling the screen",
            defaults = listOf(B),
            wide = row(1), square = row(1), tall = row(1),
        ),
        DreamLayoutDef(
            id = CLOCK_AND_BOARD,
            name = "Clock and board",
            description = "Big clock with the departure board beside it",
            defaults = listOf(C, B),
            wide = row(2, listOf(0.30f, 0.70f)),
            square = column(2, listOf(0.35f, 0.65f)),
            tall = column(2, listOf(0.35f, 0.65f)),
        ),
        DreamLayoutDef(
            id = "two_side",
            name = "Two side by side",
            description = "Two stations next to each other",
            defaults = listOf(B, B),
            wide = row(2), square = row(2), tall = column(2),
        ),
        DreamLayoutDef(
            id = "two_stacked",
            name = "Two stacked",
            description = "Two stations, one above the other",
            defaults = listOf(B, B),
            // Stacked only where the screen is tall: turned on its side, the
            // two go side by side, or each board runs the full width with
            // nothing beside it (owner, 2026-12-05).
            wide = row(2), square = row(2), tall = column(2),
        ),
        DreamLayoutDef(
            id = "big_two_small",
            name = "One big, two small",
            description = "Your main station large, two more beside it",
            defaults = listOf(B, B, B),
            wide = GridForm(3, 2, listOf(Cell(0, 0, 2, 2), Cell(2, 0), Cell(2, 1))),
            square = GridForm(3, 2, listOf(Cell(0, 0, 2, 2), Cell(2, 0), Cell(2, 1))),
            tall = GridForm(2, 3, listOf(Cell(0, 0, 2, 2), Cell(0, 2), Cell(1, 2))),
        ),
        DreamLayoutDef(
            id = "three_row",
            name = "Three in a row",
            description = "Three stations, the same size",
            defaults = listOf(B, B, B),
            wide = row(3), square = column(3), tall = column(3),
        ),
        DreamLayoutDef(
            id = "four_grid",
            name = "Four",
            description = "Four stations in a two by two grid",
            defaults = listOf(B, B, B, B),
            wide = twoByTwo, square = twoByTwo, tall = twoByTwo,
        ),
        DreamLayoutDef(
            id = "clock_and_four",
            name = "Clock and four",
            description = "The clock with four stations",
            defaults = listOf(C, B, B, B, B),
            wide = GridForm(
                8, 2,
                listOf(Cell(0, 0, 2, 2), Cell(2, 0, 3, 1), Cell(5, 0, 3, 1), Cell(2, 1, 3, 1), Cell(5, 1, 3, 1)),
            ),
            square = clockOnTopOfFour,
            tall = clockOnTopOfFour,
        ),
        DreamLayoutDef(
            id = "clock_big_two",
            name = "Clock, one big and two small",
            description = "The clock across the top, your main station large",
            defaults = listOf(C, B, B, B),
            wide = clockBigTwo, square = clockBigTwo, tall = clockBigTwo,
        ),
        DreamLayoutDef(
            id = "clock_three",
            name = "Clock and three",
            description = "The clock with three stations",
            defaults = listOf(C, B, B, B),
            wide = GridForm(
                3, 2, listOf(Cell(0, 0, 3, 1), Cell(0, 1), Cell(1, 1), Cell(2, 1)),
                rowWeights = listOf(0.5f, 1f),
            ),
            square = GridForm(
                3, 2, listOf(Cell(0, 0, 3, 1), Cell(0, 1), Cell(1, 1), Cell(2, 1)),
                rowWeights = listOf(0.5f, 1f),
            ),
            tall = column(4, listOf(0.7f, 1f, 1f, 1f)),
        ),
    )

    private val clockOnTopOfFour: GridForm
        get() = GridForm(
            2, 3,
            listOf(Cell(0, 0, 2, 1), Cell(0, 1), Cell(1, 1), Cell(0, 2), Cell(1, 2)),
            rowWeights = listOf(0.6f, 1f, 1f),
        )

    private val clockBigTwo: GridForm
        get() = GridForm(
            2, 3,
            listOf(Cell(0, 0, 2, 1), Cell(0, 1, 1, 2), Cell(1, 1), Cell(1, 2)),
            rowWeights = listOf(0.8f, 1f, 1f),
        )

    /**
     * The few layouts worth showing this user on a screen of this [shape]
     * (owner, 2026-12-05: "don't show too many, keep the minimal ones, and if
     * a user has only 2 boards only show what fits 2").
     *
     * One layout per number of stations, up to the stations the user has
     * (at most four), plus the clock beside one board:
     *  - 1: one board, and the clock and board;
     *  - 2: two side by side, or stacked on a tall screen;
     *  - 3: one big and two small;
     *  - 4: four in a grid.
     * The clock-and-several layouts are left to "Design yours". The layout in
     * use ([keep]) is always there, standing in for a pick that would look
     * the same, so opening the screen never loses what is on it.
     */
    fun picksFor(shape: ScreenShape, stations: Int, keep: String? = null): List<DreamLayoutDef> {
        val n = stations.coerceIn(1, 4)
        val ids = buildList {
            add(ONE_BOARD); add(CLOCK_AND_BOARD)
            if (n >= 2) add(if (shape == ScreenShape.TALL) "two_stacked" else "two_side")
            if (n >= 3) add("big_two_small")
            if (n >= 4) add("four_grid")
        }.toMutableList()
        val kept = all.firstOrNull { it.id == keep }
        if (kept != null && kept.id !in ids) {
            val look = kept.formFor(shape) to kept.defaults
            val twin = ids.indexOfFirst { id -> byId(id).let { it.formFor(shape) to it.defaults } == look }
            if (twin >= 0) ids[twin] = kept.id else ids += kept.id
        }
        return all.filter { it.id in ids }
    }

    /** Where "Design yours" starts: the clock over two stations, or over one if that is all there is. */
    fun customStart(stations: Int): List<Int> = if (stations >= 2) CUSTOM_START else listOf(1, 1)

    /** Spaces "Design yours" may have: one per station and a clock, 2 to 6. */
    fun customMaxSpaces(stations: Int): Int = (stations + 1).coerceIn(2, CUSTOM_MAX_SPACES)

    /** An unknown id (from a newer app) reads as Clock and board. */
    fun byId(id: String?): DreamLayoutDef = all.firstOrNull { it.id == id } ?: all[1]

    /** Always offered, whatever the screen: the two layouts every user already had. */
    fun isClassic(id: String): Boolean = id == ONE_BOARD || id == CLOCK_AND_BOARD
}
