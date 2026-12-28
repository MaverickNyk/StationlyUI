package com.stationly.app.ui.dream.designer

import com.stationly.app.ui.dream.BoardDemand
import com.stationly.app.ui.dream.BoardLinePlan
import kotlin.math.roundToInt

/** A space's place on the screen, in dp from the top-left of the content area. */
data class SpaceRect(val x: Float, val y: Float, val w: Float, val h: Float)

/**
 * The numbers the fit rule runs on (§5.3). Constants first, served later under
 * `dream.fit.*` with safe bounds, so they can be tuned without a release.
 */
data class FitConfig(
    /** Header, three departures and the status strip, at text scale 1. */
    val boardMinHeightDp: Float = 164f,
    val boardMinWidthDp: Float = 260f,
    val clockMinWidthDp: Float = 120f,
    val clockMinHeightDp: Float = 80f,
    /** Text factor for "Across the room". */
    val roomFactor: Float = Distance.ROOM.factor,
) {
    companion object {
        fun from(strings: Map<String, String>): FitConfig {
            fun num(key: String, default: Float, min: Float, max: Float): Float =
                strings[key]?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(min, max) ?: default
            val d = FitConfig()
            return FitConfig(
                boardMinHeightDp = num("dream.fit.board_min_height_dp", d.boardMinHeightDp, 120f, 320f),
                boardMinWidthDp = num("dream.fit.board_min_width_dp", d.boardMinWidthDp, 180f, 480f),
                roomFactor = num("dream.distance.room_factor", d.roomFactor, 1.2f, 2.4f),
            )
        }
    }
}

/**
 * Which layouts suit a screen, where each space goes, and how big its text is.
 *
 * Pure arithmetic on dp, so phones, foldables and tablets are all unit tests:
 * there is no Android tablet here to try them on.
 */
object DreamFit {

    /** "Across the room" shows at most this many spaces: bigger text, fewer things. */
    const val ROOM_MAX_SPACES = 4

    /** Gap between spaces (§5.5): enough that boards side by side read as two (owner, 2026-12-05). */
    const val MIN_TEXT_SCALE = 0.6f

    fun gapDp(distance: Distance): Float = if (distance == Distance.ROOM) 18f else 14f

    fun factor(distance: Distance, config: FitConfig = FitConfig()): Float =
        if (distance == Distance.ROOM) config.roomFactor else 1f

    /**
     * Where each space of [form] goes in a [widthDp] x [heightDp] area, with
     * [gapDp] between neighbours. In the order of the form's cells, which is
     * the order of the setup's spaces.
     */
    fun rects(form: GridForm, widthDp: Float, heightDp: Float, gapDp: Float): List<SpaceRect> {
        val colSizes = sizes(form.colWeights, widthDp, gapDp)
        val rowSizes = sizes(form.rowWeights, heightDp, gapDp)
        fun start(sizes: List<Float>, index: Int) = sizes.take(index).sum() + gapDp * index
        fun span(sizes: List<Float>, from: Int, count: Int) =
            sizes.subList(from, from + count).sum() + gapDp * (count - 1)
        return form.cells.map { c ->
            SpaceRect(
                x = start(colSizes, c.col),
                y = start(rowSizes, c.row),
                w = span(colSizes, c.col, c.colSpan),
                h = span(rowSizes, c.row, c.rowSpan),
            )
        }
    }

