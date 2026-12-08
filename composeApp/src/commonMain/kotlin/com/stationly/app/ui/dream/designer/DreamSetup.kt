package com.stationly.app.ui.dream.designer

import com.stationly.app.ui.dream.DreamLayout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the screensaver shows: a layout, what is in each of its spaces, and the
 * options that belong to this screen. Plan: docs/SCREENSAVER_DESIGNER_PLAN.md §12.
 *
 * Saved per DEVICE (a kitchen tablet and a phone want different setups), as JSON
 * under `setup_v1` in the dream prefs, scoped to the account like every other
 * dream key. Theme, clock style and platform navigation stay in their own keys.
 *
 * ## Reading a setup written by a newer app
 * Every field has a default, unknown fields are ignored, a space kind is stored
 * as a string and an unknown one reads as a clock, and an unknown layout id
 * reads as Clock and board. An older app never crashes on a newer setup; at
 * worst it shows something simpler.
 */
@Serializable
data class DreamSetup(
    val version: Int = 1,
    val layoutId: String = DreamLayouts.CLOCK_AND_BOARD,
    /** One per space of the layout, in the layout's order. */
    val spaces: List<DreamSpace> = emptyList(),
    /** "arm" or "room"; see [Distance]. */
    val distance: String = Distance.ARM.storedAs,
    /**
     * Spaces per row of the user's own layout ("Design yours"), kept while
     * another layout is chosen so coming back finds it as it was. An app
     * without custom layouts ignores it and reads "custom_rows" as Clock and board.
     */
    val customRows: List<Int>? = null,
) {
    val layout: DreamLayoutDef get() =
        if (layoutId == DreamLayouts.CUSTOM) DreamLayouts.custom(customRows) else DreamLayouts.byId(layoutId)
    val readingDistance: Distance get() = Distance.fromStored(distance)

    /**
     * The same setup with exactly one space per space of its layout: extra ones
     * dropped, missing ones filled with the layout's own default for that space.
     * A layout's spaces are fixed by its id, so this is the shape every reader
     * can rely on.
     */
    fun normalised(): DreamSetup {
        val def = layout
        val fixed = def.defaults.mapIndexed { i, kind -> spaces.getOrNull(i) ?: DreamSpace(kind.storedAs) }
        return copy(layoutId = def.id, spaces = fixed)
    }

    /** The old two-layout setting closest to this setup, for an app that only knows that. */
    fun legacyLayout(): DreamLayout =
        if (layoutId == DreamLayouts.ONE_BOARD) DreamLayout.FULLSCREEN_BOARD else DreamLayout.CLOCK_AND_BOARD

    /** The first station shown, for an app that only knows one. */
    fun legacyStationId(): String? = spaces.firstOrNull { it.spaceKind == SpaceKind.BOARD }?.stationId

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

        /** Null for a missing or broken value: the caller migrates from the old keys instead. */
        fun fromJson(raw: String?): DreamSetup? {
            if (raw.isNullOrBlank()) return null
            return runCatching { json.decodeFromString(serializer(), raw) }.getOrNull()?.normalised()
        }

        /**
         * The setup an app with only the old keys was showing (§12.3). Pure, so
         * every row of the migration table is a unit test.
         *
         * - Clock + Board: the clock, then a board at the chosen station.
         * - Fullscreen Board: one board at the chosen station.
         * - No station chosen: the board's station is null, which is "the top
         *   board on the home screen", exactly as before.
         */
        fun fromLegacy(layout: DreamLayout, stationId: String?): DreamSetup {
            val board = DreamSpace(SpaceKind.BOARD.storedAs, stationId?.ifBlank { null })
            return when (layout) {
                DreamLayout.FULLSCREEN_BOARD -> DreamSetup(layoutId = DreamLayouts.ONE_BOARD, spaces = listOf(board))
                DreamLayout.CLOCK_AND_BOARD -> DreamSetup(
                    layoutId = DreamLayouts.CLOCK_AND_BOARD,
                    spaces = listOf(DreamSpace(SpaceKind.CLOCK.storedAs), board),
                )
            }
        }
    }
}

/**
 * One space of a layout.
 *
 * [kind] is a string, not the enum, so a kind added later (line status, when to
 * leave) does not make an older app throw away the whole setup.
 * [stationId] is a naptan, the same value the old `station_id` key held; null on
 * a board means "the next station not already shown".
 */
@Serializable
data class DreamSpace(
    val kind: String = SpaceKind.BOARD.storedAs,
    val stationId: String? = null,
) {
    val spaceKind: SpaceKind get() = SpaceKind.fromStored(kind)
}

/**
 * What a space can show. The clock always carries the date and the weather
 * under it (owner, 2026-12-05: a separate weather space is overkill), so a
 * stored "weather" from an early build reads as the clock. Line status and
 * when to leave come later.
 */
enum class SpaceKind(val storedAs: String) {
    BOARD("board"),
    CLOCK("clock"),
    EMPTY("empty");

