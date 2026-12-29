package com.stationly.app.ui.dream

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How a screensaver board spends its lines (owner, 2026-12-05: "show more
 * when there is space, but don't try to fill everything"; Earl's Court, four
 * platforms, was a dozen rows).
 *
 * A board has a budget of lines: [PHONE_LINES] on a phone, [LARGE_LINES] on
 * a tablet, fewer when its space is shorter than that. A platform costs its
 * name (when it has one) plus its trains, and every platform wants
 * [PER_PLATFORM] trains: the next one and the one after.
 *
 * 1. As many platforms as fit at that cost go on a page, in order.
 * 2. If they all fit, there is one page; if not, there are several, and the
 *    board turns through them by itself. When one train per platform makes
 *    fewer pages than two, it is one train each.
 * 3. Lines a page has to spare go one at a time to its platforms in turn,
 *    each only while it has more trains to show, so a platform with one train
 *    due hands its spare line to the others rather than leaving it blank.
 * 4. A platform too big for a whole page alone shows what fits, never none.
 *
 * Pure, so every rule is a unit test.
 */
object BoardLinePlan {

    const val PHONE_LINES = 6
    const val LARGE_LINES = 8
    const val PER_PLATFORM = 2

    /** One platform as the plan sees it: whether it has a name strip, and how many trains it has. */
    data class Platform(val named: Boolean, val trains: Int)

    /**
     * A platform on a page: which one (its index in the input), how many
     * trains it shows, and how many unlit lines follow them, so a page with
     * lines to spare spreads them across its platforms rather than leaving
     * them all at the bottom (owner, 2026-12-05: "evenly spaced").
     */
    data class Slot(val platform: Int, val trains: Int, val blanks: Int = 0)

    /**
     * The page after [page] when [pages] are showing now. The count follows
     * the live trains (a platform going quiet can drop a page), so a page past
     * the end is clamped first rather than the rotation starting over
     * (code review, 2026-12-07).
     */
    fun nextPage(page: Int, pages: Int): Int {
        if (pages <= 0) return 0
        return (page.coerceIn(0, pages - 1) + 1) % pages
    }

    /**
     * Whether a board's shape has any trains. A first read without any
     * (before service, or before data lands) is not the station's shape: the
     * board takes its size again when trains first show.
     */
    fun hasTrains(shape: List<Platform>): Boolean = shape.any { it.trains > 0 }

    /** The lines a board shows on a screen whose short side is [shortSideDp]. */
    fun linesFor(shortSideDp: Float): Int = if (shortSideDp >= 600f) LARGE_LINES else PHONE_LINES

    /** The most lines a board grows to when a station needs them and its space has the room. */
    const val MOST_LINES = 14
    /** The same on a large screen (a tablet, a phone unfolded): more room, more lines. */
    const val MOST_LINES_LARGE = 20

    fun mostFor(base: Int): Int = if (base >= LARGE_LINES) MOST_LINES_LARGE else MOST_LINES

    /**
     * The lines a board spends: [base] (its screen's usual number) when that
     * shows the station, or as many more as its space has [room] for when
     * more lines mean fewer pages (owner, 2026-12-05: "when you need it, use
     * a bit more of the screen"). Only as many as it takes for the fewest
     * pages (and two trains a platform, when the room allows), so a station
     * that fits never fills the space for the sake of it.
     */
    fun budget(platforms: List<Platform>, base: Int, room: Int, cap: Int = MOST_LINES): Int {
        if (room in 1..base) return room
        val most = if (room > 0) minOf(room, cap) else base
        if (most <= base) return base
        val plans = (base..most).associateWith { plan(platforms, it) }
        val least = plans.values.minOf { it.size }
        val fewest = plans.filterValues { it.size == least }.keys
        // With the room, the next two trains each rather than squeezing to one.
        fun full(pages: List<List<Slot>>) = pages.all { page ->
            page.all { it.trains >= minOf(PER_PLATFORM, platforms[it.platform].trains) }
        }
        return fewest.firstOrNull { full(plans.getValue(it)) } ?: fewest.first()
    }