    /**
     * [rects] closed up around what is in them, the group in the middle of
     * the [heightDp] room (owner, 2026-12-05: breathing room around the
     * screen, not gaps between the boards).
     *
     * [natural] is each space's own height (a board's lines), or null for a
     * space that takes what it is given (the clock, a space still loading).
     * A row is as tall as its tallest board; a board over several rows makes
     * them tall enough for it; a row with no board at all (the clock across
     * the top) is three quarters of a board row, up to the room it had.
     * Columns keep their widths. Pure, so it is a unit test.
     */
    fun pack(form: GridForm, rects: List<SpaceRect>, natural: List<Float?>, heightDp: Float, gapDp: Float): List<SpaceRect> {
        if (form.rows <= 0 || rects.isEmpty()) return rects
        val room = sizes(form.rowWeights, heightDp, gapDp)
        val rowH = FloatArray(form.rows)
        form.cells.forEachIndexed { i, c ->
            val n = natural.getOrNull(i) ?: return@forEachIndexed
            if (c.rowSpan == 1) rowH[c.row] = maxOf(rowH[c.row], n)
        }
        form.cells.forEachIndexed { i, c ->
            val n = natural.getOrNull(i) ?: return@forEachIndexed
            if (c.rowSpan > 1) {
                val rs = c.row until c.row + c.rowSpan
                val have = rs.sumOf { rowH[it].toDouble() }.toFloat() + gapDp * (c.rowSpan - 1)
                if (have < n) rs.forEach { rowH[it] += (n - have) / c.rowSpan }
            }
        }
        val boardRows = rowH.filter { it > 0f }
        val loose = if (boardRows.isEmpty()) null else boardRows.average().toFloat() * 0.75f
        for (r in 0 until form.rows) if (rowH[r] <= 0f) rowH[r] = loose?.let { minOf(it, room[r]) } ?: room[r]
        // Never more than the room: share any excess out by height.
        val total = rowH.sum() + gapDp * (form.rows - 1)
        val fit = heightDp - gapDp * (form.rows - 1)
        if (total > heightDp && fit > 0f) {
            val k = fit / rowH.sum()
            for (r in rowH.indices) rowH[r] *= k
        }
        val used = rowH.sum() + gapDp * (form.rows - 1)
        val top0 = ((heightDp - used) / 2f).coerceAtLeast(0f)
        fun top(r: Int) = top0 + (0 until r).sumOf { rowH[it].toDouble() }.toFloat() + gapDp * r
        return form.cells.mapIndexed { i, c ->
            val r = rects[i]
            val h = (c.row until c.row + c.rowSpan).sumOf { rowH[it].toDouble() }.toFloat() + gapDp * (c.rowSpan - 1)
            SpaceRect(r.x, top(c.row), r.w, h)
        }
    }

    /**
     * Each board's lines and height (dp) for a layout, decided once per
     * screen (owner, 2026-12-05). [rowOf] puts a board in its row (its
     * space's top and height, in tenths of a dp); boards in a row get the
     * same lines. When the rows are stacked one above another, the height
     * they have between them is shared by what each row's stations need
     * ([BoardLinePlan.share]); when a space spans rows (one big, two small),
     * each row keeps its own height, and the spanning board is as tall as the
     * boards stacked beside it: boards side by side match (owner, 2026-12-05),
     * and on its side "One big, two small" had St Pancras, three trains, at
     * half the height of the two boards next to it (2026-12-18).
     */
    fun shareLines(
        rowOf: Map<Int, Pair<Int, Int>>,
        demands: Map<Int, BoardDemand>,
    ): Map<Int, Pair<Int, Float>> {
        if (demands.isEmpty()) return emptyMap()
        val lineDp = demands.values.maxOf { it.lineDp }
        // The boards' strips as measured, and a hair over for rounding, so
        // a board never comes up a line short of what it was given.
        val chromeDp = demands.values.maxOf { it.chromeDp } + 1f
        val most = demands.values.maxOf { it.most }
        val rows = rowOf.values.distinct().sortedBy { it.first }
        fun top(r: Pair<Int, Int>) = r.first / 10f
        fun bottom(r: Pair<Int, Int>) = (r.first + r.second) / 10f
        fun height(r: Pair<Int, Int>) = r.second / 10f
        val needs = rows.map { r -> rowOf.filterValues { it == r }.keys.maxOf { demands.getValue(it).need } }
        fun roomIn(hDp: Float) = ((hDp - chromeDp) / lineDp + 0.001f).toInt().coerceAtLeast(1)
        val spans = rows.indices.any { a ->
            rows.indices.any { b -> a < b && top(rows[a]) < bottom(rows[b]) - 0.5f && top(rows[b]) < bottom(rows[a]) - 0.5f }
        }
        val lines = if (spans) {
            val own = rows.mapIndexed { k, r -> BoardLinePlan.share(listOf(needs[k]), roomIn(height(r)), most = most).single() }.toMutableList()
            rows.forEachIndexed { k, r ->
                // The rows that lie within this one, one above another.
                val stack = rows.indices.filter { j -> j != k && top(rows[j]) >= top(r) - 0.5f && bottom(rows[j]) <= bottom(r) + 0.5f }
                    .sortedBy { top(rows[it]) }
                if (stack.size < 2) return@forEachIndexed
                val gaps = stack.zipWithNext().sumOf { (a, b) -> (top(rows[b]) - bottom(rows[a])).coerceAtLeast(0f).toDouble() }.toFloat()
                val stackDp = stack.sumOf { (chromeDp + own[it] * lineDp).toDouble() }.toFloat() + gaps
                // Spare lines beyond its trains are unlit, as on any board with room.
                own[k] = maxOf(own[k], minOf(((stackDp - chromeDp) / lineDp + 0.001f).toInt(), roomIn(height(r))))
            }
            own
        } else {
            val total = ((rows.sumOf { height(it).toDouble() }.toFloat() - rows.size * chromeDp) / lineDp + 0.001f).toInt()
            BoardLinePlan.share(needs, total.coerceAtLeast(rows.size), most = most)
        }
        return rowOf.mapValues { (_, r) ->
            val k = rows.indexOf(r)
            lines[k] to (chromeDp + lines[k] * lineDp)
        }
    }