    companion object {
        /** A kind this build does not know reads as a clock: never blank, never a crash. */
        fun fromStored(value: String?): SpaceKind = entries.firstOrNull { it.storedAs == value } ?: CLOCK
    }
}

/**
 * How far away the screen is read from. One number: every text size is
 * multiplied by [factor], and the fit rule uses the multiplied size.
 */
enum class Distance(val storedAs: String, val factor: Float) {
    ARM("arm", 1.0f),
    ROOM("room", 1.6f);

    companion object {
        fun fromStored(value: String?): Distance = entries.firstOrNull { it.storedAs == value } ?: ARM
    }
}

/**
 * The edits the designer makes, as pure functions, so the rules are tests and
 * not only behaviour of a screen.
 */
object DreamSetupEdits {

    /**
     * Switch to [layout], keeping what can be kept: the stations chosen for
     * board spaces go to the new layout's board spaces in order, and every other
     * space starts as the layout's own default.
     */
    fun withLayout(setup: DreamSetup, layout: DreamLayoutDef): DreamSetup {
        val stations = setup.spaces.filter { it.spaceKind == SpaceKind.BOARD }.map { it.stationId }.iterator()
        val spaces = layout.defaults.map { kind ->
            if (kind == SpaceKind.BOARD) DreamSpace(kind.storedAs, if (stations.hasNext()) stations.next() else null)
            else DreamSpace(kind.storedAs)
        }
        return setup.copy(layoutId = layout.id, spaces = spaces, customRows = layout.customRows ?: setup.customRows)
    }

    /**
     * The user's own layout reshaped to [rows]. Only the row that changed
     * changes: a removed row takes its own spaces with it, a row given fewer
     * spaces loses its own last ones, and the other rows keep theirs. A new
     * space is a board at the next station not already shown.
     *
     * It used to keep the first N spaces in reading order, so removing the
     * clock row at the top dropped the LAST station and moved the clock down
     * (final PR #111 review, 2026-12-08). The editor's three moves are one
     * row's count, removing a row, and adding one at the end; anything else
     * (the setup was not a custom one) falls back to reading order.
     */
    fun withCustomRows(
        setup: DreamSetup,
        rows: List<Int>,
        pool: List<String>,
        /** The row the user removed, when that is the change. Rows with equal counts cannot be told apart from [rows] alone. */
        removedRow: Int? = null,
    ): DreamSetup {
        val def = DreamLayouts.custom(rows)
        val newRows = def.customRows ?: rows
        val oldRows = setup.customRows?.let { DreamLayouts.cleanRows(it) }
        val groups: List<List<DreamSpace>>? = oldRows
            ?.takeIf { setup.layoutId == DreamLayouts.CUSTOM && it.sum() == setup.spaces.size }
            ?.let { r -> var at = 0; r.map { n -> setup.spaces.subList(at, at + n).also { at += n } } }
        val shaped: List<List<DreamSpace>?> = when {
            groups == null -> List(newRows.size) { null }
            newRows.size == groups.size -> groups
            newRows.size == groups.size - 1 -> {
                // The removed row: as the editor said, else the first place the
                // old counts stop matching (ambiguous only between equal rows).
                val r = removedRow?.takeIf { it in groups.indices }
                    ?: oldRows!!.indices.firstOrNull { i -> oldRows.filterIndexed { j, _ -> j != i } == newRows }
                    ?: groups.lastIndex
                groups.filterIndexed { i, _ -> i != r }
            }
            newRows.size == groups.size + 1 -> groups + listOf(emptyList())
            else -> List(newRows.size) { null }
        }
        if (shaped.any { it == null }) {
            // Not a custom setup we can read by rows: reading order, as before.
            val kept = setup.spaces.take(def.spaceCount)
            return setup.copy(layoutId = DreamLayouts.CUSTOM, customRows = def.customRows, spaces = fill(kept, def.spaceCount, pool))
        }
        val trimmed = shaped.mapIndexed { i, g -> g!!.take(newRows[i]) }
        val used = trimmed.flatten().mapNotNull { it.stationId }.toMutableSet()
        val spare = pool.filter { it !in used }.iterator()
        val spaces = trimmed.flatMapIndexed { i, g ->
            g + List(newRows[i] - g.size) {
                DreamSpace(SpaceKind.BOARD.storedAs, if (spare.hasNext()) spare.next().also { used += it } else null)
            }
        }
        return setup.copy(layoutId = DreamLayouts.CUSTOM, customRows = def.customRows, spaces = spaces)
    }

    /** [kept], then new board spaces up to [count] at stations not already shown. */
    private fun fill(kept: List<DreamSpace>, count: Int, pool: List<String>): List<DreamSpace> {
        val used = kept.mapNotNull { it.stationId }.toMutableSet()
        val spare = pool.filter { it !in used }.iterator()
        return kept + (kept.size until count).map {
            DreamSpace(SpaceKind.BOARD.storedAs, if (spare.hasNext()) spare.next() else null)
        }
    }

    /** The stations of the setup's board spaces, in order; null is "Auto". */
    fun boardStations(setup: DreamSetup): List<String?> =
        setup.spaces.filter { it.spaceKind == SpaceKind.BOARD }.map { it.stationId }