    /**
     * The pages for [platforms] within [budget] lines. Platforms with no
     * trains are left out (the board does not show them either). Empty when
     * there is nothing to show.
     */
    fun plan(platforms: List<Platform>, budget: Int): List<List<Slot>> {
        val lines = budget.coerceAtLeast(1)
        val live = platforms.indices.filter { platforms[it].trains > 0 }
        if (live.isEmpty()) return emptyList()

        // A platform's name takes a line only when there are two: with one,
        // the name would push out the only train and leave "Platform 2" over
        // nothing (third PR #111 review). The board drops the name to match
        // (DreamBoard: headers only when its lines > 1).
        fun name(i: Int) = if (platforms[i].named && lines > 1) 1 else 0

        // 1, 2: fill pages in order, each platform at [per] trains.
        fun pack(per: Int): List<List<Int>> {
            val pages = mutableListOf<MutableList<Int>>()
            var used = 0
            for (i in live) {
                val cost = name(i) + minOf(per, platforms[i].trains)
                if (pages.isEmpty() || used + cost > lines) { pages += mutableListOf(i); used = cost }
                else { pages.last() += i; used += cost }
            }
            return pages
        }
        // Two trains each, unless one each means fewer pages: a station of
        // eight platforms (King's Cross, four lines both ways) is better as
        // three pages of the next train than four of the next two.
        val two = pack(PER_PLATFORM)
        val one = pack(1)
        val (pages, per) = if (one.size < two.size) one to 1 else two to PER_PLATFORM

        return pages.map { page ->
            val take = page.associateWith { i -> minOf(per, platforms[i].trains) }.toMutableMap()
            // 4: alone and still too big, show what fits (at least one train).
            if (page.size == 1) {
                val i = page.single()
                take[i] = minOf(take.getValue(i), (lines - name(i)).coerceAtLeast(1))
            }
            // 3: share what the page has left, a line at a time, in turn.
            var spare = lines - page.sumOf { name(it) + take.getValue(it) }
            while (spare > 0) {
                var gave = false
                for (i in page) {
                    if (spare > 0 && take.getValue(i) < platforms[i].trains) {
                        take[i] = take.getValue(i) + 1
                        spare--
                        gave = true
                    }
                }
                if (!gave) break
            }
            // Lines left once every train is shown: unlit, one at a time to
            // whichever platform has the fewest lines, so they come out even.
            val blanks = page.associateWith { 0 }.toMutableMap()
            var left = lines - page.sumOf { name(it) + take.getValue(it) }
            while (left > 0) {
                val i = page.minBy { name(it) + take.getValue(it) + blanks.getValue(it) }
                blanks[i] = blanks.getValue(i) + 1
                left--
            }
            page.map { Slot(it, take.getValue(it), blanks.getValue(it)) }
        }
    }

    /** The most lines past its screen's usual number that a [listPages] board asks for. */
    const val LIST_EXTRA = 2

    /**
     * The pages of a board that is one list seen several ways (National Rail:
     * every train, then each company's). A heading to a page, never two sharing
     * one, with as many of its trains as [budget] lines hold and the rest unlit.
     */
    fun listPages(pages: List<Platform>, budget: Int): List<List<Slot>> {
        val lines = budget.coerceAtLeast(1)
        return pages.indices.filter { pages[it].trains > 0 }.map { i ->
            val room = lines - (if (pages[i].named && lines > 1) 1 else 0)
            val trains = minOf(pages[i].trains, room)
            listOf(Slot(i, trains, room - trains))
        }
    }

    /**
     * The lines a [listPages] board wants: its longest page, up to [LIST_EXTRA]
     * over its screen's usual number ([base]). A page there is the whole list
     * rather than a platform's next few trains, so it is worth a little more of
     * the screen, and never all of it.
     */
    fun listNeed(pages: List<Platform>, base: Int): Int =
        longest(pages).coerceIn(1 + PER_PLATFORM, base + LIST_EXTRA)

