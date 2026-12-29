package com.stationly.core.util

import com.stationly.core.model.RailStatus
import com.stationly.core.util.MultiLineBoardProcessor.Row

/**
 * A National Rail board cut into pages, for the surfaces that show one page at
 * a time: the Android widget and the screensaver.
 *
 * ## A page a company (owner, 2026-12-15)
 * The home board writes the company under each destination. That costs every row
 * a second line, which a widget and a screensaver do not have. So there a train
 * is ONE line and the page names the company instead: each company, busiest
 * first, in the order of the home board's tabs.
 *
 * No "All trains" page (owner, 2026-12-18): at a busy station it only showed
 * the companies' trains again, mixed, before their own pages. "All" is the home
 * board's tab, where the company is written under each train.
 *
 * A station with one company has nothing to page by company. It pages by
 * direction where the board has clear ones ([RailGrouping]: Bicester Village,
 * London Marylebone and Oxford), and is one page under the company's name where
 * it has none (Waterloo, South Western Railway).
 *
 * ## Why it hands back the TfL board's row type
 * Both surfaces already page, step, pad and remember their place over
 * [MultiLineBoardProcessor.Row] ([PlatformPages]). Here a heading is a
 * [Row.PlatformHeader] keyed by company or direction, so a widget left on
 * Thameslink stays on Thameslink however busy the others get. The train itself
 * rides on [Row.Departure.rail], for the surfaces that draw it as a clock row.
 *
 * Pure: no clock, no storage.
 */
object RailPages {
    const val ALL_TITLE = "All trains"
    const val ALL_KEY = "all"
    /** The last page at a station with several companies: trains the feed names no company for. */
    const val OTHER_TITLE = "Other trains"
    private const val COMPANY_KEY = "co:"
    private const val DIRECTION_KEY = "to:"

    /** The most trains any page is asked for; a surface with less room takes fewer. */
    const val MOST_TRAINS = 12

    /**
     * The board as pages: each heading, then up to [perPage] of its trains,
     * with what [quiet] has to say among them. Empty when there are none.
     */
    fun paged(rows: List<RailRow>, perPage: Int = MOST_TRAINS, quiet: RailQuiet? = null): List<Row> =
        parts(rows).flatMap { (heading, trains, rest) ->
            listOf<Row>(heading) + lines(trains.take(perPage), quiet, whole = trains.size <= perPage && !rest)
        }

    /** [paged]'s pages before any are cut: each heading, all its trains, and whether they are the odds and ends ([RailGroup.rest]). */
    private fun parts(rows: List<RailRow>): List<Triple<Row.PlatformHeader, List<RailRow>, Boolean>> {
        if (rows.isEmpty()) return emptyList()
        val companies = RailOperators.companies(rows)
        return if (companies.size >= 2) {
            // A train with no company (a feed gap, a replacement service) goes on a
            // last page of its own, never on none (code review, 2026-12-27). Keyed
            // ALL_KEY, the page the iPhone widget's own refresh puts such trains on.
            val unnamed = rows.filter { it.operatorCode.isNullOrBlank() }
            companies.map { c ->
                Triple(Row.PlatformHeader(c.name, COMPANY_KEY + c.code), RailOperators.picked(rows, listOf(c.code)), false)
            } + listOfNotNull(unnamed.takeIf { it.isNotEmpty() }?.let { Triple(Row.PlatformHeader(OTHER_TITLE, ALL_KEY), it, true) })
        } else {
            RailGrouping.groups(rows).map { g ->
                val title = g.title
                val heading = when {
                    title != null -> Row.PlatformHeader(title, directionKey(title))
                    companies.size == 1 -> Row.PlatformHeader(companies[0].name, COMPANY_KEY + companies[0].code)
                    else -> Row.PlatformHeader(ALL_TITLE, ALL_KEY)
                }
                Triple(heading, g.rows, g.rest)
            }
        }
    }