    /**
     * Where every space of [layout] lands on a [widthDp] by [heightDp]
     * screen, in dp from its top left, the way the screensaver lays it out
     * (edges, gaps, one text size, lines shared by need, rows packed and
     * centred), with each board asking for [boardNeed] lines. For drawings
     * of a layout (Design yours) and tests; the screensaver measures its
     * real boards instead.
     */
    fun layoutFor(
        layout: DreamLayoutDef,
        kinds: List<SpaceKind>,
        widthDp: Float,
        heightDp: Float,
        distance: Distance,
        fontScale: Float,
        boardNeed: (Int) -> Int = { 1 + 2 * (1 + BoardLinePlan.PER_PLATFORM) - 1 },
        config: FitConfig = FitConfig(),
    ): List<SpaceRect> {
        // The layout has the screen less the Stationly mark's strip (DreamMark).
        val roomDp = DreamMark.contentHeightDp(widthDp, heightDp)
        val ex = edgeDp(widthDp); val ey = edgeYDp(roomDp)
        val w = widthDp - 2 * ex; val h = roomDp - 2 * ey
        val form = layout.formFor(ScreenShape.of(w, h))
        val gap = gapDp(distance)
        val rects = rects(form, w, h, gap)
        val boards = rects.indices.filter { kinds.getOrElse(it) { SpaceKind.BOARD } == SpaceKind.BOARD }
        val natural: List<Float?> = if (boards.isEmpty()) rects.map { null } else {
            val ts = boards.minOf { boardTextScale(rects[it], distance, fontScale, config) }
            val line = 14f * ts * fontScale * 1.18f
            val rowOf = boards.associateWith { i -> rects[i].let { (it.y * 10).roundToInt() to (it.h * 10).roundToInt() } }
            val alloc = shareLines(rowOf, boards.associateWith { BoardDemand(boardNeed(it), line + 2f, line * 2.6f + 10f) })
            rects.indices.map { alloc[it]?.second }
        }
        return pack(form, rects, natural, h, gap).map { SpaceRect(it.x + ex, it.y + ey, it.w, it.h) }
    }

    /**
     * How many boards side by side stay readable on a [widthDp] wide screen:
     * a board needs [FitConfig.boardMinWidthDp] at the smallest text a board
     * is drawn at, for this distance and font (owner, 2026-12-05: three
     * across a phone is unreadable).
     */
    fun mostSideBySide(widthDp: Float, distance: Distance, fontScale: Float, config: FitConfig = FitConfig()): Int {
        val ex = edgeDp(widthDp); val gap = gapDp(distance)
        // The smallest a board is ever drawn: text at 0.6 of its row size.
        val need = config.boardMinWidthDp * MIN_TEXT_SCALE * factor(distance, config) * fontScale.coerceAtLeast(0.5f)
        return (1..DreamLayouts.CUSTOM_MAX_PER_ROW).lastOrNull { k -> (widthDp - 2 * ex - gap * (k - 1)) / k >= need } ?: 1
    }