    /**
     * Stations seen while dialling through layouts, newest setup first, so
     * going from four stations to one and back brings the other three back
     * rather than losing them to Auto.
     */
    fun mergePool(setup: DreamSetup, pool: List<String>): List<String> {
        val now = boardStations(setup).filterNotNull()
        return now + pool.filter { it !in now }
    }

    /** [withLayout], filling any new board spaces from [pool] before Auto. */
    fun withLayoutKeeping(setup: DreamSetup, layout: DreamLayoutDef, pool: List<String>): DreamSetup {
        val have = boardStations(setup)
        val extra = pool.filter { it !in have }
        val boards = (have + extra).map { DreamSpace(SpaceKind.BOARD.storedAs, it) }
        return withLayout(setup.copy(spaces = boards), layout)
    }

    /**
     * Put [space] in space [index]. A station shows in one space only, so
     * choosing one that another space had sends that space back to "the next
     * station not shown".
     */
    fun withSpace(setup: DreamSetup, index: Int, space: DreamSpace): DreamSetup {
        if (index !in setup.spaces.indices) return setup
        val taken = space.stationId.takeIf { space.spaceKind == SpaceKind.BOARD }
        val spaces = setup.spaces.mapIndexed { i, s ->
            when {
                i == index -> if (space.spaceKind == SpaceKind.BOARD) space else space.copy(stationId = null)
                taken != null && s.stationId == taken -> s.copy(stationId = null)
                else -> s
            }
        }
        return setup.copy(spaces = spaces)
    }

    /**
     * The setup as it can be shown to someone with [stations] stations: a
     * board space with no station left to show used to draw a clock, so a
     * user with one station on "Four" saw one board and three clocks
     * (owner, 2026-12-05: "make it nice looking" for 0 to 4 boards).
     * Instead the layout steps down to the nearest one with as many boards
     * as there are stations, keeping the clock if it had one:
     *
     * - 0: a clock, alone.
     * - 1: Clock and board, or One board.
     * - 2: clock over two (clock left, two stacked, on its side), or two.
     * - 3: Clock and three (or Clock, one big and two small), or three.
     * - Design yours drops its last boards, and any row left empty.
     *
     * Only what is drawn: the saved setup is untouched, so adding a station
     * brings the full layout back.
     */
    fun fitToStations(setup: DreamSetup, stations: Int): DreamSetup {
        val boards = setup.spaces.count { it.spaceKind == SpaceKind.BOARD }
        if (boards <= stations) return setup
        val n = stations.coerceAtLeast(0)
        val clockOnly = setup.copy(
            layoutId = DreamLayouts.CUSTOM, customRows = listOf(1), spaces = listOf(DreamSpace(SpaceKind.CLOCK.storedAs)),
        )
        if (n == 0) return clockOnly
        if (setup.layoutId == DreamLayouts.CUSTOM) {
            val rows = DreamLayouts.cleanRows(setup.customRows).toMutableList()
            val spaces = setup.spaces.toMutableList()
            var extra = boards - n
            // From the end, row by row: the last boards go first.
            var row = rows.lastIndex
            var end = spaces.size
            while (extra > 0 && row >= 0) {
                val start = end - rows[row]
                for (i in end - 1 downTo start) {
                    if (extra > 0 && spaces[i].spaceKind == SpaceKind.BOARD) {
                        spaces.removeAt(i); rows[row]--; extra--
                    }
                }
                end = start
                row--
            }
            val kept = rows.filter { it > 0 }
            if (kept.isEmpty() || spaces.isEmpty()) return clockOnly
            return setup.copy(customRows = kept, spaces = spaces)
        }
        val clock = setup.layoutId == DreamLayouts.CLOCK_AND_BOARD || setup.spaces.any { it.spaceKind == SpaceKind.CLOCK }
        val id = when (n) {
            1 -> if (clock) DreamLayouts.CLOCK_AND_BOARD else DreamLayouts.ONE_BOARD
            2 -> if (clock) null else if (setup.layoutId == "two_stacked") "two_stacked" else "two_side"
            else -> when {
                clock && setup.layoutId == "clock_big_two" -> "clock_big_two"
                clock -> "clock_three"
                setup.layoutId == "big_two_small" -> "big_two_small"
                else -> "three_row"
            }
        }
        if (id == null) {
            val stationsKept = boardStations(setup).take(n).map { DreamSpace(SpaceKind.BOARD.storedAs, it) }
            return setup.copy(
                layoutId = DreamLayouts.CUSTOM, customRows = listOf(1, n),
                spaces = listOf(DreamSpace(SpaceKind.CLOCK.storedAs)) + stationsKept,
            )
        }
        return withLayout(setup, DreamLayouts.byId(id))
    }

    /** Space kinds a space can be switched to. The two classic layouts keep theirs. */
    fun kindsFor(layoutId: String): List<SpaceKind> =
        if (DreamLayouts.isClassic(layoutId)) emptyList()
        else listOf(SpaceKind.BOARD, SpaceKind.CLOCK)
}