    /**
     * The board as one list to scroll: every train once, in time order, under a
     * heading per direction where the board has clear directions.
     */
    fun listed(rows: List<RailRow>, quiet: RailQuiet? = null): List<Row> = RailGrouping.groups(rows).flatMap { g ->
        listOfNotNull<Row>(g.title?.let { Row.PlatformHeader(it, directionKey(it)) }) + lines(g.rows, quiet, whole = !g.rest)
    }

    /** [list] with blank lines under it up to [least]: two trains on a tall widget are two lines of a board, not two tall rows. */
    fun filled(list: List<Row>, least: Int): List<Row> =
        if (list.isEmpty()) list else list + List((least - list.size).coerceAtLeast(0)) { Row.Departure(linePrefix = "", destination = "", eta = "") }

    /**
     * [trains] with the board's own words among them ([RailQuiet]): a long wait
     * above the train that ends it, the end of service under the last one.
     *
     * A note is a [Row.Departure] with no train: a line of plain text on every
     * surface. The end of service is marked [Row.Departure.departed], which each
     * of them already draws in the dim amber of a line there is nothing to catch on.
     *
     * @param whole every train there is; false where the list was cut, or is the
     *   odds and ends no direction covers ([RailGroup.rest]), and its last train
     *   is not the last one.
     */
    private fun lines(trains: List<RailRow>, quiet: RailQuiet?, whole: Boolean): List<Row> {
        if (quiet == null) return trains.map(::departure)
        val waits = quiet.waits(trains)
        return trains.flatMap { t -> listOfNotNull(waits[t.key]?.let { note(it, dim = false) }, departure(t)) } +
            listOfNotNull(quiet.closing(trains)?.takeIf { whole }?.let { note(it, dim = true) })
    }

    private fun note(text: String, dim: Boolean): Row =
        Row.Departure(linePrefix = "", destination = text, eta = "", departed = dim)

    /** By the places alone: one train ending short turns "To Brighton" into "Towards Brighton", and a widget must stay on its page. */
    private fun directionKey(title: String) =
        DIRECTION_KEY + title.removePrefix(RailGrouping.TOWARDS).removePrefix(RailGrouping.TO)

    /**
     * [pages] in the order their headings were first [seen]. The order by
     * busiest changes as trains leave, which on a screensaver would swap the
     * company on show for another halfway through its turn. "All trains"
     * (trains with no company to page by) is always first. "Other trains", the
     * company-less trains after the companies' pages, shares that key but is
     * always last (PR #126 review). A heading not seen yet goes after the rest.
     */
    fun inOrderSeen(pages: List<List<Row>>, seen: List<String>): List<List<Row>> = pages.sortedBy { page ->
        val key = PlatformPages.key(page)
        when {
            key == ALL_KEY && PlatformPages.title(page) == OTHER_TITLE -> Int.MAX_VALUE
            key == ALL_KEY -> -1
            else -> seen.indexOf(key).takeIf { it >= 0 } ?: (Int.MAX_VALUE - 1)
        }
    }

    /** The company a page is for, from its heading's key; null on "All trains" and on a direction. */
    fun companyOf(key: String): String? = key.takeIf { it.startsWith(COMPANY_KEY) }?.removePrefix(COMPANY_KEY)

    /** The first train on [page] that is still running: the one to announce. */
    fun nextOn(page: List<Row>): RailRow? =
        page.filterIsInstance<Row.Departure>().mapNotNull { it.rail }.firstOrNull { it.status != RailStatus.CANCELLED }

    /**
     * A heading from its full wording to its shortest: "To London Marylebone",
     * "To Marylebone". Two places are shortened together, then lose the "To":
     * neither may be dropped, or the heading is no longer true of every train.
     */
    fun headingVariants(title: String): List<String> {
        val way = listOf(RailGrouping.TOWARDS, RailGrouping.TO).firstOrNull { title.startsWith(it) } ?: return listOf(title)
        val places = title.removePrefix(way).split(RailGrouping.AND).map(RailOneLine::placeVariants)
        val steps = (0 until places.maxOf { it.size }).map { i -> places.map { it[minOf(i, it.lastIndex)] } }
        val said = steps.map { way + it.joinToString(RailGrouping.AND) }
        if (places.size == 1) return said.distinct()
        val shortest = steps.last().joinToString(" & ")
        return (said + (way + shortest) + shortest).distinct()
    }

