package com.stationly.app.ui.util

import kotlinx.datetime.toLocalDateTime
import com.stationly.core.util.RailGroup
import com.stationly.core.model.FilterMode
import com.stationly.core.model.RailStatus
import com.stationly.core.model.UserSelection
import com.stationly.core.repository.RailStation
import com.stationly.core.util.BoardFallbackCopy
import com.stationly.core.util.BoardFallbackKind
import com.stationly.core.util.BoardFallbackState
import com.stationly.core.util.MultiLineBoardProcessor
import com.stationly.core.util.RailOneLine
import com.stationly.core.util.RailOperatorBadge
import com.stationly.core.util.RailOperators
import com.stationly.core.util.RailPages
import com.stationly.core.util.RailQuiet
import com.stationly.core.util.RailRow

/**
 * The words on a National Rail board and train sheet. Pure, so every phrase is
 * unit tested (`RailCopyTest`) rather than found on a device.
 *
 * House style: plain English, no em or en dashes.
 */
object RailCopy {
    /** A board with nothing left out: the card header's second line, unless one company runs it. */
    const val ALL_DEPARTURES = "All departures"

    /**
     * "Calling at Woking", "Calling at Woking or Guildford", "Terminating at Brighton", or [ALL_DEPARTURES].
     * [shorter] 1 names each place its shortest way ("Marylebone" for "London
     * Marylebone"), 2 also names only the first ("Calling at Marylebone or 2 more").
     */
    fun boardSubtitle(selection: UserSelection, shorter: Int = 0): String {
        val all = selection.viaStationNames.ifEmpty { selection.destinations }.filter { it.isNotBlank() }
        if (selection.filterMode == FilterMode.ALL || all.isEmpty()) return ALL_DEPARTURES
        val names = if (shorter >= 1) all.map { RailOneLine.placeVariants(it).last() } else all
        val list = when {
            names.size == 1 -> names[0]
            shorter >= 2 -> "${names[0]} or ${names.size - 1} more"
            names.size == 2 -> "${names[0]} or ${names[1]}"
            else -> "${names[0]}, ${names[1]} or ${names.size - 2} more"
        }
        return if (selection.filterMode == FilterMode.DESTINATIONS) "Terminating at $list" else "Calling at $list"
    }

    /**
     * What the station settings' "Going to" row says it is set to: the places
     * alone ("Luton", "Luton or Bedford", "Luton or 2 more"), [endsAt] where
     * only trains that end there show ("Ends at Luton"; `{places}` is the
     * list), and [anywhere] with no stop chosen. The board's own subtitle read
     * "Going to: Calling at Luton" there (2026-12-24).
     */
    fun goingTo(selection: UserSelection, anywhere: String = "Anywhere", endsAt: String = "Ends at {places}"): String {
        val all = selection.viaStationNames.ifEmpty { selection.destinations }.filter { it.isNotBlank() }
        if (selection.filterMode == FilterMode.ALL || all.isEmpty()) return anywhere
        val names = all.map { RailOneLine.placeVariants(it).last() }
        val places = when (names.size) {
            1 -> names[0]
            2 -> "${names[0]} or ${names[1]}"
            else -> "${names[0]} or ${names.size - 1} more"
        }
        return if (selection.filterMode == FilterMode.DESTINATIONS) endsAt.replace("{places}", places) else places
    }

    /**
     * The one company a card's header names: the one this station is set to
     * show, else [sole], the one that runs every train here. None where two or
     * more are picked: the header's words list them.
     */
    fun headerCompany(picked: List<String>, sole: RailOperatorBadge?): RailOperatorBadge? = when (picked.size) {
        0 -> sole
        1 -> RailOperators.badge(picked[0], null)
        else -> null
    }

    /**
     * The card header's second line beside [company]'s logo, or with its name
     * where no logo is [drawn]: "Chiltern Railways", "Elizabeth line only ·
     * Calling at Reading". Blank when the logo says it all.
     */
    fun headerWords(
        selection: UserSelection, picked: List<String>, company: RailOperatorBadge?, drawn: Boolean, walkMin: Int = 0,
        shorter: Int = 0,
    ): String {
        val who = when {
            company == null -> pickedLabel(picked, shorter)
            picked.isEmpty() -> company.name.takeUnless { drawn }
            else -> if (drawn) "only" else "${company.name} only"
        }
        // The company takes the place of the default "All departures".
        val where = if (shorter >= 3) null
            else boardSubtitle(selection, shorter).takeUnless { it == ALL_DEPARTURES && (company != null || picked.isNotEmpty()) }
        // Trains that leave too soon are missing on purpose; the board says why.
        val away = if (walkMin > 0) "$walkMin min away" else null
        return listOfNotNull(who, where, away).filter { it.isNotBlank() }.joinToString(" · ")
    }