    /**
     * The lines it spends where it stands alone (One board; Clock and board's
     * board): its longest page, never fewer than [base], within its space's
     * [room] (0: not known) and the most its screen takes ([mostFor]). Alone,
     * a busy station's list of real trains is worth the screen rather than a
     * small sign in a dark one (owner, 2026-12-18: "without any space
     * wasting"); a quiet station keeps [base], never padded out with unlit
     * lines. Beside other boards it asks for [listNeed] and the layout shares
     * the lines out.
     */
    fun listLines(pages: List<Platform>, base: Int, room: Int): Int = when {
        room <= 0 -> base
        else -> minOf(maxOf(base, longest(pages)), room, maxOf(base, mostFor(base)))
    }

    /** A page's heading and its trains, for the longest page. */
    private fun longest(pages: List<Platform>): Int = pages.maxOfOrNull { (if (it.named) 1 else 0) + it.trains } ?: 0

    /** The lines a station wants: each platform's name and its next two trains. */
    fun need(platforms: List<Platform>): Int =
        platforms.filter { it.trains > 0 }.sumOf { (if (it.named) 1 else 0) + PER_PLATFORM }
            .coerceAtLeast(1 + PER_PLATFORM)

    /**
     * Shares [total] lines between rows of boards stacked one above another,
     * by what each row [needs] (owner, 2026-12-05: "the board with more
     * platforms gets more space"): every row gets at least [least], none more
     * than it can use (two thirds over its need, and never past [most]),
     * and the rest goes a line at a time to the row furthest below its share.
     */
    fun share(needs: List<Int>, total: Int, least: Int = 1 + PER_PLATFORM, most: Int = MOST_LINES): List<Int> {
        if (needs.isEmpty()) return emptyList()
        // Fewer lines than rows: one each to the rows that need the most, in
        // order, and none to the rest. Never more lines than [total] (PR #111
        // review, 2026-12-08: [5, 5, 5] in 2 used to get [1, 1, 1]).
        if (total < needs.size) {
            val given = needs.indices.sortedByDescending { needs[it] }.take(total.coerceAtLeast(0)).toSet()
            return needs.indices.map { if (it in given) 1 else 0 }
        }
        val floor = minOf(least, total / needs.size)
        val caps = needs.map { maxOf(floor, minOf(most, (it * 5 + 2) / 3)) }
        val got = MutableList(needs.size) { floor }
        var left = total - floor * needs.size
        while (left > 0) {
            val i = needs.indices.filter { got[it] < caps[it] }
                .minByOrNull { got[it].toFloat() / needs[it].coerceAtLeast(1) } ?: break
            got[i]++
            left--
        }
        return got
    }
}

/**
 * What a growing board asks of the screen: the lines its station [need]s,
 * and what a line and the board's own strips take, in dp, so whoever lays
 * the boards out can work in lines: a board of L lines is
 * `chromeDp + L * lineDp` tall.
 */
data class BoardDemand(val need: Int, val lineDp: Float, val chromeDp: Float, val most: Int = BoardLinePlan.MOST_LINES) {
    fun heightFor(lines: Int): Float = chromeDp + lines * lineDp
}

/**
 * The lines one board shows on the screen being drawn: set by whatever knows
 * that screen (the screensaver from its window, the designer's preview from
 * the screen it is modelling).
 */
val LocalBoardLines = staticCompositionLocalOf { BoardLinePlan.PHONE_LINES }

/**
 * Set by a layout of several boards (owner, 2026-12-05): each board
 * [report]s what it asks for, once, and shows the [lines] the layout gives
 * it (null until the layout has heard from every board). The layout decides
 * once per screen, so a board never changes size as its trains come and go;
 * only a turn, an unfold or a new layout does that. Null where a board
 * stands alone.
 */
class RowLines(val report: (BoardDemand) -> Unit, val lines: Int?, val epoch: Int = 0)

val LocalRowLines = staticCompositionLocalOf<RowLines?> { null }

/**
 * Told, by every growing board, how many pages its station turns through:
 * the designer listens, to say which stations a space is small for. Null
 * on the screensaver itself.
 */
val LocalBoardPages = staticCompositionLocalOf<((station: String, pages: Int) -> Unit)?> { null }