    /**
     * One page of the iOS widget: [paged]'s heading, with the stored trains on it.
     * [complete] when they are every train that page has, so its last can be
     * the last of the night ([RailQuiet.closing]), as [paged]'s `whole`.
     */
    data class WidgetPage(
        val key: String,
        val title: String,
        val variants: List<String>,
        val predictions: List<com.stationly.core.model.PredictionDisplay>,
        val complete: Boolean = false,
    )

    /**
     * [paged] for the iOS widget, whose extension ticks the trains itself and
     * so is handed the stored rows ([predictions]) rather than [RailRow]s:
     * each page's heading, and the predictions of the trains [paged] put on
     * it, in its order. Notes are left out: the extension says them for itself,
     * on its own clock (`RailQuiet` in AppGroupStorage.swift). Empty when
     * [shown] is.
     */
    fun widgetPages(
        predictions: List<com.stationly.core.model.PredictionDisplay>,
        shown: List<RailRow>,
        perPage: Int = MOST_TRAINS,
    ): List<WidgetPage> {
        val byKey = predictions.associateBy { RailBoard.keyOf(it) }
        return parts(shown).map { (heading, all, rest) ->
            WidgetPage(
                heading.key, heading.title, headingVariants(heading.title),
                all.take(perPage).mapNotNull { byKey[it.key] },
                complete = all.size <= perPage && !rest,
            )
        }
    }

    private fun departure(row: RailRow) = Row.Departure(
        linePrefix = row.scheduled, destination = row.destination, eta = row.statusLabel, rail = row,
    )
}

/**
 * A train on one line: what each part says when there is no second line to say
 * it on. Shared by the Android widget and the screensaver, so one train never
 * reads two ways.
 */
object RailOneLine {

    /**
     * "Plat 3", "Bus", or "" until announced. Spelled out, unlike the home
     * board's bare number: there the column has a heading, here it has none.
     */
    fun platform(row: RailRow): String = when {
        row.isBus -> "Bus"
        row.isFerry -> "Ferry"
        row.status == RailStatus.CANCELLED || row.platform.isBlank() -> ""
        else -> "Plat ${row.platform}"
    }

    /**
     * The one thing a narrow row has room for on its right: that the train is
     * not on time, else where it leaves from, else that it is on time.
     * [short] is for the smallest widget: "07:58" for "Exp 07:58", "Canc." for
     * "Cancelled", and nothing for a train on time, whose destination then has
     * the room to be read ("Stevenage", where "Stev..." was all that fitted).
     */
    fun note(row: RailRow, short: Boolean = false): String = when {
        row.status == RailStatus.CANCELLED -> if (short) "Canc." else "Cancelled"
        isLate(row) -> if (short && row.status == RailStatus.EXPECTED) row.expected ?: row.statusLabel else row.statusLabel
        else -> platform(row).ifBlank { if (short && row.status == RailStatus.ON_TIME) "" else row.statusLabel }
    }

    /** Running late, and the data is fresh enough to say so. */
    fun isLate(row: RailRow): Boolean =
        !row.statusStale && row.statusLabel.isNotBlank() &&
            (row.status == RailStatus.EXPECTED || row.status == RailStatus.DELAYED)

    private const val VIA = " via "

    /** How much of a route has to show for it to tell one train from another: "Guildford via Cob...". */
    private const val ROUTE_LETTERS = 3

    /** "Sutton (London) via Wimbledon" as its two parts, for a row with a second line to put the route on. */
    fun placeAndRoute(name: String): Pair<String, String?> =
        name.substringBefore(VIA) to name.substringAfter(VIA, "").trim().ifEmpty { null }