    /**
     * [headerWords] (and [stamp] after it) from its fullest to its shortest,
     * for a header that says it the fullest way that fits rather than cutting
     * off mid-word: then each place by its shortest name, then only the first
     * place and how many more, then, with a stamp, none.
     */
    fun headerWordVariants(
        selection: UserSelection, picked: List<String>, company: RailOperatorBadge?, drawn: Boolean, walkMin: Int = 0,
        stamp: String? = null,
    ): List<String> {
        fun with(words: String) = listOfNotNull(words, stamp).filter { it.isNotBlank() }.joinToString(" \u00b7 ")
        val said = (0..2).map { with(headerWords(selection, picked, company, drawn, walkMin, shorter = it)) }
        // A shut card's only word on how old its times are is [stamp]: where
        // its trains call goes first (its rows show where they go), never the stamp.
        val stampKept = if (stamp.isNullOrBlank()) emptyList()
            else listOf(with(headerWords(selection, picked, company, drawn, walkMin, shorter = 3)))
        return (said + stampKept).distinct()
    }

    /**
     * "Elizabeth line only", "Thameslink and EMR only", "Only Thameslink, EMR
     * and 2 more": "2 more only" read oddly (UX review, 2026-12-25). Shorter
     * where the header has less room ([shorter], as [headerWordVariants] asks):
     * "Only Thameslink and 2 more", then "Only 3 operators", so a phone never
     * cuts it to "East Midlands Railway and 1 ..." (iPhone, 2026-12-25).
     */
    fun pickedLabel(picked: List<String>, shorter: Int = 0): String {
        val names = picked.map { RailOperators.badge(it, null)?.name ?: it }
        return when {
            names.isEmpty() -> ""
            names.size == 1 -> "${names[0]} only"
            shorter >= 2 -> "Only ${names.size} operators"
            shorter >= 1 -> "Only ${names[0]} and ${names.size - 1} more"
            names.size == 2 -> "${names[0]} and ${names[1]} only"
            else -> "Only ${names[0]}, ${names[1]} and ${names.size - 2} more"
        }
    }

    /** A board whose picked companies have no train on it, in a widget's title row: "No Elizabeth line trains". */
    fun noPickedTitle(picked: List<String>): String =
        if (picked.size == 1) "No ${RailOperators.badge(picked[0], null)?.name ?: picked[0]} trains"
        else "No trains from your operators"

    /** Every train here leaves before you could get to it ("Time to get here"), in a widget's title row. */
    const val TOO_SOON_TITLE = "Nothing you can reach in time"
    fun tooSoonDetail(walkMin: Int): String = "You are $walkMin min from here"

    /** Under [noPickedTitle]. */
    const val NO_PICKED_DETAIL = "The next one will show here"

    /**
     * Why [station]'s board is empty at [nowMs], where the reason is its own.
     * Null when it has trains, or when the ordinary reasons (no signal, the
     * hour) say it better. The home board, the widget and the screensaver all
     * ask here, so they cannot give three reasons for one empty board.
     */
    fun empty(station: RailStation, nowMs: Long, strings: Map<String, String>): BoardFallbackState? = when {
        // National Rail switched off: before anything else, and never "no trains".
        station.paused -> note(paused(strings))
        station.rows(nowMs).isNotEmpty() -> null
        // Your trains run, but every one of them leaves before you could be here.
        station.pickedRows(nowMs).isNotEmpty() -> note(BoardFallbackCopy(TOO_SOON_TITLE, listOf(tooSoonDetail(station.walkMin))))
        // Trains run here, but none of the companies this station is set to show.
        station.allRows(nowMs).isNotEmpty() -> note(BoardFallbackCopy(noPickedTitle(station.picked), listOf(NO_PICKED_DETAIL)))
        // Never answered for yet: not a claim that no trains run.
        station.syncedAtMs == null -> BoardFallbackState(BoardFallbackKind.CONNECTING)
        // The end of service, or a quiet line: known for as far ahead as the board was read.
        else -> station.quiet(nowMs, strings).empty(com.stationly.core.util.RailNotice.service(station.messages, londonDay(nowMs)))?.let(::note)
    }

    private fun note(words: BoardFallbackCopy) = BoardFallbackState(BoardFallbackKind.NO_UPCOMING, message = words, warns = false)