    /**
     * How many boards one above the other stay readable on a [heightDp]
     * tall screen (a column of Design yours on a wide screen).
     */
    fun mostStacked(heightDp: Float, distance: Distance, fontScale: Float, config: FitConfig = FitConfig()): Int {
        val ey = edgeYDp(heightDp); val gap = gapDp(distance)
        val need = config.boardMinHeightDp * MIN_TEXT_SCALE * factor(distance, config) * fontScale.coerceAtLeast(0.5f)
        return (1..DreamLayouts.CUSTOM_MAX_PER_ROW).lastOrNull { k -> (heightDp - 2 * ey - gap * (k - 1)) / k >= need } ?: 1
    }

    /** Room left at a screen's left and right edges: a little more on a big screen. */
    fun edgeDp(sideDp: Float): Float = (sideDp * 0.035f).coerceIn(12f, 40f)

    /**
     * Room left above and below: small, because boards are only as tall as
     * their lines and the group sits in the middle, so the room shows by
     * itself when they are short. When they are not (four on a phone on its
     * side), the height goes to another row or two (owner, 2026-12-05).
     */
    fun edgeYDp(sideDp: Float): Float = (sideDp * 0.02f).coerceIn(6f, 20f)

    private fun sizes(weights: List<Float>, total: Float, gap: Float): List<Float> {
        val free = (total - gap * (weights.size - 1)).coerceAtLeast(0f)
        val sum = weights.sum().takeIf { it > 0f } ?: 1f
        return weights.map { free * it / sum }
    }

    /**
     * The largest board text scale at which a board in [rect] still shows its
     * header, three departures and its status strip. Text scale 1 is the
     * board's 14 sp row; system font size multiplies on top.
     */
    fun boardRoom(rect: SpaceRect, fontScale: Float, config: FitConfig = FitConfig()): Float {
        val f = fontScale.coerceAtLeast(0.5f)
        return minOf(rect.w / (config.boardMinWidthDp * f), rect.h / (config.boardMinHeightDp * f))
    }

    /**
     * The text scale a board in [rect] is drawn at: the distance's size, grown
     * on a big space (up to 1.6 times, like today's tablet rows), but never so
     * big that three departures no longer fit.
     */
    fun boardTextScale(rect: SpaceRect, distance: Distance, fontScale: Float, config: FitConfig = FitConfig()): Float {
        val want = factor(distance, config) * (minOf(rect.w, rect.h) / 400f).coerceIn(1f, 1.6f)
        return minOf(want, boardRoom(rect, fontScale, config)).coerceAtLeast(MIN_TEXT_SCALE)
    }

    /** Whether one space of [kind] is readable in [rect] (§5.3). */
    fun spaceFits(kind: SpaceKind, rect: SpaceRect, distance: Distance, fontScale: Float, config: FitConfig = FitConfig()): Boolean {
        val f = factor(distance, config) * fontScale.coerceAtLeast(0.5f)
        return when (kind) {
            SpaceKind.BOARD -> boardRoom(rect, fontScale, config) >= factor(distance, config)
            SpaceKind.CLOCK -> rect.w >= config.clockMinWidthDp * f && rect.h >= config.clockMinHeightDp * f
            SpaceKind.EMPTY -> true
        }
    }

    /**
     * Whether [layout] can be offered on this screen: every space readable at
     * this distance and font size, and not too many spaces for across the room.
     *
     * The two layouts every user already had are always offered: a screen that
     * cannot fit one board cannot fit anything, and nobody loses the layout
     * they were using.
     */
    fun fits(
        layout: DreamLayoutDef,
        widthDp: Float,
        heightDp: Float,
        distance: Distance,
        fontScale: Float,
        kinds: List<SpaceKind> = layout.defaults,
        config: FitConfig = FitConfig(),
    ): Boolean {
        if (DreamLayouts.isClassic(layout.id)) return true
        if (distance == Distance.ROOM && layout.spaceCount > ROOM_MAX_SPACES) return false
        val form = layout.formFor(ScreenShape.of(widthDp, heightDp))
        val rects = rects(form, widthDp, heightDp, gapDp(distance))
        return rects.indices.all { i ->
            spaceFits(kinds.getOrElse(i) { SpaceKind.BOARD }, rects[i], distance, fontScale, config)
        }
    }
}