    /**
     * A destination from its full name to its shortest honest one, the most
     * said first: "Sutton (London) via Wimbledon", "Sutton via Wimbledon",
     * "Sutton (London)", "Sutton". Of two places on the way the first is kept.
     */
    fun destinationVariants(name: String): List<String> {
        val (place, via) = placeAndRoute(name)
        val places = placeVariants(place)
        val routes = via?.let { listOf(it, it.substringBefore(" & ")).distinct() }.orEmpty()
        return routes.flatMap { r -> places.map { it + VIA + r } } + places
    }

    /**
     * A place from its full name to its shortest: without what only tells it
     * from a namesake ("Sutton (London)"), then a London terminal by its own
     * name, then "Heathrow T5" for "Heathrow Airport T5" (cut off, the three
     * Heathrow stations all read "Heathrow Airport..."), then in the short
     * words timetables use ("Clapham Jn").
     */
    fun placeVariants(place: String): List<String> {
        val all = mutableListOf(place)
        fun shorter(next: (String) -> String) { next(all.last()).trim().let { if (it.isNotEmpty() && it != all.last()) all += it } }
        shorter { it.replace(BRACKETS, "") }
        shorter { name ->
            val terminal = name.removePrefix("London ")
            if (terminal.replace("'", "") in LONDON_TERMINALS) terminal else name
        }
        shorter { it.replace(TERMINAL_AIRPORT, "$1 $2") }
        shorter { name -> name.split(" ").joinToString(" ") { SHORT_WORDS[it] ?: it } }
        return all
    }

    private val BRACKETS = Regex(" ?\\([^)]*\\)")
    private val TERMINAL_AIRPORT = Regex("(\\w+) Airport (T\\d)")
    private val SHORT_WORDS = mapOf(
        "Street" to "St", "Road" to "Rd", "Junction" to "Jn", "Parkway" to "Pkwy", "International" to "Intl",
        "Harbour" to "Hbr", "Square" to "Sq", "Piccadilly" to "Picc", "Riverside" to "R'side",
    )

    /**
     * The fullest way to say a destination in [room]; where none fits, the one
     * to cut off. Its route is kept cut short rather than dropped while enough
     * of it shows: three trains to Guildford go three different ways.
     * [measure] gives a text's width in the unit of [room].
     */
    fun fitted(name: String, room: Float, measure: (String) -> Float): String {
        val (routed, plain) = destinationVariants(name).partition { VIA in it }
        routed.firstOrNull { measure(it) <= room }?.let { return it }
        routed.lastOrNull()?.let { shortest ->
            val cut = shortest.substringBefore(VIA) + VIA + shortest.substringAfter(VIA).take(ROUTE_LETTERS) + "\u2026"
            if (measure(cut) <= room) return shortest
        }
        return plain.firstOrNull { measure(it) <= room } ?: plain.last()
    }

    /**
     * The London terminals people call by the second word alone. London Bridge
     * is not here on purpose ("Bridge" names nothing), nor is any other place
     * that merely starts with London (London Fields, London Road).
     */
    private val LONDON_TERMINALS = setOf(
        "Blackfriars", "Cannon Street", "Charing Cross", "Euston", "Fenchurch Street", "Kings Cross",
        "Liverpool Street", "Marylebone", "Paddington", "St Pancras", "St Pancras International", "Victoria", "Waterloo",
    )

    /** A train read aloud: "07:42 to Woking, platform 3, on time". */
    fun spoken(row: RailRow): String = listOf(
        "${row.scheduled} to ${row.destination}",
        when {
            row.isBus -> "replacement bus"
            row.platform.isBlank() || row.status == RailStatus.CANCELLED -> ""
            else -> "platform ${row.platform}"
        },
        when (row.status) {
            RailStatus.EXPECTED -> if (row.statusLabel.isBlank()) "" else "expected ${row.expected}"
            else -> row.statusLabel.lowercase()
        },
    ).filter { it.isNotBlank() }.joinToString(", ")
}