    /** The calendar day in London at [nowMs]: a notice naming another day is not today's reason. */
    private fun londonDay(nowMs: Long): kotlinx.datetime.LocalDate =
        kotlinx.datetime.Instant.fromEpochMilliseconds(nowMs)
            .toLocalDateTime(com.stationly.core.util.RailBoard.LONDON).date

    /** National Rail switched off (one copy, in core, shared with the iOS widget). */
    const val PAUSED = com.stationly.core.repository.RailStation.PAUSED_TITLE
    const val PAUSED_DETAIL = com.stationly.core.repository.RailStation.PAUSED_DETAIL
    const val PAUSED_FOOTER = com.stationly.core.repository.RailStation.PAUSED_FOOTER

    /** The paused board's words, served as `board.rail.paused` and `board.rail.paused_detail`. */
    fun paused(strings: Map<String, String>) = BoardFallbackCopy(
        strings["board.rail.paused"]?.takeIf { it.isNotBlank() } ?: PAUSED,
        listOf(strings["board.rail.paused_detail"]?.takeIf { it.isNotBlank() } ?: PAUSED_DETAIL),
    )

    /** "as of 07:31", or "" before the first sync. */
    fun asOf(clock: String): String = if (clock.isBlank()) "" else "as of $clock"

    /**
     * The collapsed card's one line: the next train each way, or the next
     * train; before a long wait, when that ends, or "04:52" would read as a
     * train to leave for.
     */
    /**
     * The trains a closed card shows (owner, 2026-12-22: a few departures, not
     * one line): the next train each way where the board splits by direction
     * (Bicester: the next to Marylebone and the next to Oxford), else the next
     * [max]. Soonest first. A cancelled train counts where it is next, as on the
     * station's own board, but is not "the next train" of a direction.
     */
    fun collapsedRows(groups: List<RailGroup>, max: Int = COLLAPSED_ROWS): List<RailRow> {
        val ways = groups.filter { !it.rest }
        if (ways.size < 2) return groups.flatMap { it.rows }.take(max)
        return ways.mapNotNull { g -> g.rows.firstOrNull { it.status != RailStatus.CANCELLED } }
            .sortedBy { it.scheduledMs ?: Long.MAX_VALUE }
            .take(max)
    }

    /** How many trains a closed card shows. */
    const val COLLAPSED_ROWS = 3

    fun collapsedLine(groups: List<RailGroup>, quiet: RailQuiet): String? {
        val firsts = groups.filter { !it.rest }
            .mapNotNull { g -> g.rows.firstOrNull { it.status != RailStatus.CANCELLED } }
        if (firsts.isEmpty()) return null
        quiet.firstWait(listOf(firsts.minBy { it.scheduledMs ?: Long.MAX_VALUE }))?.let { return it.second }
        if (firsts.size == 1) {
            val n = firsts.single()
            return listOf(n.scheduled, n.destination, n.statusLabel).filter { it.isNotBlank() }.joinToString("  ")
        }
        return firsts.joinToString(" · ") { "${it.scheduled} ${it.destination}" }
    }

    /**
     * The platform column: the number, "Bus" or "Ferry" for what is not a train,
     * and nothing until a platform is announced, as on a station's own board.
     */
    fun platformColumn(row: RailRow): String = when {
        row.isBus -> "Bus"
        row.isFerry -> "Ferry"
        else -> row.platform
    }

    /**
     * The "Expected" column: "On time", "07:58", "Delayed", "Cancelled". The
     * heading says what the time is, so it is not "Exp 07:58" here as it is on
     * a board with no headings.
     */
    fun expectedColumn(row: RailRow): String =
        if (row.status == RailStatus.EXPECTED && row.statusLabel.isNotBlank()) row.expected ?: row.statusLabel else row.statusLabel

    /**
     * One row, as a screen reader says it: "22:07 to Reading via Wimbledon,
     * Elizabeth line, platform B, on time". The board's columns are separate
     * texts, and TalkBack and VoiceOver read them one by one with no sense of
     * which number is the time and which the platform (2026-12-21).
     */
    fun spoken(row: RailRow, company: String?): String {
        val (place, via) = RailOneLine.placeAndRoute(row.destination)
        val status = when {
            row.status == RailStatus.CANCELLED -> "cancelled"
            row.status == RailStatus.EXPECTED && row.expected != null -> "expected ${row.expected}"
            row.statusLabel.isBlank() -> null
            else -> row.statusLabel.lowercase()
        }
        val where = when {
            row.isBus -> "replacement bus"
            row.isFerry -> "ferry"
            row.platform.isNotBlank() -> "platform ${row.platform}"
            else -> null
        }
        val head = buildString {
            append(row.scheduled).append(" to ").append(place)
            if (!via.isNullOrBlank()) append(" via ").append(via)
        }
        return listOfNotNull(head, company?.takeIf { it.isNotBlank() }, where, status).joinToString(", ")
    }

