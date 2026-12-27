package com.stationly.core.util

import com.stationly.core.model.RailStatus
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * What a National Rail board says when there is little on it: the small hours,
 * the end of service, a branch line with four trains a day.
 *
 * A rail row is a clock time, so a board holding only the morning's trains reads
 * like any other: at 01:10 "04:52 Brighton, On time" looks like a train to run
 * for, and is nearly four hours away. So a long wait is said in words above the
 * train that ends it, and a list that has run out for the night says so under
 * its last train (owner, 2026-12-17).
 *
 * ## It only says what is known
 * "No more trains tonight" needs [coversUntilMs], the time up to which the
 * backend says the board is complete (CONTRACT §4). Where it gave none (a busy
 * board is cut at forty trains) nothing is claimed about what follows the last
 * row. And nothing here promises a service: on Christmas Eve "Back in the
 * morning" is not true.
 *
 * Pure. The words are served (`board.rail.*`), these are the compiled defaults.
 */
data class RailQuiet(
    val nowMs: Long,
    val coversUntilMs: Long? = null,
    val strings: Map<String, String> = emptyMap(),
    val zone: TimeZone = RailBoard.LONDON,
) {
    /**
     * The trains on [rows] that end a long wait, by [RailRow.key], each with the
     * words to put above it: "No trains until 04:52". The next train to run,
     * when that is over an hour away; and the first of the morning, under the
     * last of the night. Not every gap in the day: a line with a train every two
     * hours would be as much gap as board.
     */
    fun waits(rows: List<RailRow>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var last: Long? = null
        for (row in rows) {
            val at = row.scheduledMs?.takeIf { row.status != RailStatus.CANCELLED } ?: continue
            val before = last
            val gap = at - (before ?: nowMs)
            // Over a day is not a wait but a wrong clock or a board kept from
            // another day (a phone set to 2020 read "61031h 52m away", 2026-12-21).
            val long = gap in (LONG_WAIT_MS + 1)..MAX_WAIT_MS
            if (long && (before == null || dayOf(before) != dayOf(at))) {
                out[row.key] = word("board.rail.wait", WAIT).replace("{time}", row.scheduled)
            }
            last = at
        }
        return out
    }

    /**
     * The wait before anything on [rows] runs at all, with the train that ends
     * it: what a board in sections says once above them, and a collapsed card
     * instead of its next train. Null where one runs within the hour.
     */
    fun firstWait(rows: List<RailRow>): Pair<RailRow, String>? {
        val first = rows.firstOrNull { it.scheduledMs != null && it.status != RailStatus.CANCELLED } ?: return null
        return waits(listOf(first))[first.key]?.let { first to it }
    }

    /** How far off [row] is, for a board with room beside its wait: "3h 40m away". Null once it is under an hour, or has gone. */
    fun away(row: RailRow): String? {
        val minutes = ((row.scheduledMs ?: return null) - nowMs) / 60_000L
        return if (minutes < 60 || minutes * 60_000L > MAX_WAIT_MS) null else word("board.rail.away", AWAY).replace("{span}", span(minutes.toInt()))
    }

    /** What goes under the last of [rows] once service is over for the night: "No more trains tonight". Null by day, and while more may follow. */
    fun closing(rows: List<RailRow>): String? {
        if (rows.isEmpty()) return null
        val last = rows.lastOrNull { it.status != RailStatus.CANCELLED }?.scheduledMs ?: nowMs
        return word("board.rail.night", NIGHT).takeIf { overFrom(maxOf(last, nowMs)) }
    }

    /**
     * The message of a board with no train on it at all; null when the hours
     * ahead are not known. [notice] is the station's own word on its trains
     * ([RailNotice.service]): said under the title where the board has rows
     * for all of it, else "The next one will show here" (the strip carries it).
     */
    fun empty(notice: String? = null): BoardFallbackCopy? {
        val minutes = ((coversUntilMs ?: return null) - nowMs) / 60_000L
        // Ten minutes' grace: the board was read a minute or two ago, and "in
        // the next 4 hours" should not turn to 3 between one read and the next.
        val hours = (minutes + 10) / 60
        val title = when {
            hours < 1 -> return null
            overFrom(nowMs) -> word("board.rail.night", NIGHT)
            hours == 1L -> word("board.rail.none_hour", NONE_HOUR)
            else -> word("board.rail.none", NONE).replace("{hours}", "$hours")
        }
        val next = word("board.rail.next", NEXT)
        // One sentence: the news ("There is no service across the network
        // today"); what follows is where to read more, which the strip
        // carries whole.
        val says = listOfNotNull(notice?.let(RailNotice::news))
        return BoardFallbackCopy(
            title, listOf(next),
            notice = if (says.isEmpty()) null
                else com.stationly.core.model.BoardNotice(title, listOf(next), strip = notice!!, reason = notice, hides = false, says = says),
        )
    }

    /** Nothing runs from [from] until well into the small hours. */
    private fun overFrom(from: Long): Boolean {
        val until = coversUntilMs ?: return false
        if (until - from < SILENCE_MS) return false
        val oneAm = LocalDateTime(dayOf(from).plus(1, DateTimeUnit.DAY), LocalTime(1, 0)).toInstant(zone)
        return until > oneAm.toEpochMilliseconds()
    }

    /**
     * The railway's day, which ends at 3 am by the clock on the wall: the 00:15
     * is one of tonight's trains. Read on the London clock first, so the nights
     * the clocks change still end at 3 (code review, 2026-12-25: three hours
     * of real time before put 03:30 BST in the day before).
     */
    private fun dayOf(ms: Long): LocalDate {
        val local = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone)
        return if (local.hour < DAY_ENDS_HOUR) local.date.minus(1, DateTimeUnit.DAY) else local.date
    }

    private fun word(key: String, default: String) = strings[key]?.takeIf { it.isNotBlank() } ?: default

    companion object {
        const val WAIT = "No trains until {time}"
        const val AWAY = "{span} away"
        const val NIGHT = "No more trains tonight"
        const val NONE = "No trains in the next {hours} hours"
        const val NONE_HOUR = "No trains in the next hour"
        const val NEXT = "The next one will show here"

        /** Every served key these words come under, with its compiled default: what the iOS widget is handed. */
        val KEYS: Map<String, String> = mapOf(
            "board.rail.wait" to WAIT,
            "board.rail.away" to AWAY,
            "board.rail.night" to NIGHT,
            "board.rail.none" to NONE,
            "board.rail.none_hour" to NONE_HOUR,
            "board.rail.next" to NEXT,
        )

        /** Longer than an hourly service ever leaves you. */
        private const val LONG_WAIT_MS = 60 * 60_000L
        /** No board lists trains further ahead than this; anything more is a clock that is wrong. */
        private const val MAX_WAIT_MS = 24 * 60 * 60_000L
        /** This long with nothing, into the small hours, is the end of service and not a gap in it. */
        private const val SILENCE_MS = 2 * 60 * 60_000L
        private const val DAY_ENDS_HOUR = 3

        /** A wait as every board says one: "12 min", "2h", "3h 40m" ([StationlyFormatters.formatMinutes]). */
        fun span(minutes: Int): String = StationlyFormatters.formatMinutes(minutes)
    }
}