/**
 * Where the parts of a one-line train go, worked out once per board so that
 * every row on every page lines up. Shared by the Android widget and the
 * screensaver.
 *
 * Time, destination, platform and status each get their own column where a long
 * destination still fits beside them. Where it does not, platform and status
 * share one place ([RailOneLine.note]), and on the narrowest board its words
 * are the short ones.
 */
data class RailColumns(
    val timeDp: Float,
    /** 0 when platform and status share one place. */
    val platformDp: Float,
    /** 0 when the last part is as wide as its words. */
    val statusDp: Float,
    /** The room for everything after the time, for a row to fit its destination to. */
    val roomDp: Float,
    val short: Boolean,
) {
    val split: Boolean get() = platformDp > 0f

    /** The whole row, less its own insets. */
    val widthDp: Float get() = timeDp + GAP_DP + roomDp

    /**
     * [row]'s platform and status stand in their columns. Until a platform is
     * announced there is nothing to line up, and the destination runs on into
     * the space: "Margate via Canterbury West", not "Margate via Canterbur...".
     */
    fun inColumns(row: RailRow): Boolean = split && RailOneLine.platform(row).isNotEmpty()

    /** What the last part of [row] says. */
    fun note(row: RailRow): String = if (split) row.statusLabel else RailOneLine.note(row, short)

    /**
     * [row]'s destination as it fits beside the rest of the row, for the
     * surface to cut off where even the shortest does not: [RailOneLine.fitted].
     * [measure] as in [of], for the note and the destination.
     */
    fun destination(row: RailRow, rowSp: Float, measure: (String, Float, Boolean) -> Float): String {
        val note = note(row)
        val taken = when {
            inColumns(row) -> platformDp + statusDp
            note.isEmpty() -> 0f
            else -> measure(note, rowSp * STATUS_SCALE, true) + GAP_DP
        }
        return RailOneLine.fitted(row.destination, roomDp - taken) { measure(it, rowSp, false) }
    }

    companion object {
        /** The status a step under the row's type, as on the home board (13 beside 15). */
        const val STATUS_SCALE = 13f / 15f
        const val GAP_DP = 8f

        /** A destination that should fit whole before platform and status each get a column. */
        private const val ROOMY = "Wolverhampton"
        /** The same before "Exp 07:58" is worth its width over "07:58". */
        private const val TIGHT = "Guildford"
        /** What every platform column has room for; whether there IS a column is decided by this alone. */
        private const val PLATFORM = "Plat 00"

        /**
         * @param widthDp the row's width, less its own insets.
         * @param rows every train on the board, on all its pages: one "Plat 12D"
         *   widens the column for all of them, so they line up and no page
         *   differs from the next.
         * @param measure width in dp of (text, sp, bold), at the user's font scale.
         */
        fun of(widthDp: Float, rowSp: Float, rows: Collection<RailRow>, measure: (String, Float, Boolean) -> Float): RailColumns {
            val statusSp = rowSp * STATUS_SCALE
            val time = measure("00:00", rowSp, true) + 1f
            val room = (widthDp - time - GAP_DP).coerceAtLeast(0f)
            val status = maxOf(measure("Cancelled", statusSp, true), measure("Exp 00:00", statusSp, true)) + GAP_DP
            val usual = measure(PLATFORM, rowSp, false)
            if (room - status - usual - GAP_DP >= measure(ROOMY, rowSp, false)) {
                val widest = rows.map { RailOneLine.platform(it) }.distinct().maxOfOrNull { measure(it, rowSp, false) } ?: 0f
                return RailColumns(time, maxOf(usual, widest) + GAP_DP, status, room, short = false)
            }
            return RailColumns(time, 0f, 0f, room, short = room - status < measure(TIGHT, rowSp, false))
        }
    }
}