    /** The sheet's platform line: "Platform 9", or "Platform not announced yet". Never for a bus. */
    fun platformLine(row: RailRow): String = when {
        row.isBus -> sheet("bus", "Replacement bus")
        row.platform.isBlank() -> sheet("platform_none", "Platform not announced yet")
        else -> sheet("platform_line", "Platform {platform}", "platform" to row.platform)
    }

    /** Whole minutes late, when Darwin gave a later time; null when on time, early or unknown. */
    fun minutesLate(row: RailRow, expectedMs: Long?): Int? {
        val std = row.scheduledMs ?: return null
        val exp = expectedMs ?: return null
        val m = ((exp - std) / 60_000L).toInt()
        return m.takeIf { it > 0 }
    }

    /** "8 min late", "Delayed, no new time yet", "On time", "Cancelled", or "" when the data is stale. */
    fun statusLine(row: RailRow, expectedMs: Long?): String = when {
        row.status == RailStatus.CANCELLED -> sheet("status.cancelled", "Cancelled")
        row.statusStale -> ""
        row.status == RailStatus.ON_TIME -> sheet("status.on_time", "On time")
        row.status == RailStatus.DELAYED -> sheet("status.delayed", "Delayed, no new time yet")
        row.status == RailStatus.EXPECTED -> minutesLate(row, expectedMs)
            ?.let { sheet("status.expected_late", "Expected {time}, {minutes} min late", "time" to (row.expected ?: ""), "minutes" to "$it") }
            ?: sheet("status.expected", "Expected {time}", "time" to (row.expected ?: ""))
        else -> sheet("status.no_report", "No live report")
    }

    /** The train sheet's words, served under `rail.sheet.*`; only the named placeholders are filled. */
    private fun sheet(key: String, fallback: String, vararg pairs: Pair<String, String>): String =
        com.stationly.core.config.SduiConfig.text("rail.sheet.$key", fallback, *pairs)

    /** The lead train's status words: "On time", "Exp 18:28", "Delayed", or none. */
    fun heroStatus(row: RailRow): String? = row.statusLabel.ifBlank { null }

    /**
     * "London St Pancras 18:16, Luton 18:43 and Bedford 19:05", the stops a
     * station display scrolls under its first train. A late stop shows its
     * expected time; a stop the train no longer makes is left out. Null when
     * the payload carried no stops (an FCM copy on a fresh install).
     */
    fun callingAt(row: RailRow): String? {
        val stops = row.stops.filterNot { it.isCancelled && row.status != RailStatus.CANCELLED }
        if (stops.isEmpty()) return null
        val parts = stops.map { "${it.name} ${it.shownTime}" }
        return if (parts.size == 1) "${parts.single()} only" else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    }

    /**
     * The scrolling strip's line for a train, in the voice of a UK station
     * announcement: "The 18:08 Chiltern Railways service to London Marylebone.
     * Platform 2." Not its coaches: the boards leave those to the train's
     * sheet (owner, 2026-12-22).
     */
    fun announcement(row: RailRow, withStops: Boolean = false): String {
        val company = row.operator?.takeIf { it.isNotBlank() }?.let { "$it " }.orEmpty()
        val kind = if (row.isBus) "replacement bus" else "service"
        return buildList {
            add("The ${row.scheduled} ${company}$kind to ${row.destination}.")
            when {
                row.status == RailStatus.CANCELLED -> add("This train has been cancelled." + (row.reason?.let { " $it." } ?: ""))
                row.statusStale -> {}
                row.status == RailStatus.EXPECTED && row.expected != null -> add("Expected at ${row.expected}." + (row.reason?.let { " $it." } ?: ""))
                row.status == RailStatus.DELAYED -> add("This train is delayed." + (row.reason?.let { " $it." } ?: ""))
            }
            if (row.platform.isNotBlank() && row.status != RailStatus.CANCELLED) add("Platform ${row.platform}.")
            if (withStops && row.status != RailStatus.CANCELLED) callingAt(row)?.let { add("Calling at $it.") }
        }.joinToString(" ").replace("..", ".")
    }

    /**
     * A train for [strip], whose rows already say its time, destination and
     * platform just above: why it is late, then where it
     * calls. "The 18:08 calls at Haddenham 18:19 and London Marylebone 19:02."
     * Short on purpose: the line starts again at every redraw, so a long one is
     * never read to its end. No coaches on a board (owner, 2026-12-22).
     */
    fun stripLine(row: RailRow, named: Boolean = false): String {
        val stops = callingAt(row) ?: return announcement(row)
        val late = !row.statusStale && (row.status == RailStatus.EXPECTED || row.status == RailStatus.DELAYED)
        val reason = row.reason?.takeIf { late && it.isNotBlank() }?.replaceFirstChar { it.lowercase() }?.removeSuffix(".")
        // [named]: the line is not under its own train (one line shared by
        // turning pages), so it says where the train goes. "The 10:08 calls at
        // High Wycombe" under "To Oxford" read as the Oxford trains' stops
        // (Fold widget, 2026-12-23).
        val kind = (if (row.isBus) " bus" else "") + (if (named) " to ${row.destination}" else "")
        return if (reason != null) "The ${row.scheduled}$kind: $reason. Calling at $stops." else "The ${row.scheduled}$kind calls at $stops."
    }

    /** What scrolls under a board of one-line trains, and whether it is a warning. */
    data class Strip(val text: String, val warns: Boolean)

    /**
     * The strip under [page] on the widget and the screensaver: that live times
     * have stopped, else the station's [messages], else where the next train on
     * the page calls, as a station display scrolls under its first train. Blank
     * when there is nothing to say: the line stays, so the board keeps its shape.
     * [named] when the line is not under its own train's page: see [stripLine].
     */
    fun strip(page: List<MultiLineBoardProcessor.Row>, messages: List<String>, stale: Boolean, credit: Boolean = false, named: Boolean = false): Strip {
        val said = when {
            stale -> Strip(STALE_NOTE, warns = false)
            messages.isNotEmpty() -> Strip(messages.joinToString("  ·  "), warns = true)
            else -> Strip(RailPages.nextOn(page)?.let { stripLine(it, named) }.orEmpty(), warns = false)
        }
        return if (credit) said.copy(text = withCredit(said.text)) else said
    }

    /**
     * [text], then the NRE credit ([CREDIT]), as the licence asks of a board
     * showing their data: with the data, and on a dot-matrix display scrolling
     * text will do. The credit alone where there is nothing else to say.
     */
    fun withCredit(text: String): String = if (text.isBlank()) CREDIT else "$text  ·  $CREDIT"

    /**
     * How a board is running, for the screensaver's header: "3 late, 1 cancelled",
     * or "On time" when every train that reports is. "" when none does, rather
     * than a claim nobody made.
     */
    fun health(rows: List<RailRow>): String {
        val cancelled = rows.count { it.status == RailStatus.CANCELLED }
        val late = rows.count(RailOneLine::isLate)
        return when {
            late > 0 || cancelled > 0 -> listOfNotNull(
                "$late late".takeIf { late > 0 }, "$cancelled cancelled".takeIf { cancelled > 0 },
            ).joinToString(", ")
            rows.any { !it.statusStale && it.status == RailStatus.ON_TIME } -> "On time"
            else -> ""
        }
    }

    /** "South Western Railway · 10 coaches". Blank parts dropped. */
    fun operatorLine(row: RailRow): String = listOfNotNull(
        row.operator,
        row.coaches?.let { if (it == 1) "1 coach" else "$it coaches" },
    ).joinToString(" · ")

    /**
     * The credit National Rail Enquiries asks for wherever its data is the main
     * thing shown (Developer Guidelines v06.01: "directly alongside, above or
     * underneath" the data; on a dot-matrix display, static or scrolling text).
     */
    const val CREDIT = com.stationly.core.util.RailBoard.CREDIT

    /** Why a stale board shows no statuses. */
    const val STALE_NOTE = "Live times paused. Showing the timetable."

    /** [STALE_NOTE] from its full wording to its shortest, for the board's own line. */
    val STALE_NOTES = listOf(STALE_NOTE, "Live times paused")

    /** Under a filter that matched nothing, the board shows every train (fail open). */
    fun failOpenNote(selection: UserSelection): String = failOpenNotes(selection).first()

    /** [failOpenNote] from its full wording to its shortest: what was looked for is never what is cut. */
    fun failOpenNotes(selection: UserSelection): List<String> {
        val filter = boardSubtitle(selection).replaceFirstChar { it.lowercase() }
        return listOf("No trains $filter soon. Showing every train.", "None $filter soon. Showing all.", "None $filter soon")
    }

    /** The badge for a TfL service on a rail board. */
    fun lineHintLabel(hint: String?): String? = when (hint) {
        "elizabeth-line" -> "Elizabeth line"
        "overground" -> "Overground"
        else -> null
    }
}
